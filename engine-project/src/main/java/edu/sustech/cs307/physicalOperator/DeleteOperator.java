package edu.sustech.cs307.physicalOperator;

import java.util.ArrayList;

import edu.sustech.cs307.exception.DBException;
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
import net.sf.jsqlparser.expression.Expression;

/**
 * 删除（Delete）物理算子，实现 SQL DELETE FROM ... WHERE ...。
 *
 * 这个类是干什么的：
 * 与 InsertOperator、UpdateOperator 同属「写算子」：没有向用户返回被删行的内容，
 * 而是在 Begin() 里完成全部删除副作用，最后只输出一行虚拟结果（删除行数）。
 *
 * 和其他算子的关系：
 *   上游：必须是 SeqScanOperator（构造时 instanceof 检查），用于逐行读表并拿到 RID；
 *   下游：DBEntry 执行引擎；输出 Schema 为单列 delete.numberOfDeletedRows；
 *   逻辑对应：LogicalDeleteOperator，由 PhysicalPlanner.handleDelete 生成。
 *
 * 删除流程（答辩可照着讲）：
 *   1. SeqScan 打开表，Volcano 方式遍历每一行；
 *   2. ExpressionEvaluator 对当前 TableTuple 评估 WHERE（whereExpr 为 null 则匹配全表）；
 *   3. 匹配行：RecordFileHandle.DeleteRecord(rid) — BitMap 释放 slot，页可能挂回空闲链；
 *   4. IndexManager.onDelete(...) — 从该表每个 B+ 树索引中 delete(索引键)；
 *   5. deleteCount++；扫完后 Current() 返回 TempTuple(deleteCount)。
 *
 * 与 SELECT 的区别：
 *   SELECT 的 Filter 在 FilterOperator 里，逐行过滤后向上输出；
 *   DELETE 的 WHERE 在 Begin() 循环里内联判断，匹配则写磁盘，不向上游「吐」数据行。
 *
 * 当前局限（老师追问时可主动说）：
 *   未做 IndexScan 优化，一律 SeqScan 全表再删；
 *   物理删除（bitmap 标记 slot 空闲），不是 MVCC 逻辑删除。
 *
 * 对应作业：
 *   Task 2 基础：DELETE DML；
 *   Task 1：RecordFileHandle.DeleteRecord；
 *   Task 3：IndexManager.onDelete 维护 B+ 树。
 */
public class DeleteOperator implements PhysicalOperator {

    /** 全表扫描子算子：提供 TableTuple、RID 以及 RecordFileHandle */
    private final SeqScanOperator seqScanOperator;
    /** 目标表名 */
    private final String tableName;
    /** WHERE 条件；null 表示删除表中所有行 */
    private final Expression whereExpr;
    /** 数据库管理器（索引维护、元数据） */
    private final DBManager dbManager;

    /** Begin() 中统计的实际删除行数 */
    private int deleteCount;
    /** 是否已通过 Next() 标记执行完成（Volcano 接口：仅允许输出一行结果） */
    private boolean isDone;

    /**
     * 构造删除算子；input 必须是 SeqScanOperator。
     *
     * @param inputOperator 物理计划中的扫描算子
     * @param tableName     表名
     * @param whereExpr     WHERE 表达式，可为 null
     * @param dbManager     数据库管理器
     */
    public DeleteOperator(PhysicalOperator inputOperator, String tableName, Expression whereExpr,
                          DBManager dbManager) {
        if (!(inputOperator instanceof SeqScanOperator seqScanOperator)) {
            throw new RuntimeException("DeleteOperator only accepts SeqScanOperator as input");
        }
        this.seqScanOperator = seqScanOperator;
        this.tableName = tableName;
        this.whereExpr = whereExpr;
        this.dbManager = dbManager;
        this.deleteCount = 0;
        this.isDone = false;
    }

    /**
     * 是否还有结果行：删除在 Begin 中已完成，仅当尚未输出统计行时返回 true。
     */
    @Override
    public boolean hasNext() {
        return !isDone;
    }

    /**
     * 打开算子并执行全部 DELETE 副作用（实际 DML 工作在此，而非 Next/Current 循环）。
     *
     * 注意：删除过程中 SeqScan 仍逐行推进；每删一行不会单独 Flush，
     * 由 DBEntry 在语句结束后 FlushAllPages 统一落盘。
     */
    @Override
    public void Begin() throws DBException {
        seqScanOperator.Begin();
        RecordFileHandle fileHandle = seqScanOperator.getFileHandle();

        while (seqScanOperator.hasNext()) {
            seqScanOperator.Next();
            TableTuple tuple = (TableTuple) seqScanOperator.Current();

            if (whereExpr == null || ExpressionEvaluator.evaluate(tuple, whereExpr, dbManager)) {
                TabCol[] schema = tuple.getTupleSchema();
                Value[] values = tuple.getValues();

                // Task 1：释放堆记录 slot（BitMap + 可选空闲页链表）
                fileHandle.DeleteRecord(tuple.getRID());

                // Task 3：按索引列值从 B+ 树移除项（删行 BEFORE 索引键仍可从 values 读出）
                dbManager.getIndexManager().onDelete(tableName, schema, values, tuple.getRID());

                deleteCount++;
            }
        }
    }

    /**
     * 推进到「可输出统计行」状态；Delete 算子没有多行结果，Next 只改标志位。
     */
    @Override
    public void Next() {
        isDone = true;
    }

    /**
     * 返回包含删除行数的 TempTuple；必须先调用 Next()。
     */
    @Override
    public Tuple Current() {
        if (isDone) {
            ArrayList<Value> result = new ArrayList<>();
            result.add(new Value(deleteCount, ValueType.INTEGER));
            return new TempTuple(result);
        }
        throw new RuntimeException("Call Next() first");
    }

    /** 关闭算子，释放底层 SeqScan 持有的页 pin */
    @Override
    public void Close() {
        seqScanOperator.Close();
    }

    /** 虚拟结果 Schema：单列 numberOfDeletedRows（INTEGER） */
    @Override
    public ArrayList<ColumnMeta> outputSchema() {
        ArrayList<ColumnMeta> schema = new ArrayList<>();
        schema.add(new ColumnMeta("delete", "numberOfDeletedRows", ValueType.INTEGER, 0, 0));
        return schema;
    }
}
