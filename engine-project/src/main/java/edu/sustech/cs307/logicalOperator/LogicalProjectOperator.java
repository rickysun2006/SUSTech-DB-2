package edu.sustech.cs307.logicalOperator;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.meta.TabCol;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.statement.select.AllColumns;
import net.sf.jsqlparser.statement.select.SelectItem;

/**
 * 逻辑投影算子，对应关系代数中的 <b>投影 π</b>，选取并重命名输出列。
 * <p>
 * <b>逻辑计划节点含义</b>：从子算子输出的宽元组中，仅保留 {@code SELECT} 列表指定的列
 *（{@code selectItems}），丢弃其余列。不支持聚合函数——含 {@code COUNT/SUM} 等时由
 * {@link LogicalAggregateOperator} 处理。
 * <p>
 * <b>在 LogicalPlanner 树中的位置</b>：
 * 在 Filter/Join 之上、Sort 之下（Sort 为最外层时 Project 在其下）：
 * <pre>
 *   ... → Filter/Join → LogicalProjectOperator → [LogicalSortOperator]
 * </pre>
 * 当 SELECT 既无 GROUP BY 也无聚合函数时，{@code handleSelect} 使用本算子；
 * 否则使用 {@link LogicalAggregateOperator} 替代。
 * {@code selectItems} 直接来自 {@code PlainSelect.getSelectItems()}。
 * <p>
 * <b>与 PhysicalPlanner 的对应</b>：
 * {@link edu.sustech.cs307.optimizer.PhysicalPlanner#handleProject} 映射为
 * {@link edu.sustech.cs307.physicalOperator.ProjectOperator}，
 * 在迭代输出时按 {@link #getOutputSchema()} 定义的 {@link TabCol} 列表提取列值。
 * <p>
 * <b>输出 schema</b>：{@link #getOutputSchema()} 解析 {@code *}、{@code table.col} 等形式，
 * 供物理 ProjectOperator 定位列在输入元组中的偏移。
 *
 * @see LogicalAggregateOperator
 * @see LogicalSortOperator
 */
public class LogicalProjectOperator extends LogicalOperator {

    /** SELECT 列表项（列名、* 等），JSQLParser AST。 */
    private final List<SelectItem<?>> selectItems;
    /** 输入子算子（Filter/Join/Scan 等）。 */
    private final LogicalOperator child;

    /**
     * @param child       输入逻辑算子
     * @param selectItems SELECT 投影列列表
     */
    public LogicalProjectOperator(LogicalOperator child, List<SelectItem<?>> selectItems) {
        super(Collections.singletonList(child));
        this.child = child;
        this.selectItems = selectItems;
    }

    /** @return 输入子算子 */
    public LogicalOperator getChild() {
        return child;
    }

    /** @return SELECT 列表，与 SQL 中列顺序一致 */
    public List<SelectItem<?>> getSelectItems() {
        return selectItems;
    }

    /**
     * 根据 SELECT 列表推导输出列 schema（表名 + 列名），供物理 ProjectOperator 使用。
     *
     * @return 输出列描述列表 {@link TabCol}
     * @throws DBException 遇到不支持的表达式类型（如聚合函数）时抛出
     */
    public List<TabCol> getOutputSchema() throws DBException {
        List<TabCol> outputSchema = new ArrayList<>();
        for (SelectItem<?> selectItem : selectItems) {
            //todo : add selectItem.getExpression() instance of Column
            if (selectItem.getExpression() instanceof AllColumns) {
                outputSchema.add(new TabCol("*", "*"));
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
        String nodeHeader = "ProjectOperator(selectItems=" + selectItems + ")";
        String[] childLines = child.toString().split("\\R");

        // 当前节点
        sb.append(nodeHeader);

        // 子节点处理
        if (childLines.length > 0) {
            sb.append("\n└── ").append(childLines[0]);
            for (int i = 1; i < childLines.length; i++) {
                sb.append("\n    ").append(childLines[i]);
            }
        }

        return sb.toString();
    }
}
