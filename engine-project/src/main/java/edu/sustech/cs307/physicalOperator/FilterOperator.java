package edu.sustech.cs307.physicalOperator;

import java.util.ArrayList;
import java.util.Collection;

import org.pmw.tinylog.Logger;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.meta.ColumnMeta;
import edu.sustech.cs307.optimizer.ExpressionEvaluator;
import edu.sustech.cs307.system.DBManager;
import edu.sustech.cs307.tuple.Tuple;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.operators.conditional.AndExpression;

/**
 * 过滤（Selection）物理算子，实现 SQL {@code WHERE} 子句及 JOIN {@code ON} 条件的行级筛选。
 * <p>
 * <b>Volcano 模型中的角色</b>：一元算子（Unary Operator），包装一个子算子；
 * 对父算子的每次拉取请求，循环向子算子要行，用 {@link ExpressionEvaluator} 求值过滤表达式，
 * 跳过不满足条件的行，直到找到第一个匹配行或子算子耗尽。输出 Schema 与子算子相同（只做行过滤，不改列）。
 * </p>
 * <p>
 * <b>与上下游算子的关系</b>：
 * <ul>
 *   <li><b>上游（子算子 child）</b>：通常是 {@code SeqScanOperator}、{@code BPlusTreeIndexScanOperator}、
 *       {@code NestedLoopJoinOperator}（JOIN 时 ON 条件也包一层 Filter）等；</li>
 *   <li><b>下游（父算子）</b>：{@code ProjectOperator}、{@code AggregateOperator}、
 *       {@code SortOperator}，或执行引擎直接消费；</li>
 *   <li><b>逻辑对应</b>：{@code LogicalFilterOperator}；
 *       JOIN 场景下 {@code PhysicalPlanner.handleJoin} 会在 {@code NestedLoopJoinOperator} 外包一层 Filter 处理 ON 条件。</li>
 * </ul>
 * </p>
 * <p>
 * <b>预取策略（readyForNext 标志）</b>：
 * {@code hasNext()} 可能触发 {@code findNext()} 向子算子预读并缓存匹配行到 {@code currentTuple}；
 * {@code Next()} 被调用后清除预取标志，表示「当前行已被消费」，下次需重新查找。
 * 这保证了 Volcano 协议下 hasNext/Next/Current 的语义一致。
 * </p>
 * <p>
 * <b>Task 对应关系</b>：
 * <ul>
 *   <li><b>Task 2 基础</b>：WHERE 过滤（=、&gt;、&gt;=、&lt;、&lt;=、AND/OR）；</li>
 *   <li><b>Task 2 进阶</b>：IN、NOT IN、EXISTS 等由 {@code ExpressionEvaluator} 支持；</li>
 *   <li><b>Task 2 进阶</b>：等值连接 ON 条件过滤。</li>
 * </ul>
 * </p>
 *
 * @see ExpressionEvaluator
 */
public class FilterOperator implements PhysicalOperator {

    /** 被包装的下层算子，Filter 向其拉取原始行 */
    private PhysicalOperator child;
    /** WHERE / ON 过滤表达式；为 null 时等价于恒真，全部放行 */
    private Expression whereExpr;
    /** 数据库管理器，供 ExpressionEvaluator 访问元数据、相关子查询等 */
    private final DBManager dbManager;
    /** 当前已找到且满足条件的元组，供 Current() 返回 */
    private Tuple currentTuple;
    /** 算子是否已通过 Begin 打开 */
    private boolean isOpen = false;
    /** 是否已在 hasNext/findNext 中预取并准备好下一行（Volcano 预取状态机） */
    private boolean readyForNext = false;

    /**
     * 单表达式构造：用于单个 WHERE 或 ON 条件。
     *
     * @param child     子算子
     * @param whereExpr 过滤表达式
     * @param dbManager 数据库管理器
     */
    public FilterOperator(PhysicalOperator child, Expression whereExpr, DBManager dbManager) {
        this.child = child;
        this.whereExpr = whereExpr;
        this.dbManager = dbManager;
    }

