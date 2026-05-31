package edu.sustech.cs307.physicalOperator;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.meta.ColumnMeta;
import edu.sustech.cs307.record.Record;
import edu.sustech.cs307.tuple.Tuple;

import java.util.ArrayList;

/**
 * 通用索引扫描物理算子（占位 / 框架骨架类）。
 * <p>
 * <b>Volcano 模型中的角色</b>：设计上应作为与 {@link SeqScanOperator} 同级的<b>叶子数据源算子</b>，
 * 通过抽象索引接口（而非具体 B+ 树实现）定位 RID 并读堆表记录。
 * 当前版本中<b>所有方法均为空实现或未实现</b>，实际生产路径使用 {@link BPlusTreeIndexScanOperator}。
 * </p>
 * <p>
 * <b>与上下游算子的关系</b>：
 * <ul>
 *   <li><b>上游</b>：无；</li>
 *   <li><b>下游</b>：Filter、Project 等（若被启用）；</li>
 *   <li><b>逻辑对应</b>：本类未接入 {@code PhysicalPlanner}；
 *       逻辑层 {@code LogicalIndexScanOperator} 直接映射到 {@code BPlusTreeIndexScanOperator}。</li>
 * </ul>
 * </p>
 * <p>
 * <b>Task 对应关系</b>：<b>Task 3（索引）</b> 的扩展点——若未来支持多种索引后端
 * （哈希索引、聚簇索引等），可在此类或其子类中实现统一 Volcano 接口，而不改动上层 Filter/Project。
 * </p>
 *
 * @see BPlusTreeIndexScanOperator
 * @see InMemoryIndexScanOperator
 */
public class IndexScanOperator implements PhysicalOperator {

    /**
     * Volcano 探测：占位实现，恒无下一行。
     */
    @Override
    public boolean hasNext() {
        return false;
    }

    /**
     * Volcano 打开：占位实现，无实际操作。
     */
    @Override
    public void Begin() throws DBException {

    }

    /**
     * Volcano 前进：占位实现，无实际操作。
     */
    @Override
    public void Next() {

    }

    /**
     * Volcano 读取：占位实现，恒返回 null。
     */
    @Override
    public Tuple Current() {
        return null;
    }

    /**
     * Volcano 关闭：占位实现，无资源需释放。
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
