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

/**
 * 表达式求值器：对单行 {@link Tuple} 上的 SQL 谓词/表达式做布尔或值计算。
 * <p>
 * 【答辩核心 — 谁调用本类】
 * 主要在 {@link edu.sustech.cs307.physicalOperator.FilterOperator} 的 Next() 循环中调用：
 * 每从子算子拉取一行，用 {@code evaluate(tuple, whereExpr, dbManager)} 判断是否保留。
 * Join 的 ON 条件同样经 FilterOperator 间接调用本类。
 * <p>
 * 【答辩核心 — 支持的表达式类型】
 * <ul>
 *   <li>逻辑：NOT / AND / OR</li>
 *   <li>比较：= &gt; &lt; &gt;= &lt;= !=（BinaryExpression）</li>
 *   <li>IN：字面量列表或子查询</li>
 *   <li>EXISTS：相关子查询，用 {@link CorrelatedTuple} 合并外层行与内层行</li>
 * </ul>
 * <p>
 * 【答辩核心 — 列值如何取出】
 * {@link #resolveExpressionValue}：Column → {@code tuple.getValue(new TabCol(表, 列))}；
 * 字面量 → {@link Value}。TableTuple 内部按 ColumnMeta 的 offset/len 从 Record 字节解码。
 */
public final class ExpressionEvaluator {

    private ExpressionEvaluator() {
    }

    /**
     * 对给定 Tuple 求值布尔表达式。
     *
     * @param tuple      当前行（可能是 JoinTuple、CorrelatedTuple 等）
     * @param expression JSQLParser 解析出的 WHERE/ON 表达式
     * @return true 表示条件满足，Filter 应保留该行
     */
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

    /**
     * IN 表达式：左值与右端候选集合逐一比较。
     * 右端可以是 (v1,v2,...)、子查询 SELECT ...；支持 NOT IN。
     */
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

    /** 收集 IN 右端的全部候选 Value（字面量列表或子查询结果） */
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

    /**
     * EXISTS 子查询：对内层表 Scan，每行与外层合并为 CorrelatedTuple 再求 WHERE。
     * 找到任意一行满足即 EXISTS 为真。
     */
    private static boolean evaluateExists(Tuple outerTuple, ExistsExpression existsExpr, DBManager dbManager)
            throws DBException {
        if (!(existsExpr.getRightExpression() instanceof ParenthesedSelect parenthesedSelect)) {
            throw new DBException(ExceptionTypes.UnsupportedExpression(existsExpr.getRightExpression()));
        }
        boolean found = executeExists(parenthesedSelect.getSelect(), dbManager, outerTuple);
        return existsExpr.isNot() ? !found : found;
    }

    /**
     * 执行 EXISTS 内层子查询的 Volcano 迭代。
     * 注意：子查询此处简化为 TableScan + WHERE，未走完整 LogicalPlanner.handleSelect。
     */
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
                // 相关子查询：外层列 + 内层列 合并查找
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

    /** IN 右侧为子查询时：执行子查询并收集第一列的值列表 */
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

    /** 子查询 SELECT 列表的第一列表达式值 */
    private static Value extractSubqueryValue(Tuple tuple, PlainSelect plainSelect) throws DBException {
        if (plainSelect.getSelectItems().isEmpty()) {
            throw new DBException(ExceptionTypes.UnsupportedCommand("Empty subquery select list"));
        }
        SelectItem<?> item = plainSelect.getSelectItems().get(0);
        return resolveExpressionValue(tuple, item.getExpression());
    }

    /**
     * 二元比较表达式：先解析左右为 Value，再用 ValueComparer 比较。
     * CHAR 类型会先 trim 再比（与 ValueComparer 一致）。
     */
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

    /**
     * 把表达式解析为 Value：列引用走 Tuple；字面量走 toConstantValue。
     * 单表 Scan 时 Column 可能无表前缀，此时用 TableTuple 的表名补全。
     */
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
