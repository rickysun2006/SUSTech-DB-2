package edu.sustech.cs307.logicalOperator;

import net.sf.jsqlparser.statement.select.OrderByElement;

import java.util.Collections;
import java.util.List;

/**
 * 逻辑排序算子，对应关系代数中对结果的 排序 τ，实现 SQL ORDER BY。
 * 
 * 逻辑计划节点含义：对子算子输出的全部元组，按 orderByElements 指定的
 * 列及 ASC/DESC 方向进行全量排序后输出（非流式 Top-K）。
 * 
 * 在 LogicalPlanner 树中的位置：
 * 当 PlainSelect 含 ORDER BY 时，handleSelect 在计划最外层
 * （Project/Aggregate 之上）包裹本算子，使其成为 SELECT 逻辑计划的根节点：
 * 
 *   LogicalSortOperator          ← 根（有 ORDER BY 时）
 *     └── Project / Aggregate
 *           └── Filter → Join* → Scan*
 * 
 * 无 ORDER BY 时计划根为 Project 或 Aggregate。
 * 
 * 与 PhysicalPlanner 的对应：
 * PhysicalPlanner#handleSort 映射为
 * SortOperator，
 * 先将子算子结果 materialize 到内存列表，再按 OrderByElement 比较排序。
 * * 相关：LogicalProjectOperator（* @see LogicalAggregateOperator）
 */
public class LogicalSortOperator extends LogicalOperator {
    /** 输入子算子（Project 或 Aggregate 的输出）。 */
    private final LogicalOperator child;
    /** ORDER BY 子句元素列表（列 + 升降序）。 */
    private final List<OrderByElement> orderByElements;

    /**
     * @param child           输入逻辑算子
     * @param orderByElements ORDER BY 列表
     */
    public LogicalSortOperator(LogicalOperator child, List<OrderByElement> orderByElements) {
        super(Collections.singletonList(child));
        this.child = child;
        this.orderByElements = orderByElements;
    }

    /** @return 输入子算子 */
    public LogicalOperator getChild() {
        return child;
    }

    /** @return ORDER BY 元素，物理 SortOperator 用于比较键 */
    public List<OrderByElement> getOrderByElements() {
        return orderByElements;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append("SortOperator(orderBy=").append(orderByElements).append(")");
        String[] childLines = child.toString().split("\\R");
        if (childLines.length > 0) {
            sb.append("\n└── ").append(childLines[0]);
            for (int i = 1; i < childLines.length; i++) {
                sb.append("\n    ").append(childLines[i]);
            }
        }
        return sb.toString();
    }
}
