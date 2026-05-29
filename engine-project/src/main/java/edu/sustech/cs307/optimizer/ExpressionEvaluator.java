package edu.sustech.cs307.optimizer;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.logicalOperator.LogicalTableScanOperator;
import edu.sustech.cs307.meta.TabCol;
import edu.sustech.cs307.system.DBManager;
import edu.sustech.cs307.tuple.CorrelatedTuple;
import edu.sustech.cs307.tuple.TableTuple;
import edu.sustech.cs307.tuple.Tuple;
import edu.sustech.cs307.value.Value;
import edu.sustech.cs307.value.ValueComparer;
import edu.sustech.cs307.value.ValueType;
import net.sf.jsqlparser.expression.DoubleValue;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.expression.NotExpression;
import net.sf.jsqlparser.expression.Parenthesis;
import net.sf.jsqlparser.expression.StringValue;
import net.sf.jsqlparser.expression.operators.conditional.AndExpression;
import net.sf.jsqlparser.expression.operators.conditional.OrExpression;
import net.sf.jsqlparser.expression.operators.relational.ExistsExpression;
import net.sf.jsqlparser.expression.operators.relational.ExpressionList;
import net.sf.jsqlparser.expression.operators.relational.InExpression;
import net.sf.jsqlparser.expression.operators.relational.ParenthesedExpressionList;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.statement.select.ParenthesedSelect;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;
import net.sf.jsqlparser.statement.select.SelectItem;

import java.util.ArrayList;
import java.util.List;

public final class ExpressionEvaluator {

    private ExpressionEvaluator() {
    }

    public static boolean evaluate(Tuple tuple, Expression expression, DBManager dbManager) throws DBException {
        if (expression == null) {
            return true;
        }
        Expression expr = unwrapParenthesis(expression);
        if (expr instanceof NotExpression notExpr) {
            return !evaluate(tuple, notExpr.getExpression(), dbManager);
        }
        if (expr instanceof AndExpression andExpr) {
            return evaluate(tuple, andExpr.getLeftExpression(), dbManager)
                    && evaluate(tuple, andExpr.getRightExpression(), dbManager);
        }
        if (expr instanceof OrExpression orExpr) {
            return evaluate(tuple, orExpr.getLeftExpression(), dbManager)
                    || evaluate(tuple, orExpr.getRightExpression(), dbManager);
        }
        if (expr instanceof InExpression inExpr) {
            return evaluateIn(tuple, inExpr, dbManager);
        }
        if (expr instanceof ExistsExpression existsExpr) {
            return evaluateExists(tuple, existsExpr, dbManager);
        }
        if (expr instanceof net.sf.jsqlparser.expression.BinaryExpression binaryExpression) {
            return evaluateBinaryExpression(tuple, binaryExpression);
        }
        throw new DBException(ExceptionTypes.UnsupportedExpression(expression));
    }

    private static boolean evaluateIn(Tuple tuple, InExpression inExpr, DBManager dbManager) throws DBException {
        Value leftValue = resolveExpressionValue(tuple, inExpr.getLeftExpression());
        if (leftValue == null) {
            return inExpr.isNot();
        }
        if (leftValue.type == ValueType.CHAR) {
            leftValue = new Value(leftValue.toString());
        }

        List<Value> candidates = collectInCandidates(tuple, inExpr.getRightExpression(), dbManager);
        boolean matched = false;
        for (Value candidate : candidates) {
            if (candidate != null && ValueComparer.compare(leftValue, candidate) == 0) {
                matched = true;
                break;
            }
        }
        return inExpr.isNot() ? !matched : matched;
    }

    private static List<Value> collectInCandidates(Tuple tuple, Expression rightExpression, DBManager dbManager)
            throws DBException {
        if (rightExpression instanceof ParenthesedExpressionList<?> expressionList) {
            List<Value> values = new ArrayList<>();
            for (Object item : expressionList) {
                if (item instanceof Expression expression) {
                    values.add(resolveExpressionValue(tuple, expression));
                }
            }
            return values;
        }
        if (rightExpression instanceof ExpressionList<?> expressionList) {
            List<Value> values = new ArrayList<>();
            for (Expression expression : expressionList) {
                values.add(resolveExpressionValue(tuple, expression));
            }
            return values;
        }
        if (rightExpression instanceof ParenthesedSelect parenthesedSelect) {
            return executeSubqueryValues(parenthesedSelect.getSelect(), dbManager, tuple);
        }
        throw new DBException(ExceptionTypes.UnsupportedExpression(rightExpression));
    }

    private static boolean evaluateExists(Tuple outerTuple, ExistsExpression existsExpr, DBManager dbManager)
            throws DBException {
        if (!(existsExpr.getRightExpression() instanceof ParenthesedSelect parenthesedSelect)) {
            throw new DBException(ExceptionTypes.UnsupportedExpression(existsExpr.getRightExpression()));
        }
        boolean found = executeExists(parenthesedSelect.getSelect(), dbManager, outerTuple);
        return existsExpr.isNot() ? !found : found;
    }

