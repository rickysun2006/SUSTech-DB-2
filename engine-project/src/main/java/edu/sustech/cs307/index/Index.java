package edu.sustech.cs307.index;

import java.util.Iterator;
import java.util.Map.Entry;

import edu.sustech.cs307.record.RID;
import edu.sustech.cs307.value.Value;

/**
 * 索引访问抽象接口：定义查询优化器与物理 IndexScan 算子所需的索引操作契约。
 * 
 * 索引将索引列的 Value 映射到堆表记录的 RID，
 * 使 WHERE col = ?、WHERE col &lt; ? 等谓词可以走索引扫描而非全表顺序扫描。
 * 
 *
 * <h3>实现类</h3>
 * 
 *   BPlusTreeIndex — 基于 B+ 树的磁盘/内存索引（Task 3 主实现）
 *   InMemoryOrderedIndex — 基于 TreeMap 的有序索引（含完整范围扫描，可作参考）
 * 
 *
 * <h3>扫描类型与 SQL 谓词的对应关系</h3>
 * 
 *   #EqualTo → col = v
 *   #LessThan → col &lt; v 或 col &lt;= v（isEqual 控制边界）
 *   #MoreThan → col &gt; v 或 col &gt;= v
 *   #Range → col BETWEEN low AND high
 * 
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
     * @param isEqual 是否包含等于 value 的条目（<= vs <）
     * @return 满足条件的 (Value, RID) 条目迭代器
     */
    Iterator<Entry<Value, RID>> LessThan(Value value, boolean isEqual);

    /**
     * 大于扫描的迭代器。
     *
     * @param value   比较下界
     * @param isEqual 是否包含等于 value 的条目（>= vs >）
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
