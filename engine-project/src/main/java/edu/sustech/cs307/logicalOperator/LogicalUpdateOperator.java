package edu.sustech.cs307.logicalOperator;

import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.statement.update.UpdateSet;

import java.util.Collections;
import java.util.List;

/**
 * 逻辑更新算子，表示 SQL {@code UPDATE ... SET ... WHERE ...} 的数据修改操作。
 * <p>
 * <b>逻辑计划节点含义</b>：扫描目标表（子算子），对满足 WHERE 条件的行，
 * 将 {@code columns} 中指定的列更新为 {@code expressions} 中的新值。
 * 当前实现仅支持单列更新的 SET 子句（物理层会校验 {@code columns.size() == 1}）。
 * <p>
 * <b>在 LogicalPlanner 树中的位置</b>：
 * {@code handleUpdate} 构建的二元结构：
 * <pre>
 *   LogicalUpdateOperator          ← 根
 *     └── LogicalTableScanOperator ← 子：全表扫描待更新表
 * </pre>
 * WHERE 谓词保存在 {@code expressions} 字段中（命名沿用历史代码），
 * 由物理 {@code UpdateOperator} 在扫描过程中过滤并写回。
 * <p>
 * <b>与 PhysicalPlanner 的对应</b>：
 * {@link edu.sustech.cs307.optimizer.PhysicalPlanner#handleUpdate} 先对子树生成
 * {@link edu.sustech.cs307.physicalOperator.SeqScanOperator}，再包装为
 * {@link edu.sustech.cs307.physicalOperator.UpdateOperator}，
 * 在迭代扫描时根据 WHERE 更新匹配行的列值并写回磁盘页。
 *
 * @see LogicalTableScanOperator
 * @see edu.sustech.cs307.optimizer.LogicalPlanner#handleUpdate
 */
public class LogicalUpdateOperator extends LogicalOperator {
    /** 被更新的表名。 */
    private final String tableName;
    /** UPDATE SET 子句列表（{@link UpdateSet}，含列与新值）。 */
    private final List<UpdateSet> columns;
    /** WHERE 条件表达式（字段名 expressions 为历史命名）。 */
    private final Expression expressions;

    /**
     * @param child        通常为 {@link LogicalTableScanOperator}
     * @param tableName    表名
     * @param columns      SET 子句
     * @param expressions  WHERE 条件
     */
    public LogicalUpdateOperator(LogicalOperator child, String tableName, List<UpdateSet> columns,
                                 Expression expressions) {
        super(Collections.singletonList(child));
        this.tableName = tableName;
        this.columns = columns;
        this.expressions = expressions;
    }

    /** @return 目标表名 */
    public String getTableName() {
        return tableName;
    }

    /** @return SET 子句列表 */
    public List<UpdateSet> getColumns() {
        return columns;
    }

    /** @return WHERE 谓词表达式 */
    public Expression getExpression() {
        return expressions;
    }

    @Override
    public String toString() {
        return "UpdateOperator(table=" + tableName + ", columns=" + columns + ", expressions=" + expressions
                + ")\n ├── " + childern.get(0);
    }
}
