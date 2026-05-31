package edu.sustech.cs307.tuple;

import java.util.ArrayList;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.meta.TabCol;
import edu.sustech.cs307.value.Value;

/**
 * 连接元组（JoinTuple）：表示两路输入元组 JOIN 后的一行结果。
 * <p>
 * 在 Nested Loop Join、Hash Join 等物理算子中，每匹配一对 (leftRow, rightRow)，
 * 引擎将其包装为 {@code JoinTuple} 向上游传递。
 * 合并后的 Schema 由优化器/planner 预先计算并传入 {@code tupleSchema}。
 * </p>
 *
 * <h3>列查找策略（答辩要点）</h3>
 * <p>
 * {@link #getValue(TabCol)} 采用<b>左子树优先</b>策略：
 * 先在 {@code leftTuple} 中查找，若返回 null 再在 {@code rightTuple} 中查找。
 * 这要求 JOIN 两侧列名不冲突，或通过表名限定（TabCol.tableName）消歧。
 * </p>
 *
 * <h3>与 CorrelatedTuple 的区别</h3>
 * <ul>
 *   <li>{@code JoinTuple}：二元关系代数 JOIN 的物理实现，Schema 由 planner 显式指定</li>
 *   <li>{@link CorrelatedTuple}：嵌套子查询的相关行合并，Schema 为 outer + inner 拼接</li>
 * </ul>
 *
 * @see CorrelatedTuple 相关子查询场景下的行合并
 * @see ProjectTuple  JOIN 后可能再接 Project 算子裁剪列
 */
public class JoinTuple extends Tuple {
    /** JOIN 左（外表/驱动表）子树的当前行。 */
    private final Tuple leftTuple;
    /** JOIN 右（内表）子树的当前行。 */
    private final Tuple rightTuple;
    /** JOIN 输出列模式，由逻辑计划器生成。 */
    private final TabCol[] tupleSchema;

    /**
     * @param leftTuple    左子树元组
     * @param rightTuple   右子树元组
     * @param tabCol       合并后的输出 Schema
     */
    public JoinTuple(Tuple leftTuple, Tuple rightTuple, TabCol[] tabCol) {
        this.leftTuple = leftTuple;
        this.rightTuple = rightTuple;
        this.tupleSchema = tabCol;
    }

    /**
     * 左优先的列值查找：先查 leftTuple，未命中再查 rightTuple。
     *
     * @param tabCol 目标列
     * @return 列值；两侧均无该列时返回 null
     */
    @Override
    public Value getValue(TabCol tabCol) throws DBException {
        Value leftValue = leftTuple.getValue(tabCol);
        if (leftValue != null) {
            return leftValue;
        }
        return rightTuple.getValue(tabCol);
    }

    /** @return JOIN 输出的完整列模式 */
    @Override
    public TabCol[] getTupleSchema() {
        return tupleSchema;
    }

    /** 按 tupleSchema 顺序逐列调用 getValue，组装完整行。 */
    @Override
    public Value[] getValues() throws DBException {
        ArrayList<Value> values = new ArrayList<>();
        for (var tabcol : this.tupleSchema) {
            Value value = getValue(tabcol);
            values.add(value);
        }
        return values.toArray(new Value[0]);
    }
}
