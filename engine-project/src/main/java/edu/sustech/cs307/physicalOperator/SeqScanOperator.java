package edu.sustech.cs307.physicalOperator;

import edu.sustech.cs307.meta.ColumnMeta;

import edu.sustech.cs307.system.DBManager;
import edu.sustech.cs307.tuple.TableTuple;
import edu.sustech.cs307.tuple.Tuple;
import edu.sustech.cs307.meta.TableMeta;
import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.record.RID;
import edu.sustech.cs307.record.RecordPageHandle;
import edu.sustech.cs307.record.BitMap;
import edu.sustech.cs307.record.Record;
import edu.sustech.cs307.record.RecordFileHandle;

import java.util.ArrayList;

/**
 * 顺序全表扫描物理算子（Sequential Scan），迭代器 算子树的叶子节点之一。
 * 
 * 这个类是干什么的：作为数据源算子，不依赖任何上游子算子；
 * 当父算子（如 FilterOperator、ProjectOperator）调用 hasNext()/Next()
 * 时，本算子从磁盘表文件中逐页、逐槽位读出有效记录，包装为 TableTuple 向上返回。
 * 采用拉取模型：只有被父算子请求时才读取下一行，不会主动推送数据。
 * 
 * 
 * 和其他算子的关系：
 * 
 *   上游：无（直接访问存储层）；
 *   下游：任意有一个输入的算子，最常见为 FilterOperator（WHERE 过滤）或
 *       UpdateOperator（UPDATE 需遍历全表）；
 *   逻辑对应：LogicalTableScanOperator，由 PhysicalPlanner.handleTableScan 生成。
 * 
 * 
 * 
 * 执行路径（答辩可逐层讲解）：
 * 
 * RecordManager.OpenFile(tableName)     → 打开 CS307-DB/表名/data
 *   → 遍历 pageNum = 1 .. totalPages
 *     → FetchPageHandle(pageNum)        → 经 BufferPool 读页（Task 1）
 *     → 遍历 slotNum，检查 BitMap 槽位是否有效
 *     → GetRecord(RID)                  → 读取定长字节记录
 *     → new TableTuple(...)             → 按 meta_data.json 中的 offset/len 解析列
 * 
 * 
 * 
 * 对应作业：
 * 
 *   Task 2 基础（10 分 Q&A）：SeqScan 全表扫描是查询处理的起点，作业要求能详细讲解实现；
 *   Task 1：依赖 RecordManager、BufferPool、BitMap 页内槽位管理；
 *   Task 2 基础：UpdateOperator 强制要求子算子为本类，以便获取 RecordFileHandle 写回。
 * 
 * 本算子只负责递出完整行，不做 WHERE 过滤、不做列投影——这些由上层算子完成。
 * 
 * * 相关：TableTuple（* @see edu.sustech.cs307.record.RecordFileHandle）
 */
public class SeqScanOperator implements PhysicalOperator {

    /** 待扫描的表名，对应磁盘目录 CS307-DB/表名/data */
    private String tableName;
    /** 数据库管理器，用于访问 MetaManager、RecordManager */
    private DBManager dbManager;
    /** 表元数据（列名、类型、offset 等），构造时从 MetaManager 加载 */
    private TableMeta tableMeta;
    /** 表文件句柄，Begin 时 OpenFile 获得，Close 时关闭 */
    private RecordFileHandle fileHandle;
    /** 当前已读取并缓存的 Record 对象，供 Current() 包装为 Tuple */
    private Record currentRecord;

    /** 当前扫描到的页号（从 1 开始，0 通常为文件头页） */
    private int currentPageNum;
    /** 当前页内正在检查的槽位号（slot） */
    private int currentSlotNum;
    /** 表中总页数（不含文件头），来自 FileHeader */
    private int totalPages;
    /** 每页可容纳的最大记录槽位数，来自 FileHeader */
    private int recordsPerPage;
    /** 算子是否已通过 Begin 打开，未打开时 hasNext 直接返回 false */
    private boolean isOpen = false;

    /**
     * 构造顺序扫描算子。
     *
     * @param tableName 目标表名
     * @param dbManager 数据库管理器，用于读取表元数据
     */
    public SeqScanOperator(String tableName, DBManager dbManager) {
        this.tableName = tableName;
        this.dbManager = dbManager;
        try {
            this.tableMeta = dbManager.getMetaManager().getTable(tableName);
        } catch (DBException e) {
            // 元数据加载失败时打印堆栈；Begin 阶段仍会再次尝试打开文件
            e.printStackTrace();
        }
    }

