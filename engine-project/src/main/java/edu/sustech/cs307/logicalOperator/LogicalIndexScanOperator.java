package edu.sustech.cs307.logicalOperator;

import java.util.Collections;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.system.DBManager;
import edu.sustech.cs307.value.Value;

/**
 * 逻辑索引扫描算子，表示通过 B+ 树索引按等值条件定位元组，而非全表顺序扫描。
 * 
 * 逻辑计划节点含义：语义上等价于 σ_{column = lookupValue(R)}，但实现上利用索引
 * 直接定位满足 columnName = lookupValue 的行，避免扫描整张表。
 * 
 * 在 LogicalPlanner 树中的位置：
 * 本算子不是由 LogicalPlanner.handleSelect 直接创建，而是由
 * IndexScanOptimizer#tryOptimizeFilterScan 在
 * LogicalPlanner 构建完 Filter → TableScan 后做逻辑优化替换：
 * 
 *   优化前：LogicalFilterOperator → LogicalTableScanOperator
 *   优化后：LogicalIndexScanOperator（Filter 被「吸收」进索引查找条件）
 * 
 * 触发条件：WHERE 为单列等值比较（col = 常量），且该列存在可用索引。
 * 在最终计划树中通常位于 Project/Aggregate 之下，作为数据源叶节点（无子节点）。
 * 
 * 与 PhysicalPlanner 的对应：
 * PhysicalPlanner#handleIndexScan 映射为
 * BPlusTreeIndexScanOperator，
 * 在索引文件中查找键值并回表读取对应数据页元组。
 * 
 * 答辩要点：这是本引擎中「逻辑优化改变计划形状、物理层选用不同访问路径」的典型例子；
 * EXPLAIN 输出中若出现 IndexScan，说明优化器成功利用了索引。
 * * 相关：IndexScanOptimizer（* @see LogicalTableScanOperator）
 */
public class LogicalIndexScanOperator extends LogicalOperator {
    /** 索引所依附的基表名。 */
    private final String tableName;
    /** B+ 树索引名称（元数据 IndexMeta.indexName）。 */
    private final String indexName;
    /** 索引列名，等值查找的目标列。 */
    private final String columnName;
    /** 等值查找的常量，已转换为引擎内部 {@link Value} 表示。 */
    private final Value lookupValue;
    /** 数据库管理器，构造时校验表与索引是否存在。 */
    private final DBManager dbManager;

    /**
     * 构造索引扫描逻辑节点。
     *
     * @param tableName   表名
     * @param indexName   索引名
     * @param columnName  索引列名
     * @param lookupValue 等值常量
     * @param dbManager   数据库管理器
     * @throws DBException 表或索引不存在时抛出相应异常
     */
    public LogicalIndexScanOperator(String tableName, String indexName, String columnName,
                                    Value lookupValue, DBManager dbManager) throws DBException {
        super(Collections.emptyList());
        this.tableName = tableName;
        this.indexName = indexName;
        this.columnName = columnName;
        this.lookupValue = lookupValue;
        this.dbManager = dbManager;
        if (!dbManager.isTableExists(tableName)) {
            throw new DBException(ExceptionTypes.TableDoesNotExist(tableName));
        }
        if (dbManager.getIndexManager().getIndex(indexName) == null) {
            throw new DBException(ExceptionTypes.IndexDoesNotExist(indexName));
        }
    }

    /** @return 基表名 */
    public String getTableName() {
        return tableName;
    }

    /** @return 索引名 */
    public String getIndexName() {
        return indexName;
    }

    /** @return 索引列名 */
    public String getColumnName() {
        return columnName;
    }

    /** @return 等值查找常量 */
    public Value getLookupValue() {
        return lookupValue;
    }

    @Override
    public String toString() {
        return "IndexScanOperator(table=" + tableName + ", index=" + indexName
                + ", condition=" + columnName + " = " + lookupValue + ")";
    }
}
