package edu.sustech.cs307.physicalOperator;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.index.InMemoryOrderedIndex;
import edu.sustech.cs307.record.Record;
import edu.sustech.cs307.tuple.Tuple;
import edu.sustech.cs307.meta.ColumnMeta;

import java.util.ArrayList;

/**
 * 内存有序索引扫描物理算子（未实现 / 预留扩展）。
 * <p>
 * <b>Volcano 模型中的角色</b>：设计上作为基于 {@link InMemoryOrderedIndex} 的<b>叶子算子</b>，
 * 在单元测试或内存模式下通过有序结构（如 TreeMap）快速定位键值对应的记录，
 * 避免真实磁盘 I/O 与 BufferPool，便于隔离测试索引逻辑与存储层。
 * </p>
 * <p>
 * <b>与上下游算子的关系</b>：
 * <ul>
 *   <li><b>上游</b>：无，直接绑定内存索引实例；</li>
 *   <li><b>下游</b>：Filter、Project 等一元算子（若实现完整 Volcano 接口）；</li>
 *   <li><b>与 BPlusTreeIndexScanOperator 的区别</b>：后者走磁盘 B+ 树 + RecordManager；
 *       本类走纯内存索引，不经过 PhysicalPlanner 的 SQL 路径，主要用于测试或实验。</li>
 * </ul>
 * </p>
 * <p>
 * <b>当前状态</b>：所有 Volcano 接口方法抛出 {@code UnsupportedOperationException}，
 * 尚未接入查询执行管线。答辩时可说明：这是 Task 3 索引模块的测试辅助算子骨架，
 * 完整实现需参照 {@link BPlusTreeIndexScanOperator} 的 Begin/hasNext/Next/Current 状态机。
 * </p>
 * <p>
 * <b>Task 对应关系</b>：<b>Task 3（索引）</b> — 内存索引与 Volcano 执行模型的桥接（待实现）。
 * </p>
 *
 * @see InMemoryOrderedIndex
 * @see BPlusTreeIndexScanOperator
 */
public class InMemoryIndexScanOperator implements PhysicalOperator {

    /** 绑定的内存有序索引实例 */
    private InMemoryOrderedIndex index;

    /**
     * 构造内存索引扫描算子。
     *
     * @param index 内存有序索引
     */
    public InMemoryIndexScanOperator(InMemoryOrderedIndex index) {
        this.index = index;
    }

    /**
     * Volcano 探测：未实现。
     *
     * @throws UnsupportedOperationException 方法尚未实现
     */
    @Override
    public boolean hasNext() {
        throw new UnsupportedOperationException("Unimplemented method 'hasNext'");
    }

    /**
     * Volcano 打开：未实现。
     *
     * @throws UnsupportedOperationException 方法尚未实现
     */
    @Override
    public void Begin() throws DBException {
        throw new UnsupportedOperationException("Unimplemented method 'Begin'");
    }

    /**
     * Volcano 前进：未实现。
     *
     * @throws UnsupportedOperationException 方法尚未实现
     */
    @Override
    public void Next() {
        throw new UnsupportedOperationException("Unimplemented method 'Next'");
    }

    /**
     * Volcano 读取：未实现。
     *
     * @throws UnsupportedOperationException 方法尚未实现
     */
    @Override
    public Tuple Current() {
        throw new UnsupportedOperationException("Unimplemented method 'Current'");
    }

    /**
     * Volcano 关闭：未实现。
     *
     * @throws UnsupportedOperationException 方法尚未实现
     */
    @Override
    public void Close() {
        throw new UnsupportedOperationException("Unimplemented method 'Close'");
    }

    /**
     * 输出 Schema：未实现，返回 null。
     */
    @Override
    public ArrayList<ColumnMeta> outputSchema() {
        return null;
    }
}