    private static boolean executeExists(Select select, DBManager dbManager, Tuple outerTuple) throws DBException {
        PlainSelect plainSelect = select.getPlainSelect();
        if (plainSelect.getFromItem() == null) {
            throw new DBException(ExceptionTypes.UnsupportedCommand(select.toString()));
        }

        var physicalOperator = PhysicalPlanner.generateOperator(
                dbManager,
                new LogicalTableScanOperator(plainSelect.getFromItem().toString(), dbManager));
        physicalOperator.Begin();
        try {
            while (physicalOperator.hasNext()) {
                physicalOperator.Next();
                Tuple innerTuple = physicalOperator.Current();
                if (innerTuple == null) {
                    continue;
                }
                Tuple evalTuple = outerTuple == null ? innerTuple : new CorrelatedTuple(outerTuple, innerTuple);
                if (plainSelect.getWhere() == null
                        || evaluate(evalTuple, plainSelect.getWhere(), dbManager)) {
                    return true;
                }
            }
            return false;
        } finally {
            physicalOperator.Close();
        }
    }

    private static List<Value> executeSubqueryValues(Select select, DBManager dbManager, Tuple outerTuple)
            throws DBException {
        PlainSelect plainSelect = select.getPlainSelect();
        if (plainSelect.getFromItem() == null) {
            throw new DBException(ExceptionTypes.UnsupportedCommand(select.toString()));
        }

        var physicalOperator = PhysicalPlanner.generateOperator(
                dbManager,
                new LogicalTableScanOperator(plainSelect.getFromItem().toString(), dbManager));
        List<Value> values = new ArrayList<>();
        physicalOperator.Begin();
        try {
            while (physicalOperator.hasNext()) {
                physicalOperator.Next();
                Tuple innerTuple = physicalOperator.Current();
                if (innerTuple == null) {
                    continue;
                }
                Tuple evalTuple = outerTuple == null ? innerTuple : new CorrelatedTuple(outerTuple, innerTuple);
                if (plainSelect.getWhere() != null
                        && !evaluate(evalTuple, plainSelect.getWhere(), dbManager)) {
                    continue;
                }
                values.add(extractSubqueryValue(evalTuple, plainSelect));
            }
            return values;
        } finally {
            physicalOperator.Close();
        }
    }

    private static Value extractSubqueryValue(Tuple tuple, PlainSelect plainSelect) throws DBException {
        if (plainSelect.getSelectItems().isEmpty()) {
            throw new DBException(ExceptionTypes.UnsupportedCommand("Empty subquery select list"));
        }
        SelectItem<?> item = plainSelect.getSelectItems().get(0);
        return resolveExpressionValue(tuple, item.getExpression());
    }

    private static boolean evaluateBinaryExpression(Tuple tuple, net.sf.jsqlparser.expression.BinaryExpression binaryExpr)
            throws DBException {
        Value leftValue = resolveExpressionValue(tuple, binaryExpr.getLeftExpression());
        Value rightValue = resolveExpressionValue(tuple, binaryExpr.getRightExpression());
        if (leftValue == null || rightValue == null) {
            return false;
        }
        if (leftValue.type == ValueType.CHAR) {
            leftValue = new Value(leftValue.toString());
        }

        int comparisonResult = ValueComparer.compare(leftValue, rightValue);
        String operator = binaryExpr.getStringExpression();
        return switch (operator) {
            case "=" -> comparisonResult == 0;
            case ">" -> comparisonResult > 0;
            case "<" -> comparisonResult < 0;
            case ">=" -> comparisonResult >= 0;
            case "<=" -> comparisonResult <= 0;
            case "!=", "<>" -> comparisonResult != 0;
            default -> false;
        };
    }

    private static Value resolveExpressionValue(Tuple tuple, Expression expression) throws DBException {
        if (expression instanceof Column column) {
            String tableName = column.getTableName();
            if (tableName == null && tuple instanceof TableTuple tableTuple) {
                tableName = tableTuple.getTableName();
            }
            return tuple.getValue(new TabCol(tableName, column.getColumnName()));
        }
        if (expression instanceof LongValue || expression instanceof DoubleValue || expression instanceof StringValue) {
            return toConstantValue(expression);
        }
        return null;
    }

    private static Value toConstantValue(Expression expression) {
        if (expression instanceof StringValue stringValue) {
            return new Value(stringValue.getValue(), ValueType.CHAR);
        }
        if (expression instanceof DoubleValue doubleValue) {
            return new Value(doubleValue.getValue(), ValueType.FLOAT);
        }
        if (expression instanceof LongValue longValue) {
            return new Value(longValue.getValue(), ValueType.INTEGER);
        }
        return null;
    }

    private static Expression unwrapParenthesis(Expression expression) {
        Expression current = expression;
        while (current instanceof Parenthesis parenthesis) {
            current = parenthesis.getExpression();
        }
        return current;
    }
}