    /**
     * 多表达式构造：将多个 AND 条件合并为一个 {@link AndExpression} 链。
     *
     * @param child      子算子
     * @param whereExpr  条件表达式集合（如 JOIN 的多个 ON 谓词）
     * @param dbManager  数据库管理器
     */
    public FilterOperator(PhysicalOperator child, Collection<Expression> whereExpr, DBManager dbManager) {
        this.child = child;
        this.whereExpr = combineExpressions(whereExpr);
        this.dbManager = dbManager;
    }

    /**
     * 将多个表达式用 AND 串联；空集合返回 null（表示无过滤条件）。
     */
    private static Expression combineExpressions(Collection<Expression> expressions) {
        if (expressions == null || expressions.isEmpty()) {
            return null;
        }
        Expression combined = null;
        for (Expression expression : expressions) {
            if (combined == null) {
                combined = expression;
            } else {
                combined = new AndExpression(combined, expression);
            }
        }
        return combined;
    }

    /**
     * Volcano 打开：递归初始化子算子，清空当前元组与预取状态。
     * <p>
     * 不在 Begin 阶段主动查找第一行，遵循懒求值——等父算子第一次调用 hasNext() 时再拉取。
     * </p>
     */
    @Override
    public void Begin() throws DBException {
        Logger.debug("FilterOperator.Begin() 被调用");
        child.Begin();
        isOpen = true;
        currentTuple = null;
        readyForNext = false;
    }

    /**
     * Volcano 探测：判断是否还有满足条件的行。
     * <p>
     * 若尚未预取（{@code readyForNext == false}），调用 {@link #findNext()} 向子算子循环拉取并过滤；
     * 若已预取，直接根据 {@code currentTuple} 是否为 null 判断。
     * </p>
     */
    @Override
    public boolean hasNext() throws DBException {
        Logger.debug("FilterOperator.hasNext() 被调用");
        if (!isOpen) {
            return false;
        }

        if (!readyForNext) {
            return findNext();
        }

        return currentTuple != null;
    }

    /**
     * Volcano 前进：标记当前预取行为「已消费」，下次 hasNext 将查找下一匹配行。
     * <p>
     * 若调用时尚未预取，先通过 hasNext() 触发 findNext() 准备第一行。
     * </p>
     */
    @Override
    public void Next() throws DBException {
        Logger.debug("FilterOperator.Next() 被调用");
        if (!isOpen) {
            return;
        }

        if (!readyForNext) {
            hasNext();
        }

        // 清除预取标志：Current() 仍可读当前行，但下一次 hasNext 需重新 findNext
        readyForNext = false;
    }

    /**
     * 核心过滤逻辑：循环向子算子拉取，直到找到满足 whereExpr 的行或子算子耗尽。
     * <p>
     * Volcano 拉取链：child.hasNext() → child.Next() → child.Current() → 表达式求值。
     * whereExpr 为 null 时跳过求值，全部放行。
     * </p>
     *
     * @return 找到匹配行返回 true，否则 false
     */
    private boolean findNext() throws DBException {
        currentTuple = null;

        while (child.hasNext()) {
            child.Next();
            Tuple tuple = child.Current();

            // 表达式为 null 或求值为 true 则保留该行
            if (tuple != null && (whereExpr == null || ExpressionEvaluator.evaluate(tuple, whereExpr, dbManager))) {
                Logger.debug("FilterOperator找到匹配的元组: " + tuple);
                currentTuple = tuple;
                readyForNext = true;
                return true;
            }
            // 不满足条件则继续向子算子要下一行（隐式「跳过」）
        }

        Logger.debug("FilterOperator没有找到更多匹配的元组");
        return false;
    }

    /**
     * Volcano 读取：返回最近一次 findNext 找到的匹配元组。
     */
    @Override
    public Tuple Current() {
        Logger.debug("FilterOperator.Current() 被调用，返回: " + currentTuple);
        return currentTuple;
    }

    /**
     * Volcano 关闭：递归关闭子算子并重置状态。
     */
    @Override
    public void Close() {
        if (child != null) {
            child.Close();
        }
        isOpen = false;
        currentTuple = null;
        readyForNext = false;
        Logger.debug("FilterOperator.Close() 被调用");
    }

    /**
     * 输出 Schema 与子算子相同（Filter 不改变列结构）。
     */
    @Override
    public ArrayList<ColumnMeta> outputSchema() {
        return child.outputSchema();
    }
}