    /**
     * 看还有没有下一行：检查是否还有未扫描的有效记录。
     * 
     * 从 (currentPageNum, currentSlotNum) 位置开始，逐页逐槽检查 BitMap；
     * 找到第一个有效槽位即返回 true，不移动游标（实际读取在 Next 中完成）。
     * 若所有页遍历完毕则返回 false，表示全表扫描结束。
     * 
     */
    @Override
    public boolean hasNext() {
        if (!isOpen)
            return false;
        try {
            // 在有效页范围内，外层循环逐页、内层循环逐槽查找下一个有效记录
            if (currentPageNum <= totalPages) {
                while (currentPageNum <= totalPages) {
                    RecordPageHandle pageHandle = fileHandle.FetchPageHandle(currentPageNum);
                    while (currentSlotNum < recordsPerPage) {
                        // BitMap 标记该槽位是否存有有效记录（删除后的槽位为 0）
                        if (BitMap.isSet(pageHandle.bitmap, currentSlotNum)) {
                            return true; // 找到下一个有效记录，游标仍停在该槽位
                        }
                        currentSlotNum++;
                    }
                    // 当前页扫描完毕，进入下一页并重置槽位
                    currentPageNum++;
                    currentSlotNum = 0;
                }
            }
        } catch (DBException e) {
            e.printStackTrace();
        }
        return false; // 已无更多记录
    }

    /**
     * 打开算子，开始执行：打开表文件并初始化页/槽游标。
     * 
     * 通过 RecordManager 打开二进制数据文件，读取 FileHeader 获取总页数和每页槽位数，
     * 将扫描起点设为第 1 页第 0 槽。
     * 
     */
    @Override
    public void Begin() throws DBException {
        try {
            fileHandle = dbManager.getRecordManager().OpenFile(tableName);
            totalPages = fileHandle.getFileHeader().getNumberOfPages();
            recordsPerPage = fileHandle.getFileHeader().getNumberOfRecordsPrePage();
            currentPageNum = 1; // 数据页从第 1 页开始（第 0 页为文件头）
            currentSlotNum = 0;
            isOpen = true;
        } catch (DBException e) {
            e.printStackTrace();
            isOpen = false;
        }
    }

    /**
     * 移到下一行：读取下一个有效记录并推进游标。
     * 
     * 先调用 #hasNext() 定位有效槽位，再通过 RID 调用 GetRecord 读出行字节；
     * 读完后槽位号 +1，若超出当前页则翻页。读页后 Unpin 释放 BufferPool 引用（只读，不标脏）。
     * 
     */
    @Override
    public void Next() {
        if (!isOpen)
            return;
        try {
            if (hasNext()) {
                // 根据当前页号、槽位构造 RID 并读取记录
                RID rid = new RID(currentPageNum, currentSlotNum);
                currentRecord = fileHandle.GetRecord(rid);
                currentSlotNum++;
                // 当前页槽位用尽则翻到下一页
                if (currentSlotNum >= recordsPerPage) {
                    currentPageNum++;
                    currentSlotNum = 0;
                }
                // 只读访问，Unpin 时不写回（dirty = false）
                fileHandle.UnpinPageHandle(currentPageNum, false);
            } else {
                currentRecord = null;
            }
        } catch (DBException e) {
            e.printStackTrace();
            currentRecord = null;
        }
    }

    /**
     * 取出当前这一行：将当前 Record 包装为 TableTuple 返回。
     * 
     * RID 使用 currentSlotNum - 1，因为 Next 中已将槽位推进到下一位置。
     * TableTuple 持有表名、Schema、Record 和 RID，供上层 Filter / Project 按列名取值。
     * 
     */
    @Override
    public Tuple Current() {
        if (!isOpen || currentRecord == null) {
            return null;
        }
        return new TableTuple(tableName, tableMeta, currentRecord, new RID(this.currentPageNum, this.currentSlotNum - 1));
    }

    /**
     * 关闭算子，释放资源：关闭表文件句柄并重置状态。
     */
    @Override
    public void Close() {
        if (!isOpen)
            return;
        try {
            dbManager.getRecordManager().CloseFile(fileHandle);
        } catch (DBException e) {
            e.printStackTrace();
        }
        fileHandle = null;
        currentRecord = null;
        isOpen = false;
    }

    /**
     * 返回表的完整列 Schema（与 meta_data.json 中 columns_list 一致）。
     */
    @Override
    public ArrayList<ColumnMeta> outputSchema() {
        return tableMeta.columns_list;
    }

    /**
     * 暴露文件句柄，供 UpdateOperator 在同一扫描过程中调用 UpdateRecord 写回磁盘。
     *
     * @return 当前打开的 RecordFileHandle，未 Begin 时为 null
     */
    public RecordFileHandle getFileHandle() {
        return fileHandle;
    }
}
