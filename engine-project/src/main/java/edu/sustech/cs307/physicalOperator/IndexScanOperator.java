package edu.sustech.cs307.physicalOperator;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.meta.ColumnMeta;
import edu.sustech.cs307.record.Record;
import edu.sustech.cs307.tuple.Tuple;

import java.util.ArrayList;

/**
 * 通用索引扫描物理算子（占位 / 框架骨架类）。
 * 
 * 这个类是干什么的：设计上应作为与 SeqScanOperator 同级的叶子数据源算子，
 * 通过抽象索引接口（而非具体 B+ 树实现）定位 RID 并读堆表记录。
 * 当前版本中所有方法均为空实现或未实现，实际生产路径使用 BPlusTreeIndexScanOperator。
 * 
 * 
 * 和其他算子的关系：
 * 
 *   上游：无；
 *   下游：Filter、Project 等（若被启用）；
 *   逻辑对应：本类未接入 PhysicalPlanner；
 *       逻辑层 LogicalIndexScanOperator 直接映射到 BPlusTreeIndexScanOperator。
 * 
 * 
 * 
 * 对应作业：Task 3（索引） 的扩展点——若未来支持多种索引后端
 * （哈希索引、聚簇索引等），可在此类或其子类中实现统一 迭代器 接口，而不改动上层 Filter/Project。
 * 
 * * 相关：BPlusTreeIndexScanOperator（* @see InMemoryIndexScanOperator）
 */
public class IndexScanOperator implements PhysicalOperator {

    /**
     * 看还有没有下一行：占位实现，恒无下一行。
     */
    @Override
    public boolean hasNext() {
        return false;
    }

    /**
     * 打开算子，开始执行：占位实现，无实际操作。
     */
    @Override
    public void Begin() throws DBException {

    }

    /**
     * 移到下一行：占位实现，无实际操作。
     */
    @Override
    public void Next() {

    }

    /**
     * 取出当前这一行：占位实现，恒返回 null。
     */
    @Override
    public Tuple Current() {
        return null;
    }

    /**
     * 关闭算子，释放资源：占位实现，无资源需释放。
     */
    @Override
    public void Close() {

    }

    /**
     * 输出 Schema：占位实现，返回 null。
     */
    @Override
    public ArrayList<ColumnMeta> outputSchema() {
        return null;
    }
}
