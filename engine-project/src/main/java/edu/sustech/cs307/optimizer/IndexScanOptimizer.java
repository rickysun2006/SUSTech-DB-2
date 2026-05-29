package edu.sustech.cs307.optimizer;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.logicalOperator.LogicalFilterOperator;
import edu.sustech.cs307.logicalOperator.LogicalIndexScanOperator;
import edu.sustech.cs307.logicalOperator.LogicalOperator;
import edu.sustech.cs307.logicalOperator.LogicalTableScanOperator;
import edu.sustech.cs307.meta.IndexMeta;
import edu.sustech.cs307.meta.TableMeta;
import edu.sustech.cs307.system.DBManager;
import edu.sustech.cs307.value.Value;
import edu.sustech.cs307.value.ValueType;
import net.sf.jsqlparser.expression.DoubleValue;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.expression.Parenthesis;
import net.sf.jsqlparser.expression.StringValue;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.schema.Column;

public final class IndexScanOptimizer {

    private IndexScanOptimizer() {
    }

    public static LogicalOperator tryOptimizeFilterScan(LogicalOperator root, DBManager dbManager) throws DBException {
        if (!(root instanceof LogicalFilterOperator filterOp)) {
            return root;
        }
        if (!(filterOp.getChild() instanceof LogicalTableScanOperator scanOp)) {
            return root;
        }

        EqualityMatch match = parseEquality(filterOp.getWhereExpr(), scanOp.getTableName());
        if (match == null) {
            return root;
        }

        String indexName = findIndexForColumn(dbManager, scanOp.getTableName(), match.columnName);
        if (indexName == null) {
            return root;
        }

        return new LogicalIndexScanOperator(
                scanOp.getTableName(),
                indexName,
                match.columnName,
                match.lookupValue,
                dbManager);
    }

    private static String findIndexForColumn(DBManager dbManager, String tableName, String columnName)
            throws DBException {
        TableMeta table = dbManager.getMetaManager().getTable(tableName);
        for (IndexMeta indexMeta : table.getIndexes().values()) {
            if (indexMeta.columnName.equalsIgnoreCase(columnName)) {
                return indexMeta.indexName;
            }
        }
        return null;
    }

    private static EqualityMatch parseEquality(Expression expression, String tableName) {
        Expression expr = unwrapParenthesis(expression);
        if (!(expr instanceof EqualsTo equalsTo)) {
            return null;
        }

        Column column;
        Value lookupValue;
        if (equalsTo.getLeftExpression() instanceof Column leftColumn
                && isConstantExpression(equalsTo.getRightExpression())) {
            column = leftColumn;
            lookupValue = toConstantValue(equalsTo.getRightExpression());
        } else if (equalsTo.getRightExpression() instanceof Column rightColumn
                && isConstantExpression(equalsTo.getLeftExpression())) {
            column = rightColumn;
            lookupValue = toConstantValue(equalsTo.getLeftExpression());
        } else {
            return null;
        }

        if (lookupValue == null) {
            return null;
        }
        if (column.getTable() != null
                && column.getTable().getName() != null
                && !column.getTable().getName().equalsIgnoreCase(tableName)) {
            return null;
        }
        return new EqualityMatch(column.getColumnName(), lookupValue);
    }

    private static Expression unwrapParenthesis(Expression expression) {
        Expression current = expression;
        while (current instanceof Parenthesis parenthesis) {
            current = parenthesis.getExpression();
        }
        return current;
    }

    private static boolean isConstantExpression(Expression expression) {
        return expression instanceof LongValue
                || expression instanceof DoubleValue
                || expression instanceof StringValue;
    }

    private static Value toConstantValue(Expression expression) {
        if (expression instanceof LongValue longValue) {
            return new Value(longValue.getValue(), ValueType.INTEGER);
        }
        if (expression instanceof DoubleValue doubleValue) {
            return new Value(doubleValue.getValue(), ValueType.FLOAT);
        }
        if (expression instanceof StringValue stringValue) {
            String value = stringValue.getValue();
            if (value.length() > 64) {
                value = value.substring(0, 64);
            }
            return new Value(value, ValueType.CHAR);
        }
        return null;
    }

    private record EqualityMatch(String columnName, Value lookupValue) {
    }
}
