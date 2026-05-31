package edu.sustech.cs307.logicalOperator;

import java.util.List;

/**
 * 逻辑算子（Logical Operator）抽象基类，表示查询/更新在「逻辑计划层」的一棵算子树节点。
 * <p>
 * 本引擎采用经典 Volcano 风格的两阶段优化架构：
 * <ol>
 *   <li><b>逻辑计划</b>：由 {@link edu.sustech.cs307.optimizer.LogicalPlanner} 根据 SQL AST 构建，
 *       描述「做什么」（扫描哪张表、如何连接、过滤条件、投影列等），不涉及具体算法。</li>
 *   <li><b>物理计划</b>：由 {@link edu.sustech.cs307.optimizer.PhysicalPlanner#generateOperator}
 *       递归地将每个 {@code LogicalOperator} 映射为 {@code PhysicalOperator}，
 *       描述「怎么做」（顺序扫描、索引扫描、嵌套循环连接等）。</li>
 * </ol>
 * <p>
 * <b>在计划树中的角色</b>：每个子类对应 SQL 语义中的一个关系代数算子或 DML 节点。
 * 子节点通过 {@link #childern} 字段连接，形成自底向上（叶→根）或自顶向下（根→叶）的树结构。
 * SELECT 语句的典型树形（根在最上）为：
 * <pre>
 *   Sort（若有 ORDER BY）
 *     └── Project / Aggregate
 *           └── Filter（若有 WHERE；可能被优化为 IndexScan）
 *                 └── Join（若有 JOIN，左深树）
 *                       └── TableScan（FROM 表，叶节点）
 * </pre>
 * DDL 语句（CREATE TABLE 等）不生成 {@code LogicalOperator}，而是在 {@code LogicalPlanner} 中
 * 直接调用 {@code ddl} 包下的 Executor 执行。
 * <p>
 * <b>与 PhysicalPlanner 的关系</b>：凡继承本类且被 {@code PhysicalPlanner} 识别的节点，
 * 均有一对一的物理算子映射（见各子类 JavaDoc）。{@code toString()} 主要用于调试与
 * {@link PlanPrinter} 的 EXPLAIN 输出。
 *
 * @see edu.sustech.cs307.optimizer.LogicalPlanner
 * @see edu.sustech.cs307.optimizer.PhysicalPlanner
 * @see PlanPrinter
 */
public abstract class LogicalOperator {
    /** 子逻辑算子列表；叶节点（如全表扫描、INSERT）为空列表，一元算子长度为 1，连接算子长度为 2。 */
    protected List<LogicalOperator> childern;

    /**
     * 构造逻辑算子并绑定子节点。
     *
     * @param children 子算子列表，不可为 null（无子节点时使用 {@code Collections.emptyList()}）
     */
    public LogicalOperator(List<LogicalOperator> children) {
        this.childern = children;
    }

    /**
     * 返回全部子节点（连接算子返回左右两个孩子，一元算子返回单个元素）。
     *
     * @return 子算子列表，可能为空
     */
    public List<LogicalOperator> getChildren() {
        return childern;
    }

    /**
     * 返回第一个（也是唯一的）子节点，适用于 Filter、Project、Sort 等一元算子。
     * 若当前节点无子节点则返回 {@code null}。
     *
     * @return 唯一子算子，或 null
     */
    public LogicalOperator getChild() {
        if (childern != null && !childern.isEmpty()) {
            return childern.get(0);
        }
        return null;
    }

    /**
     * 返回该逻辑算子的可读字符串表示，用于日志、调试及 {@link PlanPrinter} 格式化。
     * 部分子类会递归拼接子树，输出带缩进的树形文本。
     *
     * @return 算子描述字符串
     */
    public abstract String toString();
}
