package edu.sustech.cs307.physicalOperator;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.meta.ColumnMeta;
import edu.sustech.cs307.meta.TabCol;
import edu.sustech.cs307.optimizer.ExpressionEvaluator;
import edu.sustech.cs307.record.RecordFileHandle;
import edu.sustech.cs307.system.DBManager;
import edu.sustech.cs307.tuple.TableTuple;
import edu.sustech.cs307.tuple.TempTuple;
import edu.sustech.cs307.tuple.Tuple;
import edu.sustech.cs307.value.Value;
import edu.sustech.cs307.value.ValueType;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.statement.update.UpdateSet;

/**
 * 更新（Update）物理算子，实现 SQL {@code UPDATE ... SET ... WHERE ...}。
 * <p>
 * <b>Volcano 模型中的角色</b>：一元算子，但依赖 {@link SeqScanOperator} 作为唯一合法子算子
 * （构造时 instanceof 检查），以便在 Begin 阶段获取 {@code RecordFileHandle} 直接写回磁盘。
 * 与 Insert 类似，<b>主要副作用在 Begin 完成</b>：全表扫描 + WHERE 过滤 + 列更新 + 索引维护；
 * 之后输出一行虚拟结果（更新行数）。
 * </p>
 * <p>
 * <b>与上下游算子的关系</b>：
 * <ul>
 *   <li><b>上游</b>：必须是 {@code SeqScanOperator}（逻辑计划为 TableScan，不经 IndexScan 优化）；</li>
 *   <li><b>下游</b>：执行引擎；输出 Schema 为 {@code numberOfUpdatedRows}；</li>
 *   <li><b>逻辑对应</b>：{@code LogicalUpdateOperator}，由 {@code PhysicalPlanner.handleUpdate} 生成。</li>
 * </ul>
 * </p>
 * <p>
 * <b>更新流程</b>：
 * <ol>
 *   <li>SeqScan 遍历全表；</li>
 *   <li>ExpressionEvaluator 评估 WHERE；</li>
 *   <li>对匹配行计算 SET 表达式新值，序列化后 UpdateRecord；</li>
 *   <li>IndexManager.onUpdate 同步索引键变化（Task 3）。</li>
 * </ol>
 * </p>
 * <p>
 * <b>Task 对应关系</b>：
 * <ul>
 *   <li><b>Task 2 基础</b>：UPDATE DML；</li>
 *   <li><b>Task 1</b>：RecordFileHandle.UpdateRecord 原地更新槽位；</li>
 *   <li><b>Task 3</b>：更新时维护 B+ 树索引项。</li>
 * </ul>
 * </p>
 */
public class UpdateOperator implements PhysicalOperator {

    /** 全表扫描子算子，提供 TableTuple 与 FileHandle */
    private final SeqScanOperator seqScanOperator;
    /** 目标表名 */
    private final String tableName;
    /** SET 子句（列 = 表达式） */
    private final UpdateSet updateSet;
    /** WHERE 条件；null 表示更新全表每一行 */
    private final Expression whereExpr;
    /** 数据库管理器 */
    private final DBManager dbManager;

    /** Begin 中统计的实际更新行数 */
    private int updateCount;
    /** 是否已通过 Next 标记执行完成 */
    private boolean isDone;

    /**
     * 构造更新算子；输入必须是 SeqScanOperator。
     *
     * @param inputOperator 物理计划中的扫描算子
     * @param tableName       表名
     * @param updateSet       SET 子句
     * @param whereExpr       WHERE 表达式
     * @param dbManager       数据库管理器
     */
    public UpdateOperator(PhysicalOperator inputOperator, String tableName, UpdateSet updateSet,
                          Expression whereExpr, DBManager dbManager) {
        if (!(inputOperator instanceof SeqScanOperator seqScanOperator)) {
            throw new RuntimeException("The delete operator only accepts SeqScanOperator as input");
        }
        this.seqScanOperator = seqScanOperator;
        this.tableName = tableName;
        this.updateSet = updateSet;
        this.whereExpr = whereExpr;
        this.dbManager = dbManager;
        this.updateCount = 0;
        this.isDone = false;
    }

    /**
     * Volcano 探测：更新在 Begin 中已完成，未完成 Next 时仍有一行结果可输出。
     */
    @Override
    public boolean hasNext() {
        return !isDone;
    }

