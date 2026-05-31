package edu.sustech.cs307.tuple;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.meta.TabCol;
import edu.sustech.cs307.value.Value;

/**
 * 相关子查询元组（Correlated Tuple）：将外层查询的当前行与内层子查询的当前行合并为一个逻辑元组。
 * <p>
 * 在 SQL 的相关子查询（Correlated Subquery）中，内层 SELECT 的 WHERE 条件引用了外层表的列，
 * 例如 {@code SELECT * FROM emp e WHERE salary > (SELECT AVG(salary) FROM emp WHERE dept = e.dept)}。
 * 对内层查询的每一行，引擎需要同时访问外层行 {@code e} 和内层行的列值。
 * {@code CorrelatedTuple} 通过“内层优先、外层兜底”的列查找策略实现这一点。
 * </p>
 *
 * <h3>列查找策略（答辩要点）</h3>
 * <pre>
 * getValue(tabCol):
 *   1. 先向内层元组 innerTuple 查询 → 若命中则返回（内层列优先）
 *   2. 若内层返回 null → 向外层元组 outerTuple 查询（引用外层相关列）
 * </pre>
 * <p>
 * 该策略与 {@link JoinTuple} 的“左优先”类似，但语义不同：
 * {@code CorrelatedTuple} 专门服务于嵌套查询的列可见性规则，
 * 而 {@code JoinTuple} 服务于二元 JOIN 结果的列合并。
 * </p>
 *
 * <h3>与 ExpressionEvaluator / IN / EXISTS 的关系</h3>
 * <p>
 * {@link edu.sustech.cs307.optimizer.ExpressionEvaluator} 在处理 IN、EXISTS 等子查询表达式时，
 * 会将外层当前行 {@code outerTuple} 与内层扫描得到的行 {@code innerTuple}
 * 包装为 {@code CorrelatedTuple}，再对该合并元组求值 WHERE 条件。
 * 这样内层 WHERE 中的 {@code e.dept} 等外层列引用可以通过 {@code outerTuple} 解析，
 * 而内层 SELECT 列表中的列则通过 {@code innerTuple} 解析。
 * </p>
 *
 * @see edu.sustech.cs307.optimizer.ExpressionEvaluator#evaluateExists  EXISTS 子查询求值
 * @see edu.sustech.cs307.optimizer.ExpressionEvaluator#evaluateIn       IN 子查询求值
 * @see JoinTuple  二元 JOIN 结果的列合并（非相关子查询场景）
 */
public class CorrelatedTuple extends Tuple {
    /** 外层查询的当前行元组（相关列的数据来源）。 */
    private final Tuple outerTuple;
    /** 内层子查询的当前行元组（子查询 SELECT 列表列的数据来源）。 */
    private final Tuple innerTuple;

    /**
     * @param outerTuple 外层查询当前行
     * @param innerTuple 内层子查询当前行
     */
    public CorrelatedTuple(Tuple outerTuple, Tuple innerTuple) {
        this.outerTuple = outerTuple;
        this.innerTuple = innerTuple;
    }

    /**
     * 内层优先、外层兜底的列值查找。
     * 若列名仅存在于外层（相关引用），内层返回 null 后由外层提供值。
     */
    @Override
    public Value getValue(TabCol tabCol) throws DBException {
        Value innerValue = innerTuple.getValue(tabCol);
        if (innerValue != null) {
            return innerValue;
        }
        return outerTuple.getValue(tabCol);
    }

    /**
     * 合并外层与内层的 Schema：先外层全部列，再内层全部列。
     * 顺序与 SQL 嵌套查询的列可见性一致。
     */
    @Override
    public TabCol[] getTupleSchema() {
        TabCol[] outerSchema = outerTuple.getTupleSchema();
        TabCol[] innerSchema = innerTuple.getTupleSchema();
        TabCol[] combined = new TabCol[outerSchema.length + innerSchema.length];
        System.arraycopy(outerSchema, 0, combined, 0, outerSchema.length);
        System.arraycopy(innerSchema, 0, combined, outerSchema.length, innerSchema.length);
        return combined;
    }

    /** 按 Schema 顺序返回外层值 + 内层值的拼接数组。 */
    @Override
    public Value[] getValues() throws DBException {
        Value[] outerValues = outerTuple.getValues();
        Value[] innerValues = innerTuple.getValues();
        Value[] combined = new Value[outerValues.length + innerValues.length];
        System.arraycopy(outerValues, 0, combined, 0, outerValues.length);
        System.arraycopy(innerValues, 0, combined, outerValues.length, innerValues.length);
        return combined;
    }
}
