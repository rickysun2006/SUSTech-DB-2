package edu.sustech.cs307.index;

import edu.sustech.cs307.index.bptree.BPlusTree;
import edu.sustech.cs307.record.RID;
import edu.sustech.cs307.value.Value;

import java.util.Collections;
import java.util.Iterator;
import java.util.Map.Entry;

/**
 * B+ 树索引适配器（Task 3 索引扫描的核心组件）。
 * <p>
 * 本类实现 {@link Index} 接口，内部持有一棵泛型 {@link BPlusTree}{@code <ValueComparable, RID>}。
 * 键（Key）为索引列的 {@link Value}（通过 {@link ValueComparable} 包装以支持 B+ 树排序），
 * 值（Value）为指向堆表记录的 {@link RID}（页号 + 槽号）。
 * </p>
 *
 * <h3>索引生命周期</h3>
 * <ol>
 *   <li><b>CREATE INDEX</b>：{@link edu.sustech.cs307.meta.MetaManager#createIndex} 写入元数据，
 *       引擎对表做全表扫描，逐行调用 {@link #insert(Value, RID)} 构建 B+ 树；</li>
 *   <li><b>INSERT</b>：插入堆记录后同步 {@link #insert} 更新索引；</li>
 *   <li><b>DELETE</b>：删除堆记录后同步 {@link #delete} 移除索引项；</li>
 *   <li><b>SELECT ... WHERE col = ?</b>：优化器选择 IndexScan，调用 {@link #EqualTo(Value)} 得 RID，
 *       再通过 {@link edu.sustech.cs307.tuple.TableTuple} 读取完整行。</li>
 * </ol>
 *
 * <h3>索引扫描接口（答辩要点 — Task 3）</h3>
 * <table>
 *   <tr><th>方法</th><th>语义</th><th>当前实现状态</th></tr>
 *   <tr><td>{@link #EqualTo}</td><td>等值查找：{@code WHERE col = v}</td><td>已实现（B+ 树 search）</td></tr>
 *   <tr><td>{@link #LessThan}</td><td>范围扫描：{@code WHERE col &lt; v}</td><td>待扩展（返回空迭代器）</td></tr>
 *   <tr><td>{@link #MoreThan}</td><td>范围扫描：{@code WHERE col &gt; v}</td><td>待扩展</td></tr>
 *   <tr><td>{@link #Range}</td><td>区间扫描：{@code WHERE col BETWEEN low AND high}</td><td>待扩展</td></tr>
 * </table>
 * <p>
 * 范围扫描可基于 {@link BPlusTree#searchRange} 实现叶子节点链表顺序遍历。
 * 参考 {@link InMemoryOrderedIndex} 中基于 {@code TreeMap} 的范围查询实现。
 * </p>
 *
 * @see BPlusTree 通用 B+ 树数据结构（内部节点 + 叶子节点 + 分裂/合并）
 * @see ValueComparable 使 Value 满足 Comparable，供 B+ 树键排序
 * @see InMemoryOrderedIndex 基于 TreeMap 的有序索引（含完整范围扫描）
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
     * 等值索引查找：{@code WHERE index_col = value}。
     * <p>
     * 从根节点沿内部节点的二分查找下沉到叶子节点，
     * 在叶子中二分定位键，返回关联的 RID；未找到返回 null。
     * </p>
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
        return Collections.emptyIterator();
    }

    /**
     * 大于扫描：遍历所有 key &gt; value（或 &gt;=，取决于 isEqual）的条目。
     * 当前为占位实现。
     */
    @Override
    public Iterator<Entry<Value, RID>> MoreThan(Value value, boolean isEqual) {
        return Collections.emptyIterator();
    }

    /**
     * 区间扫描：[low, high] 范围内的所有索引条目。
     * 当前为占位实现；B+ 树叶子链表支持高效顺序范围扫描。
     */
    @Override
    public Iterator<Entry<Value, RID>> Range(Value low, Value high, boolean leftEqual, boolean rightEqual) {
        return Collections.emptyIterator();
    }
}
