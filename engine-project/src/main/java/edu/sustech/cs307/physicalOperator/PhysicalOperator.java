package edu.sustech.cs307.physicalOperator;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.meta.ColumnMeta;
import edu.sustech.cs307.tuple.Tuple;

import java.util.ArrayList;

/**
 * 物理算子统一接口，定义本数据库引擎在 <b>Volcano（火山）迭代器模型</b> 下的标准行为契约。
 * <p>
 * <b>Volcano 模型核心思想</b>：查询执行是一棵算子树，数据流动采用<b>自顶向下的拉取（Pull）</b>模式——
 * 根算子（通常是最上层的 Project / Aggregate）向子算子请求下一行，子算子再递归向其子算子请求，
 * 直到叶子算子（SeqScan / IndexScan / Insert 等）从存储层取出数据，再逐层向上返回。
 * 每个算子只需实现「能否再出一行 / 取下一行 / 返回当前行」的接口，即可组合成任意复杂查询计划。
 * </p>
 * <p>
 * <b>标准调用协议</b>（执行引擎 {@code DBEntry} / 测试代码均遵循此顺序）：
 * <ol>
 *   <li>{@link #Begin()} — 初始化算子状态，递归初始化所有子算子；</li>
 *   <li>循环：{@link #hasNext()} 判断是否还有输出 → {@link #Next()} 推进游标 → {@link #Current()} 读取当前行；</li>
 *   <li>{@link #Close()} — 释放资源（关闭文件句柄、清空缓存等）。</li>
 * </ol>
 * </p>
 * <p>
 * <b>与逻辑计划的关系</b>：{@code PhysicalPlanner.generateOperator} 将逻辑算子树
 * （{@code LogicalTableScanOperator}、{@code LogicalFilterOperator} 等）递归映射为本接口的实现类，
 * 形成可执行的物理计划树。
 * </p>
 * <p>
 * <b>Task 对应关系</b>：本接口及全部实现类属于 <b>Task 2（查询处理）</b> 的执行层核心；
 * 其中 {@code SeqScanOperator} 同时依赖 <b>Task 1（存储管理）</b> 的 BufferPool / RecordManager；
 * {@code BPlusTreeIndexScanOperator} 属于 <b>Task 3（索引）</b> 的查询加速路径。
 * </p>
 *
 * @see edu.sustech.cs307.optimizer.PhysicalPlanner
 * @see edu.sustech.cs307.tuple.Tuple
 */
public interface PhysicalOperator {

    /**
     * 判断是否还能输出下一行元组（Volcano 拉取模型的「探测」步骤）。
     * <p>
     * 调用方（父算子或执行引擎）在 {@link #Next()} 之前先调用此方法；
     * 返回 {@code true} 表示至少还有一行可读，{@code false} 表示迭代结束。
     * 注意：不同算子对「是否已准备好当前行」的实现策略不同（如 Filter 会在此阶段预取并过滤）。
     * </p>
     *
     * @return 若仍有下一行则返回 {@code true}，否则返回 {@code false}
     * @throws DBException 存储层或表达式求值失败时抛出
     */
    boolean hasNext() throws DBException;

    /**
     * 初始化算子，开启一次新的扫描/执行周期（Volcano 模型的「打开」步骤）。
     * <p>
     * 必须在使用 {@link #hasNext()} / {@link #Next()} 之前调用且仅调用一次。
     * 一元算子应递归调用子算子的 {@code Begin()}；叶子算子在此打开表文件或索引；
     * 部分算子（Sort、Aggregate、Insert、Update）会在此阶段完成主要计算工作（物化或写入）。
     * </p>
     *
     * @throws DBException 打开文件、读取元数据等初始化失败时抛出
     */
    void Begin() throws DBException;

    /**
     * 推进迭代器到下一行（Volcano 拉取模型的「前进」步骤）。
     * <p>
     * 调用前通常已通过 {@link #hasNext()} 确认有数据；调用后应通过 {@link #Current()} 读取结果。
     * 本方法可能递归驱动子算子的 {@code Next()}，并在当前算子层完成投影、过滤、连接等变换。
     * </p>
     *
     * @throws DBException 子算子执行或本算子处理失败时抛出
     */
    void Next() throws DBException;

    /**
     * 返回当前迭代位置的元组（Volcano 拉取模型的「读取」步骤）。
     * <p>
     * 必须在成功调用 {@link #Next()} 之后调用（部分算子在 {@link #hasNext()} 预取后也可读取）。
     * 返回 {@code null} 表示当前无有效行（迭代结束或未初始化）。
     * </p>
     *
     * @return 当前行的 {@link Tuple}，无数据时为 {@code null}
     */
    Tuple Current();

    /**
     * 关闭算子并释放资源（Volcano 模型的「关闭」步骤）。
     * <p>
     * 应递归关闭所有子算子；叶子算子在此关闭 {@code RecordFileHandle}、
     * 清空物化缓存等。多次调用应安全（幂等）。
     * </p>
     */
    void Close();

    /**
     * 返回本算子输出元组的列模式（Schema），供上层算子或结果集格式化使用。
     * <p>
     * 投影算子会裁剪列；连接算子会合并左右子树的 Schema；DML 算子返回受影响行数等虚拟列。
     * </p>
     *
     * @return 输出列的 {@link ColumnMeta} 列表
     */
    ArrayList<ColumnMeta> outputSchema();
}
