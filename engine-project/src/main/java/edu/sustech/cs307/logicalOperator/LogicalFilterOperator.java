package edu.sustech.cs307.logicalOperator;

import net.sf.jsqlparser.expression.Expression;

import java.util.Collections;

/**
 * 逻辑过滤算子，对应关系代数中的 选择 σ，按谓词条件筛选输入元组。
 * 
 * 逻辑计划节点含义：对子算子输出的每一行，计算 condition（WHERE 谓词）；
 * 仅保留表达式求值为真的元组向下传递。
 * 
 * 在 LogicalPlanner 树中的位置：
 * 在 LogicalPlanner.handleSelect 中，于所有 JOIN 构建完毕之后、
 * Project/Aggregate 之前插入：
 * 
 *   ... → LogicalJoinOperator* → [LogicalFilterOperator] → LogicalProjectOperator / LogicalAggregateOperator → ...
 * 
 * condition 来自 PlainSelect.getWhere()。
 * 若 IndexScanOptimizer 成功优化，本节点连同子 TableScan 会被替换为
 * LogicalIndexScanOperator，Filter 不再单独出现在最终计划中。
 * 
 * 与 PhysicalPlanner 的对应：
 * PhysicalPlanner#handleFilter 先递归生成子物理算子，
 * 再包装为 FilterOperator，
 * 在迭代器 next() 中调用 ExpressionEvaluator 求值。
 * 
 * 注意：LogicalJoinOperator 的连接条件在物理层由 Join 算子外的 Filter 单独处理，
 * 本类仅承载 SELECT 的 WHERE 谓词（不含 ON 条件）。
 * * 相关：LogicalTableScanOperator（* @see LogicalIndexScanOperator）
 */
public class LogicalFilterOperator extends LogicalOperator {
    /** WHERE 谓词表达式（JSQLParser {@link Expression} AST）。 */
    private final Expression condition;
    /** 被过滤的输入子树（通常为 TableScan 或 Join 结果）。 */
    private final LogicalOperator child;

    /**
     * @param child     输入逻辑算子（扫描或连接结果）
     * @param condition WHERE 条件表达式
     */
    public LogicalFilterOperator(LogicalOperator child, Expression condition) {
        super(Collections.singletonList(child));
        this.child = child;
        this.condition = condition;
    }

    /** @return 输入子算子 */
    public LogicalOperator getChild() {
        return child;
    }

    /** @return WHERE 谓词，供物理 FilterOperator 与 IndexScanOptimizer 使用 */
    public Expression getWhereExpr() {
        return condition;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        String nodeHeader = "LogicalFilterOperator(condition=" + condition + ")";
        LogicalOperator child = getChildren().get(0); // 获取过滤的子节点

        // 拆分子节点的多行字符串
        String[] childLines = child.toString().split("\\R");

        // 当前节点
        sb.append(nodeHeader);

        // 子节点处理
        if (childLines.length > 0) {
            sb.append("\n    └── ").append(childLines[0]);
            for (int i = 1; i < childLines.length; i++) {
                sb.append("\n    ").append(childLines[i]);
            }
        }

        return sb.toString();
    }
}
