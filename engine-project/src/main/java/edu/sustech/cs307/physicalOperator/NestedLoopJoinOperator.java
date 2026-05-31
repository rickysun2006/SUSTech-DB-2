package edu.sustech.cs307.physicalOperator;

import java.util.ArrayList;
import java.util.Collection;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.meta.ColumnMeta;
import edu.sustech.cs307.meta.TabCol;
import edu.sustech.cs307.tuple.JoinTuple;
import edu.sustech.cs307.tuple.Tuple;
import net.sf.jsqlparser.expression.Expression;

/**
 * 嵌套循环连接（Nested Loop Join）物理算子，实现两表 JOIN 的笛卡尔积枚举。
 * <p>
 * <b>Volcano 模型中的角色</b>：二元算子（Binary Operator），拥有左、右两个子算子；
 * 对左表每一行，重置并完整扫描右表，将 (leftTuple, rightTuple) 拼接为 {@link JoinTuple} 输出。
 * 本类<b>不执行 ON 等值过滤</b>——连接条件由外层 {@code FilterOperator} 负责（见 PhysicalPlanner.handleJoin）。
 * </p>
 * <p>
 * <b>与上下游算子的关系</b>：
 * <ul>
 *   <li><b>左子算子 leftOperator</b>：驱动表（外层循环），通常是某表的 Scan/Filter；</li>
 *   <li><b>右子算子 rightOperator</b>：被驱动表（内层循环），每换一行左表则 Close+Begin 重扫；</li>
 *   <li><b>下游</b>：外层 FilterOperator（ON 条件）、Project、Aggregate 等；</li>
 *   <li><b>逻辑对应</b>：{@code LogicalJoinOperator} → NestedLoopJoinOperator + FilterOperator。</li>
 * </ul>
 * </p>
 * <p>
 * <b>算法（答辩重点）</b>：
 * <pre>
 * for each row L in left:
 *     reset right scan
 *     for each row R in right:
 *         emit JoinTuple(L, R)   // 由外层 Filter 再筛 ON 条件
 * </pre>
 * 时间复杂度 O(|L| × |R|)，适合小表或教学实现；生产环境常用 Hash Join / Sort-Merge Join。
 * </p>
 * <p>
 * <b>Task 对应关系</b>：<b>Task 2 进阶</b> — 等值连接（Nested Loop Join + ON 过滤）。
 * </p>
 *
 * @see JoinTuple
 */
public class NestedLoopJoinOperator implements PhysicalOperator {

    /** 左（外层）子算子 */
    private final PhysicalOperator leftOperator;
    /** 右（内层）子算子 */
    private final PhysicalOperator rightOperator;
    /** 合并后的输出 Schema（左表列 + 右表列） */
    private final ArrayList<ColumnMeta> outputSchema;
    /** JoinTuple 构造所需的 TabCol 数组，与 outputSchema 一一对应 */
    private final TabCol[] joinSchema;

    /** 当前外层循环持有的左表行 */
    private Tuple leftTuple;
    /** 当前输出的连接元组 */
    private JoinTuple currentTuple;
    /** 算子是否已 Begin */
    private boolean isOpen;
    /** 是否已在 advance 中预取好下一行连接结果 */
    private boolean readyForNext;
    /** 是否需要从 leftOperator 取新的左表行（内层右表扫完后置 true） */
    private boolean needNewLeft;

    /**
     * 构造嵌套循环连接算子。
     *
     * @param leftOperator  左子算子
     * @param rightOperator 右子算子
     * @param expr          JOIN ON 表达式（本类未直接使用，由外层 Filter 处理）
     */
    public NestedLoopJoinOperator(PhysicalOperator leftOperator, PhysicalOperator rightOperator,
            Collection<Expression> expr) {
        this.leftOperator = leftOperator;
        this.rightOperator = rightOperator;
        this.outputSchema = mergeOutputSchema(leftOperator.outputSchema(), rightOperator.outputSchema());
        this.joinSchema = buildJoinSchema(this.outputSchema);
    }

