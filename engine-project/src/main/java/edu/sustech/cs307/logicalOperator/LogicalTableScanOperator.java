package edu.sustech.cs307.logicalOperator;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.system.DBManager;

import java.util.Collections;

/**
 * 逻辑全表扫描算子，对应关系代数中的 <b>Scan(R)</b>，从指定基表读取全部元组。
 * <p>
 * <b>逻辑计划节点含义</b>：表示「需要访问表 {@code tableName} 上的所有行（尚未施加 WHERE/JOIN 等约束）」。
 * 输出 schema 为该表全部列，由后续 Filter / Project 等算子进一步裁剪。
 * <p>
 * <b>在 LogicalPlanner 树中的位置</b>：
 * <ul>
 *   <li><b>SELECT</b>：作为 {@code handleSelect} 构建的树的<b>初始叶节点</b>，对应 {@code FROM} 子句中的主表；
 *       每增加一个 {@code JOIN}，右表也会新建一个 {@code LogicalTableScanOperator} 作为 Join 的右子树。</li>
 *   <li><b>UPDATE</b>：作为 {@code handleUpdate} 中 {@code LogicalUpdateOperator} 的唯一子节点，
 *       用于扫描待更新表的全部行（WHERE 条件在物理层由 UpdateOperator 处理）。</li>
 *   <li>构造时通过 {@link DBManager#isTableExists(String)} 校验表存在，不存在则抛异常。</li>
 * </ul>
 * <p>
 * <b>与 PhysicalPlanner 的对应</b>：
 * {@link edu.sustech.cs307.optimizer.PhysicalPlanner#handleTableScan} 将其映射为
 * {@link edu.sustech.cs307.physicalOperator.SeqScanOperator}，通过页式存储顺序读取磁盘数据页。
 * <p>
 * <b>优化说明</b>：若上层 Filter 满足「列 = 常量」且该列有 B+ 树索引，
 * {@link edu.sustech.cs307.optimizer.IndexScanOptimizer} 可能将
 * {@code Filter → TableScan} 替换为 {@link LogicalIndexScanOperator}（不再经过本算子）。
 *
 * @see LogicalFilterOperator
 * @see LogicalJoinOperator
 * @see LogicalIndexScanOperator
 */
public class LogicalTableScanOperator extends LogicalOperator {
    /** 被扫描的表名，与元数据 {@code TableMeta} 中的名称一致。 */
    private final String tableName;
    /** 数据库管理器，构造时用于校验表是否存在。 */
    private final DBManager dbManager;

    /**
     * 创建对指定表的全表扫描逻辑节点。
     *
     * @param tableName 表名（来自 SQL {@code FROM} / {@code UPDATE} 子句）
     * @param dbManager 数据库管理器，用于元数据校验
     * @throws DBException 表不存在时抛出 {@code TableDoesNotExist}
     */
    public LogicalTableScanOperator(String tableName, DBManager dbManager) throws DBException {
        super(Collections.emptyList()); // TableScan 没有子节点
        this.tableName = tableName;
        this.dbManager = dbManager;
        if (!dbManager.isTableExists(tableName)) {
            throw new DBException(ExceptionTypes.TableDoesNotExist(tableName));
        }
    }

    /**
     * @return 被扫描的表名
     */
    public String getTableName() {
        return tableName;
    }

    @Override
    public String toString() {
        return "TableScanOperator(table=" + tableName + ")";
    }
}
