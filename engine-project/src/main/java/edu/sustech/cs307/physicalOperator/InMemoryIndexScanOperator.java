package edu.sustech.cs307.physicalOperator;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.index.InMemoryOrderedIndex;
import edu.sustech.cs307.record.Record;
import edu.sustech.cs307.tuple.Tuple;
import edu.sustech.cs307.meta.ColumnMeta;

import java.util.ArrayList;

/**
 * 内存有序索引扫描物理算子（未实现 / 预留扩展）。
 * 
 * 这个类是干什么的：设计上作为基于 InMemoryOrderedIndex 的最底层的算子（直接从表读数据），
 * 在单元测试或内存模式下通过有序结构（如 TreeMap）快速定位键值对应的记录，
 * 避免真实磁盘 I/O 与 BufferPool，便于隔离测试索引逻辑与存储层。
 * 
 * 
 * 和其他算子的关系：
 * 
 *   上游：无，直接绑定内存索引实例；
 *   下游：Filter、Project 等有一个输入的算子（若实现完整 迭代器 接口）；
 *   与 BPlusTreeIndexScanOperator 的区别：后者走磁盘 B+ 树 + RecordManager；
 *       本类走纯内存索引，不经过 PhysicalPlanner 的 SQL 路径，主要用于测试或实验。
 * 
 * 
 * 
 * 当前状态：所有 迭代器 接口方法抛出 UnsupportedOperationException，
 * 尚未接入查询执行管线。答辩时可说明：这是 Task 3 索引模块的测试辅助算子骨架，
 * 完整实现需参照 BPlusTreeIndexScanOperator 的 Begin/hasNext/Next/Current 状态机。
 * 
 * 
 * 对应作业：Task 3（索引） — 内存索引与 迭代器 执行模型的桥接（待实现）。
 * 
 * * 相关：InMemoryOrderedIndex（* @see BPlusTreeIndexScanOperator）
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
     * 看还有没有下一行：未实现。
     *
     * @throws UnsupportedOperationException 方法尚未实现
     */
    @Override
    public boolean hasNext() {
        throw new UnsupportedOperationException("Unimplemented method 'hasNext'");
    }

    /**
     * 打开算子，开始执行：未实现。
     *
     * @throws UnsupportedOperationException 方法尚未实现
     */
    @Override
    public void Begin() throws DBException {
        throw new UnsupportedOperationException("Unimplemented method 'Begin'");
    }

    /**
     * 移到下一行：未实现。
     *
     * @throws UnsupportedOperationException 方法尚未实现
     */
    @Override
    public void Next() {
        throw new UnsupportedOperationException("Unimplemented method 'Next'");
    }

    /**
     * 取出当前这一行：未实现。
     *
     * @throws UnsupportedOperationException 方法尚未实现
     */
    @Override
    public Tuple Current() {
        throw new UnsupportedOperationException("Unimplemented method 'Current'");
    }

    /**
     * 关闭算子，释放资源：未实现。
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
