package edu.sustech.cs307.optimizer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.logicalOperator.LogicalDeleteOperator;
import edu.sustech.cs307.logicalOperator.LogicalFilterOperator;
import edu.sustech.cs307.logicalOperator.LogicalIndexScanOperator;
import edu.sustech.cs307.logicalOperator.LogicalInsertOperator;
import edu.sustech.cs307.logicalOperator.LogicalJoinOperator;
import edu.sustech.cs307.logicalOperator.LogicalOperator;
import edu.sustech.cs307.logicalOperator.LogicalProjectOperator;
import edu.sustech.cs307.logicalOperator.LogicalSortOperator;
import edu.sustech.cs307.logicalOperator.LogicalTableScanOperator;
import edu.sustech.cs307.logicalOperator.LogicalUpdateOperator;
import edu.sustech.cs307.meta.ColumnMeta;
import edu.sustech.cs307.meta.TableMeta;
import edu.sustech.cs307.physicalOperator.BPlusTreeIndexScanOperator;
import edu.sustech.cs307.physicalOperator.DeleteOperator;
import edu.sustech.cs307.physicalOperator.FilterOperator;
import edu.sustech.cs307.physicalOperator.InsertOperator;
import edu.sustech.cs307.physicalOperator.NestedLoopJoinOperator;
import edu.sustech.cs307.physicalOperator.PhysicalOperator;
import edu.sustech.cs307.physicalOperator.ProjectOperator;
import edu.sustech.cs307.physicalOperator.SeqScanOperator;
import edu.sustech.cs307.physicalOperator.SortOperator;
import edu.sustech.cs307.physicalOperator.UpdateOperator;
import edu.sustech.cs307.system.DBManager;
import edu.sustech.cs307.value.Value;
import edu.sustech.cs307.value.ValueType;
import net.sf.jsqlparser.expression.DoubleValue;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.expression.StringValue;
import net.sf.jsqlparser.expression.operators.relational.ExpressionList;
import net.sf.jsqlparser.expression.operators.relational.ParenthesedExpressionList;
import net.sf.jsqlparser.statement.select.Values;

/**
 * 物理计划器：把逻辑计划树递归翻译成物理执行树（PhysicalOperator）。
 * 
 * 说明：与 LogicalPlanner 的关系
 * LogicalPlanner 回答"扫哪张表、过滤什么"；PhysicalPlanner 回答"用 SeqScan 还是 IndexScan、
 * Join 用 NestedLoop 还是 HashJoin"。本引擎当前映射关系：
 * 
 *   LogicalTableScan → SeqScanOperator
 *   LogicalIndexScan → BPlusTreeIndexScanOperator
 *   LogicalFilter → 先递归子树，再包一层 FilterOperator
 *   LogicalJoin → NestedLoopJoinOperator + 外层 FilterOperator（ON 条件）
 *   LogicalProject → ProjectOperator
 *   LogicalAggregate → AggregateOperator
 *   LogicalSort → SortOperator
 *   LogicalInsert / LogicalUpdate / LogicalDelete → InsertOperator / UpdateOperator / DeleteOperator
 * 
 * 
 * 说明：递归生成模式
 * generateOperator 对当前逻辑节点做 instanceof 分派；有一个输入的算子（Filter/Project/Sort）
 * 先 generateOperator(child) 得到输入物理子树，再包装本层物理算子。
 * 这与 迭代器 模型一致：物理树结构与逻辑树同形，执行时从根算子开始，一层层往下要数据。
 */
public class PhysicalPlanner {

    /**
     * 逻辑树根 → 物理树根。不支持的逻辑节点类型会抛 UnsupportedOperator。
     */
    public static PhysicalOperator generateOperator(DBManager dbManager, LogicalOperator logicalOp) throws DBException {
        if (logicalOp instanceof LogicalTableScanOperator tableScanOperator) {
            return handleTableScan(dbManager, tableScanOperator);
        } else if (logicalOp instanceof LogicalIndexScanOperator indexScanOperator) {
            return handleIndexScan(dbManager, indexScanOperator);
        } else if (logicalOp instanceof LogicalFilterOperator filterOperator) {
            return handleFilter(dbManager, filterOperator);
        } else if (logicalOp instanceof LogicalJoinOperator joinOperator) {
            return handleJoin(dbManager, joinOperator);
        } else if (logicalOp instanceof LogicalProjectOperator projectOperator) {
            return handleProject(dbManager, projectOperator);
        } else if (logicalOp instanceof edu.sustech.cs307.logicalOperator.LogicalAggregateOperator aggOperator) {
            return handleAggregate(dbManager, aggOperator);
        } else if (logicalOp instanceof LogicalSortOperator sortOperator) {
            return handleSort(dbManager, sortOperator);
        } else if (logicalOp instanceof LogicalInsertOperator insertOperator) {
            return handleInsert(dbManager, insertOperator);
        } else if (logicalOp instanceof LogicalUpdateOperator updateOperator) {
            return handleUpdate(dbManager, updateOperator);
        } else if (logicalOp instanceof LogicalDeleteOperator deleteOperator) {
            return handleDelete(dbManager, deleteOperator);
        } else {
            throw new DBException(ExceptionTypes.UnsupportedOperator(logicalOp.getClass().getSimpleName()));
        }
    }