    /**
     * Volcano 打开：执行全部 UPDATE 副作用。
     * <p>
     * 循环 SeqScan：对满足 WHERE 的行构造新值字节流，UpdateRecord 并通知索引。
     * CHAR(64) 列需特殊填充至定长 64 字节。
     * </p>
     */
    @Override
    public void Begin() throws DBException {
        seqScanOperator.Begin();
        RecordFileHandle fileHandle = seqScanOperator.getFileHandle();

        while (seqScanOperator.hasNext()) {
            seqScanOperator.Next();
            TableTuple tuple = (TableTuple) seqScanOperator.Current();

            // WHERE 过滤：null 表示无条件，全部更新
            if (whereExpr == null || ExpressionEvaluator.evaluate(tuple, whereExpr, dbManager)) {
                Value[] oldValues = tuple.getValues();
                List<Value> newValues = new ArrayList<>(Arrays.asList(oldValues));
                TabCol[] schema = tuple.getTupleSchema();

                // 逐列应用 SET 子句
                for (int i = 0; i < this.updateSet.getColumns().size(); i++) {
                    String targetTable = updateSet.getColumn(i).getTableName();
                    if (targetTable == null) targetTable = tuple.getTableName();
                    String targetColumn = updateSet.getColumn(i).getColumnName();
                    int index = -1;
                    for (int j = 0; j < schema.length; j++) {
                        if (schema[j].getColumnName().equalsIgnoreCase(targetColumn)
                                && schema[j].getTableName().equalsIgnoreCase(targetTable)) {
                            index = j;
                            break;
                        }
                    }
                    if (index == -1) {
                        throw new DBException(ExceptionTypes.ColumnDoesNotExist(targetColumn));
                    }
                    // SET 右侧可以是表达式，在当前行上下文中求值
                    Value newValue = tuple.evaluateExpression(updateSet.getValue(i));
                    newValues.set(index, newValue);
                }
                // 将新值序列化为定长字节写入 Record
                ByteBuf buffer = Unpooled.buffer();
                for (Value v : newValues) {
                    String str = "";
                    if (v.type == ValueType.CHAR) str = (String) v.value;
                    if (str.length() == 64) {
                        // 定长 CHAR(64) 需写满 64 字节
                        ByteBuffer temp = ByteBuffer.allocate(64);
                        temp.put(str.getBytes());
                        buffer.writeBytes(temp.array());
                    }
                    else buffer.writeBytes(v.ToByte());
                }

                fileHandle.UpdateRecord(tuple.getRID(), buffer);
                // 索引键可能变化，通知 IndexManager 删除旧项、插入新项
                dbManager.getIndexManager().onUpdate(
                        tableName,
                        schema,
                        oldValues,
                        newValues.toArray(new Value[0]),
                        tuple.getRID());
                updateCount++;
            }
        }
    }

    /**
     * Volcano 前进：标记更新结果已消费，hasNext  thereafter 返回 false。
     */
    @Override
    public void Next() {
        isDone = true;
    }

    /**
     * Volcano 读取：返回包含更新行数的 TempTuple；须先调用 Next()。
     */
    @Override
    public Tuple Current() {
        if (isDone) {
            ArrayList<Value> result = new ArrayList<>();
            result.add(new Value(updateCount, ValueType.INTEGER));
            return new TempTuple(result);
        } else {
            throw new RuntimeException("Call Next() first");
        }
    }

    /**
     * Volcano 关闭：关闭底层 SeqScan。
     */
    @Override
    public void Close() {
        seqScanOperator.Close();
    }

    /**
     * 返回虚拟结果 Schema：单列 numberOfUpdatedRows。
     */
    @Override
    public ArrayList<ColumnMeta> outputSchema() {
        ArrayList<ColumnMeta> schema = new ArrayList<>();
        schema.add(new ColumnMeta("update", "numberOfUpdatedRows", ValueType.INTEGER, 0, 0));
        return schema;
    }

    /** 重置状态，供测试重复执行 */
    public void reset() {
        updateCount = 0;
        isDone = false;
    }

    /** 便捷方法：hasNext → Next → Current 一步取结果 */
    public Tuple getNextTuple() {
        if (hasNext()) {
            Next();
            return Current();
        }
        return null;
    }

    /** 别名 Close，兼容测试代码 */
    public void close() {
        Close();
    }

    /** 返回目标表名 */
    public String getTableName() {
        return tableName;
    }
}
