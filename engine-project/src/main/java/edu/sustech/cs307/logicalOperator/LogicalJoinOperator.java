package edu.sustech.cs307.logicalOperator;

import net.sf.jsqlparser.expression.Expression;

import java.util.Arrays;
import java.util.Collection;


/**
 * 逻辑连接算子，对应关系代数中的 连接 ⋈（内连接，带 ON 条件）。
 * 
 * 逻辑计划节点含义：将左、右两个关系按 onExpressions（JOIN ... ON 条件）
 * 做笛卡尔积后再筛选，输出满足连接谓词的元组对（列按引擎约定拼接）。
 * 
 * 在 LogicalPlanner 树中的位置：
 * handleSelect 采用左深树（left-deep tree） 构建多表连接：
 * 
 *   root = Scan(FROM表)
 *   对每个 JOIN：
 *     root = Join(root, Scan(右表), ON条件)
 * 
 * 因此第一个 JOIN 的左子树是主表扫描，右子树是第一个 JOIN 表扫描；
 * 后续 JOIN 的左子树是已累积的连接结果，右子树是新表扫描。
 * 位于 Filter 之下、TableScan/IndexScan 之上（作为它们的父节点组合多个扫描）。
 * 构造参数 depth 当前未在类内使用，预留用于连接顺序或代价估算扩展。
 * 
 * 与 PhysicalPlanner 的对应：
 * PhysicalPlanner#handleJoin 将左右子树分别映射为物理算子后：
 * 
 *   使用 NestedLoopJoinOperator 做嵌套循环连接；
 *   再外包一层 FilterOperator 施加 ON 条件。
 * 
 * 即逻辑上一个 Join 节点在物理层对应「NLJ + Filter」两段流水线。
 * * 相关：LogicalTableScanOperator（* @see LogicalFilterOperator）
 */
public class LogicalJoinOperator extends LogicalOperator {
    /** JOIN ... ON 子句中的连接谓词集合（通常为等值连接表达式）。 */
    private final Collection<Expression> onExpressions;
    /** 左输入子树（已连接结果或左表扫描）。 */
    private final LogicalOperator leftInput;
    /** 右输入子树（当前 JOIN 的右表扫描）。 */
    private final LogicalOperator rightInput;

    /**
     * @param left    左子逻辑算子
     * @param right   右子逻辑算子
     * @param onExpr  ON 条件表达式列表
     * @param depth   连接深度（当前逻辑层未使用，由 Planner 递增传入）
     */
    public LogicalJoinOperator(LogicalOperator left, LogicalOperator right,
            Collection<Expression> onExpr,
            int depth) {
        super(Arrays.asList(left, right));
        this.leftInput = left;
        this.rightInput = right;
        this.onExpressions = onExpr;
    }

    /** @return 左子树 */
    public LogicalOperator getLeftInput() {
        return leftInput;
    }

    /** @return 右子树 */
    public LogicalOperator getRightInput() {
        return rightInput;
    }

    /** @return JOIN ON 谓词，物理层 FilterOperator 用于过滤连接结果 */
    public Collection<Expression> getJoinExprs() {
        return onExpressions;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        String nodeHeader = "LogicalJoinOperator(condition=" + onExpressions + ")";
        String[] leftLines = leftInput.toString().split("\\R");
        String[] rightLines = rightInput.toString().split("\\R");

        // 当前节点
        sb.append(nodeHeader);

        // 左子树处理
        if (leftLines.length > 0) {
            sb.append("\n├── ").append(leftLines[0]);
            for (int i = 1; i < leftLines.length; i++) {
                sb.append("\n│   ").append(leftLines[i]);
            }
        }

        // 右子树处理
        if (rightLines.length > 0) {
            sb.append("\n└── ").append(rightLines[0]);
            for (int i = 1; i < rightLines.length; i++) {
                sb.append("\n    ").append(rightLines[i]);
            }
        }

        return sb.toString();
    }
}
