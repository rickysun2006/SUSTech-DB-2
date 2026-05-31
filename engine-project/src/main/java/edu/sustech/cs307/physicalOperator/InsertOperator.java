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
 * 插入（Insert）物理算子，实现 SQL {@code INSERT INTO ... VALUES ...}。
 * <p>
 * <b>Volcano 模型中的角色</b>：特殊的<b>叶子算子</b>，无上游子算子；
 * 不向存储「读取」数据，而是在 {@link #Begin()} 阶段执行全部写入，
 * 之后仅通过 Volcano 接口输出<b>一行虚拟结果</b>（受影响行数），供执行引擎统一处理。
 * 属于「写算子 + 副作用在 Begin、结果在 Current」的模式。
 * </p>
 * <p>
 * <b>与上下游算子的关系</b>：
 * <ul>
 *   <li><b>上游</b>：无；</li>
 *   <li><b>下游</b>：执行引擎直接消费，输出 Schema 为单列 {@code numberOfInsertRows}；</li>
 *   <li><b>逻辑对应</b>：{@code LogicalInsertOperator}，由 {@code PhysicalPlanner.handleInsert} 生成。</li>
 * </ul>
 * </p>
 * <p>
 * <b>写入流程</b>：
 * <ol>
 *   <li>OpenFile 打开目标表；</li>
 *   <li>按 columnSize 切分 values 列表为多行；</li>
 *   <li>每行序列化为定长 ByteBuf → InsertRecord 获得 RID；</li>
 *   <li>调用 IndexManager.onInsert 维护 B+ 树索引（Task 3）。</li>
 * </ol>
 * </p>
 * <p>
 * <b>Task 对应关系</b>：
 * <ul>
 *   <li><b>Task 2 基础</b>：INSERT DML；</li>
 *   <li><b>Task 1</b>：RecordManager 页分配与槽位写入；</li>
 *   <li><b>Task 3</b>：插入时同步更新索引。</li>
 * </ul>
 * </p>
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
     * Volcano 探测：写入在 Begin 中已完成，仅当尚未输出结果行时返回 true。
     */
    @Override
    public boolean hasNext() {
        return !this.outputed;
    }

    /**
     * Volcano 打开：执行全部 INSERT 副作用（实际 DML 工作在此完成，而非 Next）。
     * <p>
     * 遍历 values，按 columnSize 分行；每行写入 RecordManager 并通知 IndexManager。
     * </p>
     */
    @Override
    public void Begin() throws DBException {
        var fileHandle = dbManager.getRecordManager().OpenFile(tableName);
        // rowStart 每次前进一整行的列数
        for (int rowStart = 0; rowStart < values.size(); rowStart += columnSize) {
            ByteBuf buffer = Unpooled.buffer();
            List<Value> rowValues = new ArrayList<>();
            for (int j = 0; j < columnSize; j++) {
                Value value = values.get(rowStart + j);
                buffer.writeBytes(value.ToByte()); // 按列类型序列化为定长字节
                rowValues.add(value);
            }
            RID rid = fileHandle.InsertRecord(buffer);
            // 维护索引：将 (索引键 → RID) 写入 B+ 树
            dbManager.getIndexManager().onInsert(tableName, rid, columnNames, rowValues);
        }
        this.rowCount = values.size() / columnSize;
    }

    /**
     * Volcano 前进：Insert 算子的 Next 为空操作，行推进由 Current 的 outputed 标志控制。
     */
    @Override
    public void Next() {
    }

    /**
     * Volcano 读取：返回包含插入行数的 TempTuple，并标记已输出。
     * <p>
     * 执行引擎通过读取此虚拟行获知 INSERT 影响行数。
     * </p>
     */
    @Override
    public Tuple Current() {
        ArrayList<Value> values = new ArrayList<>();
        values.add(new Value(rowCount, ValueType.INTEGER));
        this.outputed = true;
        return new TempTuple(values);
    }

    /**
     * Volcano 关闭：Insert 未持有需显式关闭的文件句柄（OpenFile 在 Begin 内局部使用）。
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
}
