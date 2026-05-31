package edu.sustech.cs307.logicalOperator;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.meta.TabCol;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.Function;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.statement.select.SelectItem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 逻辑聚合算子，对应关系代数中的 <b>分组聚合 γ</b>，实现 GROUP BY 与聚合函数。
 * <p>
 * <b>逻辑计划节点含义</b>：将子算子输出的元组按 {@code groupByExprs} 分组，
 * 对每组计算 {@code selectItems} 中的聚合函数（如 COUNT、SUM）或非聚合列（须出现在 GROUP BY 中）。
 * 同时承担「带聚合的 SELECT 投影」职责，替代 {@link LogicalProjectOperator}。
 * <p>
 * <b>在 LogicalPlanner 树中的位置</b>：
 * 当 {@code handleSelect} 检测到 {@code GROUP BY} 非空，或 SELECT 列表含 {@link Function} 时创建：
 * <pre>
 *   ... → Filter/Join → LogicalAggregateOperator → [LogicalSortOperator]
 * </pre>
 * 位于 Filter 之上；若有 ORDER BY，Sort 包在本算子外层成为计划根。
 * <p>
 * <b>与 PhysicalPlanner 的对应</b>：
 * {@link edu.sustech.cs307.optimizer.PhysicalPlanner#handleAggregate} 映射为
 * {@link edu.sustech.cs307.physicalOperator.AggregateOperator}，
 * 在内存中对子算子输出做 Hash 或排序分组后计算聚合结果。
 * <p>
 * <b>输出 schema</b>：聚合列以 {@code FUNC(params)} 形式命名；普通列保留表名与列名。
 *
 * @see LogicalProjectOperator
 * @see LogicalSortOperator
 */
public class LogicalAggregateOperator extends LogicalOperator {
    /** SELECT 列表（含聚合函数与普通列）。 */
    private final List<SelectItem<?>> selectItems;
    /** GROUP BY 表达式列表；无 GROUP BY 时为空列表（全局聚合）。 */
    private final List<Expression> groupByExprs;
    /** 输入子算子（已过滤/连接后的关系）。 */
    private final LogicalOperator child;

    /**
     * @param child         输入逻辑算子
     * @param selectItems   SELECT 列表
     * @param groupByExprs  GROUP BY 表达式，可为 null（视为空）
     */
    public LogicalAggregateOperator(LogicalOperator child, List<SelectItem<?>> selectItems,
                                     List<Expression> groupByExprs) {
        super(Collections.singletonList(child));
        this.child = child;
        this.selectItems = selectItems;
        this.groupByExprs = groupByExprs == null ? List.of() : groupByExprs;
    }

    /** @return 输入子算子 */
    public LogicalOperator getChild() {
        return child;
    }

    /** @return SELECT 列表 */
    public List<SelectItem<?>> getSelectItems() {
        return selectItems;
    }

    /** @return GROUP BY 表达式列表 */
    public List<Expression> getGroupByExprs() {
        return groupByExprs;
    }

    /**
     * 推导聚合结果的输出列 schema。
     *
     * @return 输出 {@link TabCol} 列表
     * @throws DBException 不支持的 SELECT 表达式类型
     */
    public List<TabCol> getOutputSchema() throws DBException {
        List<TabCol> outputSchema = new ArrayList<>();
        for (SelectItem<?> selectItem : selectItems) {
            if (selectItem.getExpression() instanceof Function function) {
                String params = function.isAllColumns() ? "*" : function.getParameters().toString();
                outputSchema.add(new TabCol("", function.getName().toUpperCase() + "(" + params + ")"));
            } else if (selectItem.getExpression() instanceof Column column) {
                String tableName = column.getTable() != null ? column.getTable().getName() : null;
                outputSchema.add(new TabCol(tableName, column.getColumnName()));
            } else {
                throw new DBException(ExceptionTypes.NotSupportedOperation(selectItem.getExpression()));
            }
        }
        return outputSchema;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        String nodeHeader = "AggregateOperator(selectItems=" + selectItems + ", groupBy=" + groupByExprs + ")";
        String[] childLines = child.toString().split("\\R");

        sb.append(nodeHeader);
        if (childLines.length > 0) {
            sb.append("\n└── ").append(childLines[0]);
            for (int i = 1; i < childLines.length; i++) {
                sb.append("\n    ").append(childLines[i]);
            }
        }
        return sb.toString();
    }
}
