package edu.sustech.cs307.value;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;

/**
 * 值比较器（ValueComparer）：引擎中所有 Value 间大小比较的统一入口。
 * <p>
 * 被 WHERE 谓词求值（{@link edu.sustech.cs307.tuple.Tuple}、
 * {@link edu.sustech.cs307.optimizer.ExpressionEvaluator}）、
 * ORDER BY 排序、B+ 树键比较（{@link edu.sustech.cs307.index.ValueComparable}）
 * 等模块共同依赖。
 * </p>
 *
 * <h3>比较语义（答辩要点）</h3>
 * <pre>
 * compare(v1, v2):
 *   v1 == null  → 返回 -1（NULL 视为最小）
 *   v2 == null  → 返回  1
 *   type 不同   → 抛出 WRONG_COMPARISON_TYPE 异常
 *   type 相同   → 按类型比较：
 *     INTEGER → Long.compare
 *     FLOAT   → Double.compare
 *     CHAR    → trim 后 String.compareTo（忽略尾部空格）
 * </pre>
 *
 * <h3>返回值约定</h3>
 * <ul>
 *   <li>返回 {@code 1} 表示 v1 &gt; v2</li>
 *   <li>返回 {@code 0} 表示 v1 = v2</li>
 *   <li>返回 {@code -1} 表示 v1 &lt; v2</li>
 * </ul>
 *
 * @see Value      被比较的值
 * @see ValueType  类型一致性检查
 */
public class ValueComparer {
    /**
     * 比较两个 Value 的大小。
     *
     * @param v1 左操作数
     * @param v2 右操作数
     * @return -1 / 0 / 1 表示小于 / 等于 / 大于
     * @throws DBException 类型不匹配时抛出
     */
    public static int compare(Value v1, Value v2) throws DBException {
        if (v1 == null) {
            return -1;
        }
        if (v2 == null) {
            return 1;
        }
        if (v1.type != v2.type) {
            throw new DBException(ExceptionTypes.WrongComparisonError(v1.type, v2.type));
        }
        switch (v1.type) {
            case INTEGER:
                Long i1 = (Long) v1.value;
                Long i2 = (Long) v2.value;
                return Long.compare(i1, i2);
            case FLOAT:
                Double d1 = (Double) v1.value;
                Double d2 = (Double) v2.value;
                return Double.compare(d1, d2);
            case CHAR:
                String s1 = (String) v1.value;
                s1=s1.trim();
                String s2 = (String) v2.value;
                s2=s2.trim();
                return s1.compareTo(s2);
            default:
                throw new DBException(ExceptionTypes.WrongComparisonError(v1.type, v2.type));
        }
    }
}
