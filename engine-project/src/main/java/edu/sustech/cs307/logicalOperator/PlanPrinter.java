package edu.sustech.cs307.logicalOperator;

import net.sf.jsqlparser.expression.Function;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.statement.select.AllColumns;
import net.sf.jsqlparser.statement.select.SelectItem;

import java.util.ArrayList;
import java.util.List;

/**
 * Formats logical query plans for EXPLAIN output (root-to-leaf, one operator per line).
 */
public final class PlanPrinter {

    private PlanPrinter() {
    }

    public static List<String> formatPlan(LogicalOperator root) {
        List<String> lines = new ArrayList<>();
        collectLines(root, lines);
        return lines;
    }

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
        // LogicalTableScanOperator and LogicalInsertOperator have no children to recurse
    }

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
