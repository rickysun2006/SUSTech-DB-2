package edu.sustech.cs307.index;

import java.util.Iterator;
import java.util.Map.Entry;

import edu.sustech.cs307.record.RID;
import edu.sustech.cs307.value.Value;

/**
 * 索引访问抽象接口：定义查询优化器与物理 IndexScan 算子所需的索引操作契约。
 * <p>
 * 索引将索引列的 {@link Value} 映射到堆表记录的 {@link RID}，
 * 使 {@code WHERE col = ?}、{@code WHERE col &lt; ?} 等谓词可以走索引扫描而非全表顺序扫描。
 * </p>
 *
 * <h3>实现类</h3>
 * <ul>
 *   <li>{@link BPlusTreeIndex} — 基于 B+ 树的磁盘/内存索引（Task 3 主实现）</li>
 *   <li>{@link InMemoryOrderedIndex} — 基于 {@code TreeMap} 的有序索引（含完整范围扫描，可作参考）</li>
 * </ul>
 *
 * <h3>扫描类型与 SQL 谓词的对应关系</h3>
 * <ul>
 *   <li>{@link #EqualTo} → {@code col = v}</li>
 *   <li>{@link #LessThan} → {@code col &lt; v} 或 {@code col &lt;= v}（isEqual 控制边界）</li>
 *   <li>{@link #MoreThan} → {@code col &gt; v} 或 {@code col &gt;= v}</li>
 *   <li>{@link #Range} → {@code col BETWEEN low AND high}</li>
 * </ul>
 */
public interface Index {
    /**
     * 等值查找：返回键等于 value 的 RID。
     *
     * @param value 索引键
     * @return 匹配的 RID，不存在时返回 null
     */
    RID EqualTo(Value value);

    /**
     * 小于扫描的迭代器。
     *
     * @param value   比较上界
     * @param isEqual 是否包含等于 value 的条目（{@code <=} vs {@code <}）
     * @return 满足条件的 (Value, RID) 条目迭代器
     */
    Iterator<Entry<Value, RID>> LessThan(Value value, boolean isEqual);

    /**
     * 大于扫描的迭代器。
     *
     * @param value   比较下界
     * @param isEqual 是否包含等于 value 的条目（{@code >=} vs {@code >}）
     * @return 满足条件的 (Value, RID) 条目迭代器
     */
    Iterator<Entry<Value, RID>> MoreThan(Value value, boolean isEqual);

    /**
     * 区间扫描的迭代器。
     *
     * @param low        区间下界
     * @param high       区间上界
     * @param leftEqual  是否包含下界（闭/开区间）
     * @param rightEqual 是否包含上界（闭/开区间）
     * @return 区间内的 (Value, RID) 条目迭代器
     */
    Iterator<Entry<Value, RID>> Range(Value low, Value high, boolean leftEqual, boolean rightEqual);
}
