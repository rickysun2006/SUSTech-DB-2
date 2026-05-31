package edu.sustech.cs307.physicalOperator;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.meta.ColumnMeta;
import edu.sustech.cs307.tuple.Tuple;
import edu.sustech.cs307.value.Value;
import edu.sustech.cs307.value.ValueComparer;
import net.sf.jsqlparser.statement.select.OrderByElement;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 排序（Sort）物理算子，实现 SQL {@code ORDER BY} 子句。
 * <p>
 * <b>Volcano 模型中的角色</b>：一元算子，属于<b>物化算子（Blocking Operator）</b>。
 * 在 {@link #Begin()} 阶段即读尽子算子全部输入、加载到内存列表 {@code sortedTuples}、
 * 按 {@code orderByElements} 排序，之后以迭代器方式逐行输出。Breaks pipeline：
 * 父算子在 Begin 之后才能开始 hasNext/Next，且子算子在 Begin 内已被完全消费。
 * </p>
 * <p>
 * <b>与上下游算子的关系</b>：
 * <ul>
 *   <li><b>上游</b>：Aggregate 或 Filter/Join 链（逻辑计划中 Sort 在 Aggregate 之后、Project 之前）；</li>
 *   <li><b>下游</b>：ProjectOperator 或执行引擎；</li>
 *   <li><b>逻辑对应</b>：{@code LogicalSortOperator}，由 {@code PhysicalPlanner.handleSort} 生成。</li>
 * </ul>
 * </p>
 * <p>
 * <b>比较器设计</b>：支持多列排序键；对每列先比较 {@link ValueComparer} 结果，
 * 非零则根据 ASC/DESC 决定正序或取反；所有键相等则两行相等。
 * </p>
 * <p>
 * <b>Task 对应关系</b>：<b>Task 2 进阶</b> — ORDER BY 排序，依赖 {@code ValueComparer} 跨类型比较。
 * </p>
 */
public class SortOperator implements PhysicalOperator {

    /** 子算子，提供待排序的输入行 */
    private final PhysicalOperator child;
    /** ORDER BY 列及 ASC/DESC 方向列表 */
    private final List<OrderByElement> orderByElements;
    /** 物化并排序后的全部元组 */
    private final List<Tuple> sortedTuples = new ArrayList<>();
    /** 当前输出在 sortedTuples 中的下标 */
    private int currentIndex;
    /** 当前输出的元组 */
    private Tuple currentTuple;
    /** 算子是否已完成 Begin（含物化排序） */
    private boolean isOpen;

    /**
     * 构造排序算子。
     *
     * @param child            子算子
     * @param orderByElements  ORDER BY 子句解析结果
     */
    public SortOperator(PhysicalOperator child, List<OrderByElement> orderByElements) {
        this.child = child;
        this.orderByElements = orderByElements;
    }

    /**
     * Volcano 打开：递归 Begin 子算子，物化全部输入并排序。
     * <p>
     * 本算子的主要工作在 Begin 完成，而非 lazy 的 hasNext/Next——
     * 这是 Sort 作为 Blocking Operator 的典型特征。
     * </p>
     */
    @Override
    public void Begin() throws DBException {
        child.Begin();
        sortedTuples.clear();
        // 一次性拉取子算子所有行到内存
        while (child.hasNext()) {
            child.Next();
            Tuple tuple = child.Current();
            if (tuple != null) {
                sortedTuples.add(tuple);
            }
        }
        sortedTuples.sort(buildComparator());
        currentIndex = 0;
        currentTuple = null;
        isOpen = true;
    }

    /**
     * Volcano 探测：判断排序结果列表是否还有未输出行。
     */
    @Override
    public boolean hasNext() {
        if (!isOpen) {
            return false;
        }
        return currentIndex < sortedTuples.size();
    }

    /**
     * Volcano 前进：从 sortedTuples 取下一行。
     */
    @Override
    public void Next() {
        if (!isOpen || !hasNext()) {
            currentTuple = null;
            return;
        }
        currentTuple = sortedTuples.get(currentIndex);
        currentIndex++;
    }

    /**
     * Volcano 读取：返回当前排序后的元组。
     */
    @Override
    public Tuple Current() {
        return currentTuple;
    }

    /**
     * Volcano 关闭：关闭子算子并清空物化缓存。
     */
    @Override
    public void Close() {
        child.Close();
        sortedTuples.clear();
        currentIndex = 0;
        currentTuple = null;
        isOpen = false;
    }

    /**
     * 输出 Schema 与子算子相同（Sort 不改变列结构）。
     */
    @Override
    public ArrayList<ColumnMeta> outputSchema() {
        return child.outputSchema();
    }

    /**
     * 构建多列排序比较器：依次比较各 ORDER BY 键，支持 ASC/DESC。
     */
    private Comparator<Tuple> buildComparator() {
        return (left, right) -> {
            try {
                for (OrderByElement element : orderByElements) {
                    Value leftValue = left.evaluateExpression(element.getExpression());
                    Value rightValue = right.evaluateExpression(element.getExpression());
                    int cmp = ValueComparer.compare(leftValue, rightValue);
                    if (cmp != 0) {
                        boolean ascending = element.isAsc();
                        return ascending ? cmp : -cmp; // DESC 时反转比较结果
                    }
                }
                return 0; // 所有排序键相等
            } catch (DBException e) {
                throw new RuntimeException(e);
            }
        };
    }
}
