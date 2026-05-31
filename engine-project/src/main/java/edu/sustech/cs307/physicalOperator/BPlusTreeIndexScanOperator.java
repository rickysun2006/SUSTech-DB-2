package edu.sustech.cs307.physicalOperator;

import java.util.ArrayList;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.index.BPlusTreeIndex;
import edu.sustech.cs307.meta.ColumnMeta;
import edu.sustech.cs307.meta.TableMeta;
import edu.sustech.cs307.record.RID;
import edu.sustech.cs307.record.Record;
import edu.sustech.cs307.record.RecordFileHandle;
import edu.sustech.cs307.system.DBManager;
import edu.sustech.cs307.tuple.TableTuple;
import edu.sustech.cs307.tuple.Tuple;
import edu.sustech.cs307.value.Value;

/**
 * B+ 树索引扫描物理算子，通过索引等值查找替代全表 SeqScan。
 * 
 * 这个类是干什么的：最底层的算子（直接从表读数据），与 SeqScanOperator 地位相同——
 * 作为数据源向父算子（通常是 FilterOperator）提供行。
 * 区别在于：Begin 时调用 BPlusTreeIndex.EqualTo(lookupValue) 定位 RID，
 * 再经 RecordManager 读取对应记录，最多输出一行（当前实现为单键等值查找）。
 * 
 * 
 * 和其他算子的关系：
 * 
 *   上游：无（直接访问索引 + 堆表）；
 *   下游：FilterOperator（剩余 WHERE 条件）、ProjectOperator 等；
 *   逻辑对应：LogicalIndexScanOperator，由 IndexScanOptimizer 在逻辑计划阶段
 *       将 TableScan+Filter 替换为 IndexScan，再由 PhysicalPlanner.handleIndexScan 实例化本类。
 * 
 * 
 * 
 * 执行路径：
 * 
 * IndexScanOptimizer 识别 WHERE col = 常量 且 col 有索引
 *   → LogicalIndexScanOperator
 *     → BPlusTreeIndexScanOperator.Begin()
 *       → BPlusTreeIndex.EqualTo(value) → RID
 *       → RecordFileHandle.GetRecord(RID) → TableTuple
 * 
 * 
 * 
 * 对应作业：
 * 
 *   Task 2 进阶：查询优化器 IndexScan 规则；
 *   Task 3（索引）：B+ 树等值查找是本算子的核心加速手段。
 * 
 * 
 * * 相关：BPlusTreeIndex（* @see edu.sustech.cs307.optimizer.IndexScanOptimizer）
 */
public class BPlusTreeIndexScanOperator implements PhysicalOperator {

    /** 堆表名（索引指向的基表） */
    private final String tableName;
    /** 使用的 B+ 树索引名 */
    private final String indexName;
    /** 等值查找的键值（来自 WHERE 谓词中的常量） */
    private final Value lookupValue;
    /** 数据库管理器 */
    private final DBManager dbManager;

    /** 表元数据，Begin 时加载 */
    private TableMeta tableMeta;
    /** 堆表文件句柄，用于按 RID 读记录 */
    private RecordFileHandle fileHandle;
    /** 索引查找到的唯一结果行（TableTuple） */
    private TableTuple currentTuple;
    /** 算子是否已 Begin */
    private boolean isOpen;
    /** 当前结果行是否已被 Next 消费（单结果迭代器） */
    private boolean consumed;

    /**
     * 构造 B+ 树索引扫描算子。
     *
     * @param tableName   表名
     * @param indexName   索引名
     * @param lookupValue 等值查找键
     * @param dbManager   数据库管理器
     */
    public BPlusTreeIndexScanOperator(String tableName, String indexName, Value lookupValue, DBManager dbManager) {
        this.tableName = tableName;
        this.indexName = indexName;
        this.lookupValue = lookupValue;
        this.dbManager = dbManager;
    }

    /**
     * 看还有没有下一行：已打开、未消费且 currentTuple 非空时表示还有一行可读。
     */
    @Override
    public boolean hasNext() {
        return isOpen && !consumed && currentTuple != null;
    }

    /**
     * 打开算子，开始执行：索引查找 + 堆表读记录（主要 I/O 在此完成）。
     * 
     * 若索引不存在或 EqualTo 未找到 RID，则 currentTuple 为 null，后续 hasNext 返回 false。
     * 
     */
    @Override
    public void Begin() throws DBException {
        tableMeta = dbManager.getMetaManager().getTable(tableName);
        fileHandle = dbManager.getRecordManager().OpenFile(tableName);
        BPlusTreeIndex index = dbManager.getIndexManager().getIndex(indexName);
        if (index == null) {
            currentTuple = null;
        } else {
            // B+ 树等值查找：键 → RID
            RID rid = index.EqualTo(lookupValue);
            if (rid == null) {
                currentTuple = null;
            } else {
                Record record = fileHandle.GetRecord(rid);
                currentTuple = new TableTuple(tableName, tableMeta, record, rid);
            }
        }
        isOpen = true;
        consumed = false;
    }

    /**
     * 移到下一行：标记唯一结果行已被消费（单结果迭代器语义）。
     */
    @Override
    public void Next() {
        consumed = true;
    }

    /**
     * 取出当前这一行：返回索引查到的 TableTuple。
     */
    @Override
    public Tuple Current() {
        return currentTuple;
    }

    /**
     * 关闭算子，释放资源：关闭堆表文件并重置状态。
     */
    @Override
    public void Close() {
        if (fileHandle != null) {
            try {
                dbManager.getRecordManager().CloseFile(fileHandle);
            } catch (DBException e) {
                throw new RuntimeException(e);
            }
            fileHandle = null;
        }
        currentTuple = null;
        isOpen = false;
        consumed = false;
    }

    /**
     * 返回与 SeqScan 相同的表 Schema（索引扫描不改变列结构）。
     */
    @Override
    public ArrayList<ColumnMeta> outputSchema() {
        return tableMeta == null ? new ArrayList<>() : tableMeta.columns_list;
    }
}