    /** 全表顺序扫描：读 CS307-DB/tablename/data，逐页逐 slot 扫 BitMap */
    private static PhysicalOperator handleTableScan(DBManager dbManager, LogicalTableScanOperator logicalTableScanOp) {
        String tableName = logicalTableScanOp.getTableName();
        return new SeqScanOperator(tableName, dbManager);
    }

    /**
     * B+ 树等值索引扫描：IndexScanOptimizer 优化后的路径。
     * 通过索引找到 RID，再经 RecordManager 取回完整行。
     */
    private static PhysicalOperator handleIndexScan(DBManager dbManager,
                                                    LogicalIndexScanOperator logicalIndexScanOp) {
        return new BPlusTreeIndexScanOperator(
                logicalIndexScanOp.getTableName(),
                logicalIndexScanOp.getIndexName(),
                logicalIndexScanOp.getLookupValue(),
                dbManager);
    }

    /**
     * Filter 物理化：递归生成子算子，再包 FilterOperator。
     * WHERE 谓词在 Next() 中由 ExpressionEvaluator 对 Current() 的 Tuple 求值。
     */
    private static PhysicalOperator handleFilter(DBManager dbManager, LogicalFilterOperator logicalFilterOp)
            throws DBException {
        PhysicalOperator inputOp = generateOperator(dbManager, logicalFilterOp.getChild());
        return new FilterOperator(inputOp, logicalFilterOp.getWhereExpr(), dbManager);
    }

    /**
     * Join 物理化：Nested Loop Join + ON 条件 Filter。
     * 
     * 可以这样说：NLJ 产生候选连接行，Join 的 ON 表达式交给外层 FilterOperator 过滤，
     * 而不是写死在 NLJ 内部——这样 Filter 逻辑复用 ExpressionEvaluator。
     */
    private static PhysicalOperator handleJoin(DBManager dbManager, LogicalJoinOperator logicalJoinOp)
            throws DBException {
        PhysicalOperator leftOp = generateOperator(dbManager, logicalJoinOp.getLeftInput());
        PhysicalOperator rightOp = generateOperator(dbManager, logicalJoinOp.getRightInput());
        PhysicalOperator joinOp = new NestedLoopJoinOperator(leftOp, rightOp, logicalJoinOp.getJoinExprs());

        Collection<Expression> joinFilters = logicalJoinOp.getJoinExprs();
        PhysicalOperator finalOp = new FilterOperator(joinOp, joinFilters, dbManager);

        return finalOp;
    }

    /** Project：递归子树 + 列投影，不改变行数只改变列集 */
    private static PhysicalOperator handleProject(DBManager dbManager, LogicalProjectOperator logicalProjectOp)
            throws DBException {
        PhysicalOperator inputOp = generateOperator(dbManager, logicalProjectOp.getChild());
        return new ProjectOperator(inputOp, logicalProjectOp.getOutputSchema());
    }

    /** Aggregate：物化算子，Begin 阶段通常读完全部输入再分组聚合 */
    private static PhysicalOperator handleAggregate(DBManager dbManager, edu.sustech.cs307.logicalOperator.LogicalAggregateOperator logicalAggOp)
            throws DBException {
        PhysicalOperator inputOp = generateOperator(dbManager, logicalAggOp.getChild());
        return new edu.sustech.cs307.physicalOperator.AggregateOperator(
                inputOp,
                logicalAggOp.getSelectItems(),
                logicalAggOp.getGroupByExprs(),
                logicalAggOp.getOutputSchema());
    }

    /** Sort：Blocking 算子，Begin 时读入全部输入再排序 */
    private static PhysicalOperator handleSort(DBManager dbManager, LogicalSortOperator logicalSortOp)
            throws DBException {
        PhysicalOperator inputOp = generateOperator(dbManager, logicalSortOp.getChild());
        return new SortOperator(inputOp, logicalSortOp.getOrderByElements());
    }