    /**
     * Volcano 探测：若未预取则调用 advance() 寻找下一对 (L,R)。
     */
    @Override
    public boolean hasNext() throws DBException {
        if (!isOpen) {
            return false;
        }
        if (!readyForNext) {
            return advance();
        }
        return currentTuple != null;
    }

    /**
     * Volcano 打开：递归 Begin 左右子算子，初始化连接状态机。
     */
    @Override
    public void Begin() throws DBException {
        leftOperator.Begin();
        rightOperator.Begin();
        isOpen = true;
        leftTuple = null;
        currentTuple = null;
        readyForNext = false;
        needNewLeft = true; // 首次需要从左表取第一行
    }

    /**
     * Volcano 前进：标记当前连接结果为已消费。
     */
    @Override
    public void Next() throws DBException {
        if (!isOpen) {
            return;
        }
        if (!readyForNext) {
            advance();
        }
        readyForNext = false;
    }

    /**
     * Volcano 读取：返回当前 JoinTuple。
     */
    @Override
    public Tuple Current() {
        return currentTuple;
    }

    /**
     * Volcano 关闭：递归关闭左右子算子。
     */
    @Override
    public void Close() {
        leftOperator.Close();
        rightOperator.Close();
        isOpen = false;
        leftTuple = null;
        currentTuple = null;
        readyForNext = false;
        needNewLeft = true;
    }

    /**
     * 返回合并后的左右表 Schema。
     */
    @Override
    public ArrayList<ColumnMeta> outputSchema() {
        return outputSchema;
    }

    /**
     * 嵌套循环核心：推进到下一对 (leftTuple, rightTuple) 并构造 JoinTuple。
     * <p>
     * 状态机：needNewLeft 为 true 时从左表取新行并重置右表扫描；
     * 否则从右表取下一行并与当前 leftTuple 拼接。
     * 右表耗尽则 needNewLeft 置 true，回到外层循环。
     * </p>
     *
     * @return 找到下一连接行返回 true，两表均耗尽返回 false
     */
    private boolean advance() throws DBException {
        while (true) {
            if (needNewLeft) {
                // 外层：尝试取左表下一行
                if (!leftOperator.hasNext()) {
                    currentTuple = null;
                    return false; // 左表耗尽，连接结束
                }
                leftOperator.Next();
                leftTuple = leftOperator.Current();
                // 内层：每换一行左表，右表从头重扫（Close + Begin 重置游标）
                rightOperator.Close();
                rightOperator.Begin();
                needNewLeft = false;
            }

            if (rightOperator.hasNext()) {
                rightOperator.Next();
                Tuple rightTuple = rightOperator.Current();
                currentTuple = new JoinTuple(leftTuple, rightTuple, joinSchema);
                readyForNext = true;
                return true;
            }

            // 当前左表行对应的右表已扫完，下一轮取新左表行
            needNewLeft = true;
        }
    }

    /** 将左右 Schema 简单拼接（左列在前、右列在后） */
    private static ArrayList<ColumnMeta> mergeOutputSchema(ArrayList<ColumnMeta> leftSchema,
            ArrayList<ColumnMeta> rightSchema) {
        ArrayList<ColumnMeta> merged = new ArrayList<>();
        if (leftSchema != null) {
            merged.addAll(leftSchema);
        }
        if (rightSchema != null) {
            merged.addAll(rightSchema);
        }
        return merged;
    }

    /** 从 ColumnMeta 列表构造 JoinTuple 所需的 TabCol 数组 */
    private static TabCol[] buildJoinSchema(ArrayList<ColumnMeta> schema) {
        TabCol[] tabCols = new TabCol[schema.size()];
        for (int i = 0; i < schema.size(); i++) {
            ColumnMeta columnMeta = schema.get(i);
            tabCols[i] = new TabCol(columnMeta.tableName, columnMeta.name);
        }
        return tabCols;
    }
}
