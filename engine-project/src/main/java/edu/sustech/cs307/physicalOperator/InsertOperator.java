package edu.sustech.cs307.physicalOperator;

import java.util.ArrayList;
import java.util.List;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.meta.ColumnMeta;
import edu.sustech.cs307.record.RID;
import edu.sustech.cs307.system.DBManager;
import edu.sustech.cs307.tuple.TempTuple;
import edu.sustech.cs307.tuple.Tuple;
import edu.sustech.cs307.value.Value;
import edu.sustech.cs307.value.ValueType;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

/**
 * 插入（Insert）物理算子，实现 SQL INSERT INTO ... VALUES ...。
 * 
 * 这个类是干什么的：特殊的最底层的算子（直接从表读数据），无上游子算子；
 * 不向存储「读取」数据，而是在 #Begin() 阶段执行全部写入，
 * 之后仅通过 迭代器 接口输出一行虚拟结果（受影响行数），供执行引擎统一处理。
 * 属于「写算子 + 副作用在 Begin、结果在 Current」的模式。
 * 
 * 
 * 和其他算子的关系：
 * 
 *   上游：无；
 *   下游：执行引擎直接消费，输出 Schema 为单列 numberOfInsertRows；
 *   逻辑对应：LogicalInsertOperator，由 PhysicalPlanner.handleInsert 生成。
 * 
 * 
 * 
 * 写入流程：
 * 
 *   OpenFile 打开目标表；
 *   按 columnSize 切分 values 列表为多行；
 *   每行序列化为定长 ByteBuf → InsertRecord 获得 RID；
 *   调用 IndexManager.onInsert 维护 B+ 树索引（Task 3）。
 * 
 * 
 * 
 * 对应作业：
 * 
 *   Task 2 基础：INSERT DML；
 *   Task 1：RecordManager 页分配与槽位写入；
 *   Task 3：插入时同步更新索引。
 * 
 * 
 */
public class InsertOperator implements PhysicalOperator {

    /** 目标表名 */
    private final String tableName;
    /** 插入涉及的列名列表（与 VALUES 中每行字段顺序一致） */
    private final List<String> columnNames;
    /** 扁平化的 VALUES 值列表，长度 = 行数 × columnSize */
    private final List<Value> values;
    /** 数据库管理器 */
    private final DBManager dbManager;
    /** 每行包含的列数 */
    private final int columnSize;
    /** Begin 完成后统计的插入行数 */
    private int rowCount;
    /** 虚拟结果行是否已通过 Current() 输出（仅允许输出一次） */
    private boolean outputed;

    /**
     * 构造插入算子。
     *
     * @param tableName   表名
     * @param columnNames 列名列表
     * @param values      扁平化 VALUES
     * @param dbManager   数据库管理器
     */
    public InsertOperator(String tableName, List<String> columnNames, List<Value> values, DBManager dbManager) {
        this.tableName = tableName;
        this.columnNames = columnNames;
        this.values = values;
        this.dbManager = dbManager;
        this.columnSize = columnNames.size();
        this.rowCount = 0;
        this.outputed = false;
    }

    /**
     * 看还有没有下一行：写入在 Begin 中已完成，仅当尚未输出结果行时返回 true。
     */
    @Override
    public boolean hasNext() {
        return !this.outputed;
    }

    /**
     * 打开算子，开始执行：执行全部 INSERT 副作用（实际 DML 工作在此完成，而非 Next）。
     * 
     * 遍历 values，按 columnSize 分行；每行写入 RecordManager 并通知 IndexManager。
     * 
     */
    @Override
    public void Begin() throws DBException {
        var fileHandle = dbManager.getRecordManager().OpenFile(tableName);
        var tableMeta = dbManager.getMetaManager().getTable(tableName);
        for (int rowStart = 0; rowStart < values.size(); rowStart += columnSize) {
            ByteBuf buffer = Unpooled.buffer();
            List<Value> rowValues = new ArrayList<>();
            for (int j = 0; j < columnSize; j++) {
                Value value = values.get(rowStart + j);
                writeColumnValue(buffer, value, tableMeta.getColumnMeta(columnNames.get(j)));
                rowValues.add(value);
            }
            RID rid = fileHandle.InsertRecord(buffer);
            // 维护索引：将 (索引键 → RID) 写入 B+ 树
            dbManager.getIndexManager().onInsert(tableName, rid, columnNames, rowValues);
        }
        this.rowCount = values.size() / columnSize;
    }

    /**
     * 移到下一行：Insert 算子的 Next 为空操作，行推进由 Current 的 outputed 标志控制。
     */
    @Override
    public void Next() {
    }

    /**
     * 取出当前这一行：返回包含插入行数的 TempTuple，并标记已输出。
     * 
     * 执行引擎通过读取此虚拟行获知 INSERT 影响行数。
     * 
     */
    @Override
    public Tuple Current() {
        ArrayList<Value> values = new ArrayList<>();
        values.add(new Value(rowCount, ValueType.INTEGER));
        this.outputed = true;
        return new TempTuple(values);
    }

    /**
     * 关闭算子，释放资源：Insert 未持有需显式关闭的文件句柄（OpenFile 在 Begin 内局部使用）。
     */
    @Override
    public void Close() {
    }

    /**
     * 返回虚拟结果 Schema：单列 numberOfInsertRows（INTEGER）。
     */
    @Override
    public ArrayList<ColumnMeta> outputSchema() {
        ArrayList<ColumnMeta> outputSchema = new ArrayList<>();
        outputSchema.add(new ColumnMeta("insert", "numberOfInsertRows", ValueType.INTEGER, 0, 0));
        return outputSchema;
    }

    static void writeColumnValue(ByteBuf buffer, Value value, ColumnMeta columnMeta) {
        byte[] raw = value.ToByte();
        int columnLen = columnMeta.getLen();
        if (raw.length >= columnLen) {
            buffer.writeBytes(raw, 0, columnLen);
        } else {
            buffer.writeBytes(raw);
            buffer.writeZero(columnLen - raw.length);
        }
    }
}