    /**
     * INSERT 物理化：校验列名/类型/数量，把 VALUES 字面量转为 Value 列表，构造 InsertOperator。
     * InsertOperator 在 Begin() 中执行真正的插入与索引维护。
     *
     * @throws DBException 列数不匹配、列名顺序错误、类型不匹配等
     */
    @SuppressWarnings("deprecation") // for ExpressionList<?>::getExpressions
    private static PhysicalOperator handleInsert(DBManager dbManager, LogicalInsertOperator logicalInsertOp)
            throws DBException {
        var tableMeta = dbManager.getMetaManager().getTable(logicalInsertOp.tableName);

        // 解析 INSERT 指定的列名列表；若省略则按表定义顺序使用全部列
        List<String> columns = new ArrayList<>();
        if (logicalInsertOp.columns != null) {
            if (tableMeta.columns.size() != logicalInsertOp.columns.size()) {
                throw new DBException(ExceptionTypes.InsertColumnSizeMismatch());
            }
            for (int i = 0; i < logicalInsertOp.columns.size(); i++) {
                String colName = logicalInsertOp.columns.get(i).getColumnName();
                if (tableMeta.getColumnMeta(colName) == null) {
                    throw new DBException(ExceptionTypes.ColumnDoesNotExist(colName));
                }
                if (!tableMeta.columns_list.get(i).name.equals(colName)) {
                    throw new DBException(ExceptionTypes.InsertColumnNameMismatch());
                }
                columns.add(colName);
            }
        } else {
            for (ColumnMeta columnMeta : tableMeta.columns_list) {
                columns.add(columnMeta.name);
            }
        }

        if (!(logicalInsertOp.values instanceof Values)) {
            throw new DBException(ExceptionTypes.InvalidSQL("INSERT", "Values must be an expression list"));
        }
        ExpressionList<?> valuesList = ((Values) logicalInsertOp.values).getExpressions();
        if (columns.size() != valuesList.size()) {
            // 支持多行 INSERT：VALUES (...), (...), ...
            var element = valuesList.get(0);
            if (element instanceof ParenthesedExpressionList<?> parenthesed) {
                for (Expression expr : valuesList) {
                    if (expr instanceof ParenthesedExpressionList<?> expressionList) {
                        if (expressionList.getExpressions().size() != columns.size()) {
                            throw new DBException(ExceptionTypes.InsertColumnSizeMismatch());
                        }
                    } else {
                        throw new DBException(ExceptionTypes.InsertColumnSizeMismatch());
                    }
                }
            } else {
                throw new DBException(ExceptionTypes.InsertColumnSizeMismatch());
            }
        }

        List<Value> values = new ArrayList<>();
        parseValue(values, valuesList, tableMeta);

        return new InsertOperator(logicalInsertOp.tableName, columns,
                values, dbManager);
    }

    /** 递归解析 VALUES 中的字面量为 Value，并与 ColumnMeta.type 做类型检查 */
    @SuppressWarnings("deprecation")
    private static void parseValue(List<Value> values, ExpressionList<?> valuesList, TableMeta tableMeta)
            throws DBException {
        for (int i = 0; i < valuesList.size(); i++) {
            var expr = valuesList.getExpressions().get(i);
            if (expr instanceof StringValue string_value) {
                if (tableMeta.columns_list.get(i).type != ValueType.CHAR) {
                    throw new DBException(ExceptionTypes.InsertColumnTypeMismatch());
                }
                String value_str = string_value.getValue();
                if (value_str.length() > 64) {
                    value_str = value_str.substring(0, 64);
                }
                values.add(new Value(value_str));
            } else if (expr instanceof DoubleValue float_value) {
                if (tableMeta.columns_list.get(i).type != ValueType.FLOAT) {
                    throw new DBException(ExceptionTypes.InsertColumnTypeMismatch());
                }
                values.add(new Value(float_value.getValue()));
            } else if (expr instanceof LongValue long_value) {
                if (tableMeta.columns_list.get(i).type != ValueType.INTEGER) {
                    throw new DBException(ExceptionTypes.InsertColumnTypeMismatch());
                }
                values.add(new Value(long_value.getValue()));
            } else if (expr instanceof ParenthesedExpressionList<?> expressionList) {
                parseValue(values, expressionList, tableMeta);
            } else {
                throw new DBException(ExceptionTypes.InvalidSQL("INSERT", "Unsupported value type in VALUES clause"));
            }
        }
    }

    /**
     * UPDATE 物理化：子树 SeqScan 全表 + UpdateOperator。
     * 当前实现限制：仅支持单列 SET（columns.size() == 1）。
     */
    private static PhysicalOperator handleUpdate(DBManager dbManager, LogicalUpdateOperator logicalUpdateOp) throws DBException {
        PhysicalOperator scanner = generateOperator(dbManager, logicalUpdateOp.getChild());
        if (logicalUpdateOp.getColumns().size() != 1 ) {
            throw new DBException(ExceptionTypes.InvalidSQL("INSERT", "Unsupported expression list"));
        }
        return new UpdateOperator(scanner, logicalUpdateOp.getTableName(), logicalUpdateOp.getColumns().get(0), logicalUpdateOp.getExpression(), dbManager);
    }

    private static PhysicalOperator handleDelete(DBManager dbManager, LogicalDeleteOperator logicalDeleteOp)
            throws DBException {
        PhysicalOperator scanner = generateOperator(dbManager, logicalDeleteOp.getChild());
        return new DeleteOperator(scanner, logicalDeleteOp.getTableName(), logicalDeleteOp.getWhereExpr(), dbManager);
    }
}
