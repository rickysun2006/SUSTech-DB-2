package edu.sustech.cs307.physicalOperator;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.meta.ColumnMeta;
import edu.sustech.cs307.tuple.Tuple;

import java.util.ArrayList;

/**
 * 物理算子统一接口，定义本数据库引擎在 Volcano（火山）迭代器模型 下的标准行为契约。
 * 
 * 迭代器 模型核心思想：查询执行是一棵算子树，数据流动采用自顶向下的拉取（Pull）模式——
 * 根算子（通常是最上层的 Project / Aggregate）向子算子请求下一行，子算子再递归向其子算子请求，
 * 直到最底层的算子（直接从表读数据）（SeqScan / IndexScan / Insert 等）从存储层取出数据，再逐层向上返回。
 * 每个算子只需实现「能否再出一行 / 取下一行 / 返回当前行」的接口，即可组合成任意复杂查询计划。
 * 
 * 
 * 标准调用协议（执行引擎 DBEntry / 测试代码均遵循此顺序）：
 * 
 *   #Begin() — 初始化算子状态，递归初始化所有子算子；
 *   循环：#hasNext() 判断是否还有输出 → #Next() 推进游标 → #Current() 读取当前行；
 *   #Close() — 释放资源（关闭文件句柄、清空缓存等）。
 * 
 * 
 * 
 * 与逻辑计划的关系：PhysicalPlanner.generateOperator 将逻辑计划树
 * （LogicalTableScanOperator、LogicalFilterOperator 等）递归映射为本接口的实现类，
 * 形成可执行的物理计划树。
 * 
 * 
 * 对应作业：本接口及全部实现类属于 Task 2（查询处理） 的执行层核心；
 * 其中 SeqScanOperator 同时依赖 Task 1（存储管理） 的 BufferPool / RecordManager；
 * BPlusTreeIndexScanOperator 属于 Task 3（索引） 的查询加速路径。
 * 
 * * 相关：PhysicalPlanner（* @see edu.sustech.cs307.tuple.Tuple）
 */
public interface PhysicalOperator {

    /**
     * 判断是否还能输出下一行元组（迭代器模型（上层向下层要数据）的「探测」步骤）。
     * 
     * 调用方（父算子或执行引擎）在 #Next() 之前先调用此方法；
     * 返回 true 表示至少还有一行可读，false 表示迭代结束。
     * 注意：不同算子对「是否已准备好当前行」的实现策略不同（如 Filter 会在此阶段预取并过滤）。
     * 
     *
     * @return 若仍有下一行则返回 true，否则返回 false
     * @throws DBException 存储层或表达式求值失败时抛出
     */
    boolean hasNext() throws DBException;

    /**
     * 初始化算子，开启一次新的扫描/执行周期（迭代器 模型的「打开」步骤）。
     * 
     * 必须在使用 #hasNext() / #Next() 之前调用且仅调用一次。
     * 有一个输入的算子应递归调用子算子的 Begin()；最底层的算子（直接从表读数据）在此打开表文件或索引；
     * 部分算子（Sort、Aggregate、Insert、Update）会在此阶段完成主要计算工作（物化或写入）。
     * 
     *
     * @throws DBException 打开文件、读取元数据等初始化失败时抛出
     */
    void Begin() throws DBException;

    /**
     * 推进迭代器到下一行（迭代器模型（上层向下层要数据）的「前进」步骤）。
     * 
     * 调用前通常已通过 #hasNext() 确认有数据；调用后应通过 #Current() 读取结果。
     * 本方法可能递归驱动子算子的 Next()，并在当前算子层完成投影、过滤、连接等变换。
     * 
     *
     * @throws DBException 子算子执行或本算子处理失败时抛出
     */
    void Next() throws DBException;

    /**
     * 返回当前迭代位置的元组（迭代器模型（上层向下层要数据）的「读取」步骤）。
     * 
     * 必须在成功调用 #Next() 之后调用（部分算子在 #hasNext() 预取后也可读取）。
     * 返回 null 表示当前无有效行（迭代结束或未初始化）。
     * 
     *
     * @return 当前行的 Tuple，无数据时为 null
     */
    Tuple Current();

    /**
     * 关闭算子并释放资源（迭代器 模型的「关闭」步骤）。
     * 
     * 应递归关闭所有子算子；最底层的算子（直接从表读数据）在此关闭 RecordFileHandle、
     * 清空物化缓存等。多次调用应安全（幂等）。
     * 
     */
    void Close();

    /**
     * 返回本算子输出元组的列模式（Schema），供上层算子或结果集格式化使用。
     * 
     * 投影算子会裁剪列；连接算子会合并左右子树的 Schema；DML 算子返回受影响行数等虚拟列。
     * 
     *
     * @return 输出列的 ColumnMeta 列表
     */
    ArrayList<ColumnMeta> outputSchema();
}
