package edu.sustech.cs307.index;

import edu.sustech.cs307.index.bptree.BPlusTree;
import edu.sustech.cs307.index.bptree.BPlusTree.RangePolicy;
import edu.sustech.cs307.record.RID;
import edu.sustech.cs307.value.Value;

import java.util.AbstractMap;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map.Entry;

/**
 * B+ 树索引适配器（Task 3 索引扫描的核心组件）。
 * 
 * 本类实现 Index 接口，内部持有一棵泛型 BPlusTree<ValueComparable, RID>。
 * 键（Key）为索引列的 Value（通过 ValueComparable 包装以支持 B+ 树排序），
 * 值（Value）为指向堆表记录的 RID（页号 + 槽号）。
 * 
 *
 * <h3>索引生命周期</h3>
 * 
 *   CREATE INDEX：MetaManager#createIndex 写入元数据，
 *       引擎对表做全表扫描，逐行调用 RID) 构建 B+ 树；
 *   INSERT：插入堆记录后同步 #insert 更新索引；
 *   DELETE：删除堆记录后同步 #delete 移除索引项；
 *   SELECT ... WHERE col = ?：优化器选择 IndexScan，调用 #EqualTo(Value) 得 RID，
 *       再通过 TableTuple 读取完整行。
 * 
 *
 * <h3>索引扫描接口（答辩要点 — Task 3）</h3>
 * <table>
 *   <tr><th>方法</th><th>语义</th><th>当前实现状态</th></tr>
 *   <tr><td>#EqualTo</td><td>等值查找：WHERE col = v</td><td>已实现（B+ 树 search）</td></tr>
 *   <tr><td>#LessThan</td><td>范围扫描：WHERE col &lt; v</td><td>待扩展（返回空迭代器）</td></tr>
 *   <tr><td>#MoreThan</td><td>范围扫描：WHERE col &gt; v</td><td>待扩展</td></tr>
 *   <tr><td>#Range</td><td>区间扫描：WHERE col BETWEEN low AND high</td><td>待扩展</td></tr>
 * </table>
 * 
 * 范围扫描可基于 BPlusTree#searchRange 实现叶子节点链表顺序遍历。
 * 参考 InMemoryOrderedIndex 中基于 TreeMap 的范围查询实现。
 * 
 * * 相关：BPlusTree（通用 B+ 树数据结构（内部节点 + 叶子节点 + 分裂/合并））
 * 相关：ValueComparable（使 Value 满足 Comparable，供 B+ 树键排序）
 * 相关：InMemoryOrderedIndex（基于 TreeMap 的有序索引（含完整范围扫描））
 */
public class BPlusTreeIndex implements Index {
    /** 底层 B+ 树：键为索引列值，值为堆记录 RID。 */
    private BPlusTree<ValueComparable, RID> tree;

    /** 创建一棵默认分支因子（128）的空 B+ 树索引。 */
    public BPlusTreeIndex() {
        this.tree = new BPlusTree<>();
    }

    /**
     * 向索引插入一条 (索引键, RID) 映射。
     * 若键已存在则覆盖（更新 RID）。
     *
     * @param key 索引列的值
     * @param rid 对应堆记录的物理地址
     */
    public void insert(Value key, RID rid) {
        tree.insert(new ValueComparable(key), rid);
    }

    /**
     * 从索引中删除指定键的映射。
     *
     * @param key 待删除的索引键
     */
    public void delete(Value key) {
        tree.delete(new ValueComparable(key));
    }

    /** 清空索引，重建空 B+ 树（DROP INDEX 或重建索引时使用）。 */
    public void clear() {
        this.tree = new BPlusTree<>();
    }

    /** @return B+ 树的层级结构字符串，用于调试与答辩演示 */
    public String printTree() {
        return tree.toString();
    }

    /**
     * 等值索引查找：WHERE index_col = value。
     * 
     * 从根节点沿内部节点的二分查找下沉到叶子节点，
     * 在叶子中二分定位键，返回关联的 RID；未找到返回 null。
     * 
     *
     * @param value 查找的索引键
     * @return 匹配的 RID，不存在时返回 null
     */
    @Override
    public RID EqualTo(Value value) {
        return tree.search(new ValueComparable(value));
    }

    /**
     * 小于扫描：遍历所有 key &lt; value（或 &lt;=，取决于 isEqual）的条目。
     * 当前为占位实现，Task 3 扩展时可调用 BPlusTree.searchRange。
     */
    @Override
    public Iterator<Entry<Value, RID>> LessThan(Value value, boolean isEqual) {
        ValueComparable min = tree.getMinKey();
        if (min == null) {
            return Collections.emptyIterator();
        }
        RangePolicy upperPolicy = isEqual ? RangePolicy.INCLUSIVE : RangePolicy.EXCLUSIVE;
        return toEntryIterator(tree.searchRangeEntries(min, RangePolicy.INCLUSIVE,
                new ValueComparable(value), upperPolicy));
    }

    @Override
    public Iterator<Entry<Value, RID>> MoreThan(Value value, boolean isEqual) {
        ValueComparable max = tree.getMaxKey();
        if (max == null) {
            return Collections.emptyIterator();
        }
        RangePolicy lowerPolicy = isEqual ? RangePolicy.INCLUSIVE : RangePolicy.EXCLUSIVE;
        return toEntryIterator(tree.searchRangeEntries(new ValueComparable(value), lowerPolicy,
                max, RangePolicy.INCLUSIVE));
    }

    @Override
    public Iterator<Entry<Value, RID>> Range(Value low, Value high, boolean leftEqual, boolean rightEqual) {
        if (tree.getMinKey() == null) {
            return Collections.emptyIterator();
        }
        RangePolicy lowerPolicy = leftEqual ? RangePolicy.INCLUSIVE : RangePolicy.EXCLUSIVE;
        RangePolicy upperPolicy = rightEqual ? RangePolicy.INCLUSIVE : RangePolicy.EXCLUSIVE;
        return toEntryIterator(tree.searchRangeEntries(new ValueComparable(low), lowerPolicy,
                new ValueComparable(high), upperPolicy));
    }

    private Iterator<Entry<Value, RID>> toEntryIterator(
            List<java.util.Map.Entry<ValueComparable, RID>> entries) {
        List<Entry<Value, RID>> converted = new java.util.ArrayList<>(entries.size());
        for (java.util.Map.Entry<ValueComparable, RID> entry : entries) {
            converted.add(new AbstractMap.SimpleEntry<>(entry.getKey().getValue(), entry.getValue()));
        }
        return converted.iterator();
    }
}
