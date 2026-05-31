package edu.sustech.cs307.logicalOperator;

import net.sf.jsqlparser.expression.Function;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.statement.select.AllColumns;
import net.sf.jsqlparser.statement.select.SelectItem;

import java.util.ArrayList;
import java.util.List;

/**
 * 逻辑计划格式化工具，将 LogicalOperator 树转换为 EXPLAIN 命令的可读文本行。
 * 
 * 由 ExplainExecutor 调用：
 * 先 LogicalPlanner.handleSelect 生成逻辑计划，再 #formatPlan 输出。
 * 
 * <h3>EXPLAIN 输出格式说明（答辩重点）</h3>
 * 
 * 1. 遍历顺序：根 → 叶（自上而下）
 * 与物理执行的自底向上相反：第一行是计划根（通常 Sort / Project / Aggregate），
 * 最后一行是数据源（TableScan 或 IndexScan）。便于阅读 SQL 执行顺序。
 * 
 * 2. 每行一个算子，单行字符串
 * 格式为 算子类名(关键参数=...)，例如：
 * 
 * SortOperator(orderBy=[...])
 * ProjectOperator(selectItems=[id, name])
 * LogicalFilterOperator(condition = id = 1)
 * TableScanOperator(table = student)
 * 
 * 
 * 3. 算子名称与参数约定
 * 
 *   ProjectOperator(selectItems=[...]) — SELECT 列；* 表示全列；
 *       限定列写 table.col；聚合写 COUNT(*) 等形式。
 *   AggregateOperator(selectItems=[...], groupBy=[...]) — 含 GROUP BY 时替代 Project。
 *   SortOperator(orderBy=[...]) — ORDER BY 列及 ASC/DESC。
 *   LogicalFilterOperator(condition = ...) — WHERE 谓词的 JSQLParser 字符串。
 *   LogicalJoinOperator(condition=[...]) — JOIN ON 条件。
 *   TableScanOperator(table = 表名) — 全表扫描。
 *   UpdateOperator(table=...) / InsertOperator(table=...) — DML 计划。
 * 
 * 注意：EXPLAIN 输出使用简化的类名前缀（如 ProjectOperator 而非 LogicalProjectOperator），
 * 与 toString() 树形缩进输出不同；PlanPrinter 专门用于扁平 EXPLAIN 列表。
 * 
 * 4. 未出现在 EXPLAIN 中的节点
 * LogicalIndexScanOperator 若被优化替换 Filter+Scan，collectLines 当前未单独递归
 * IndexScan（无子节点且未在分支中列出），可能显示为类简单名；Filter 被优化掉后也不会出现。
 * 
 * 5. 输出渠道
 * ExplainExecutor 将每行通过 Logger.info 打印到控制台/日志，非结果集返回。
 * * 相关：ExplainExecutor（* @see edu.sustech.cs307.optimizer.LogicalPlanner#handleSelect）
 */
public final class PlanPrinter {

    private PlanPrinter() {
    }

    /**
     * 将逻辑计划根节点格式化为多行字符串列表（根在前，叶在后）。
     *
     * @param root SELECT 逻辑计划根 LogicalOperator
     * @return EXPLAIN 各行文本，每元素对应一个算子
     */
    public static List<String> formatPlan(LogicalOperator root) {
        List<String> lines = new ArrayList<>();
        collectLines(root, lines);
        return lines;
    }

    /**
     * 深度优先遍历：先输出当前节点，再递归子节点（根到叶顺序）。
     * Join 先左子树后右子树；有一个输入的算子递归唯一 child。
     */
    private static void collectLines(LogicalOperator op, List<String> lines) {
        lines.add(formatOperator(op));
        if (op instanceof LogicalProjectOperator projectOp) {
            collectLines(projectOp.getChild(), lines);
        } else if (op instanceof LogicalSortOperator sortOp) {
            collectLines(sortOp.getChild(), lines);
        } else if (op instanceof LogicalAggregateOperator aggOp) {
            collectLines(aggOp.getChild(), lines);
        } else if (op instanceof LogicalFilterOperator filterOp) {
            collectLines(filterOp.getChild(), lines);
        } else if (op instanceof LogicalJoinOperator joinOp) {
            collectLines(joinOp.getLeftInput(), lines);
            collectLines(joinOp.getRightInput(), lines);
        } else if (op instanceof LogicalUpdateOperator updateOp) {
            if (!updateOp.getChildren().isEmpty()) {
                collectLines(updateOp.getChildren().get(0), lines);
            }
        }
        // LogicalTableScanOperator 与 LogicalInsertOperator 无子节点，不再递归
    }

    /**
     * 将单个逻辑算子格式化为 EXPLAIN 单行文本。
     * 参数部分尽量可读（SELECT 列用 #formatSelectItems 美化）。
     */
    private static String formatOperator(LogicalOperator op) {
        if (op instanceof LogicalProjectOperator projectOp) {
            return "ProjectOperator(selectItems=" + formatSelectItems(projectOp.getSelectItems()) + ")";
        }
        if (op instanceof LogicalAggregateOperator aggOp) {
            return "AggregateOperator(selectItems=" + formatSelectItems(aggOp.getSelectItems())
                    + ", groupBy=" + aggOp.getGroupByExprs() + ")";
        }
        if (op instanceof LogicalSortOperator sortOp) {
            return "SortOperator(orderBy=" + sortOp.getOrderByElements() + ")";
        }
        if (op instanceof LogicalFilterOperator filterOp) {
            return "LogicalFilterOperator(condition = " + filterOp.getWhereExpr() + ")";
        }
        if (op instanceof LogicalTableScanOperator scanOp) {
            return "TableScanOperator(table = " + scanOp.getTableName() + ")";
        }
        if (op instanceof LogicalJoinOperator joinOp) {
            return "LogicalJoinOperator(condition=" + joinOp.getJoinExprs() + ")";
        }
        if (op instanceof LogicalUpdateOperator updateOp) {
            return "UpdateOperator(table=" + updateOp.getTableName() + ")";
        }
        if (op instanceof LogicalInsertOperator insertOp) {
            return "InsertOperator(table=" + insertOp.tableName + ")";
        }
        return op.getClass().getSimpleName();
    }

    /**
     * 将 SELECT 列表格式化为 [col1, table.col2, COUNT(*), ...] 形式，便于 EXPLAIN 阅读。
     */
    private static String formatSelectItems(List<SelectItem<?>> selectItems) {
        List<String> parts = new ArrayList<>();
        for (SelectItem<?> item : selectItems) {
            if (item.getExpression() instanceof AllColumns) {
                parts.add("*");
            } else if (item.getExpression() instanceof Column column) {
                String table = column.getTable() != null ? column.getTable().getName() : null;
                if (table != null) {
                    parts.add(table + "." + column.getColumnName());
                } else {
                    parts.add(column.getColumnName());
                }
            } else if (item.getExpression() instanceof Function function) {
                String params = function.isAllColumns() ? "*" : function.getParameters().toString();
                parts.add(function.getName() + "(" + params + ")");
            } else {
                parts.add(item.getExpression().toString());
            }
        }
        return "[" + String.join(", ", parts) + "]";
    }
}
