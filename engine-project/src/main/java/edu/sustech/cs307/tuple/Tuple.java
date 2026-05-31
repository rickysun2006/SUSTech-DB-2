package edu.sustech.cs307.tuple;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.meta.TabCol;
import edu.sustech.cs307.value.Value;
import edu.sustech.cs307.value.ValueComparer;
import edu.sustech.cs307.value.ValueType;
import net.sf.jsqlparser.expression.*;
import net.sf.jsqlparser.expression.operators.conditional.AndExpression;
import net.sf.jsqlparser.expression.operators.conditional.OrExpression;
import net.sf.jsqlparser.schema.Column;

/**
 * 元组（Tuple）抽象基类：Volcano 迭代器模型中“一行数据”的统一访问接口。
 * <p>
 * 在查询执行引擎中，每个物理/逻辑算子（SeqScan、Filter、Join、Project 等）
 * 产出的都是 {@code Tuple} 的实例。上层算子通过 {@link #getValue(TabCol)} 按列名取值，
 * 通过 {@link #getTupleSchema()} 获取列模式，而不关心底层是磁盘记录还是内存聚合结果。
 * </p>
 *
 * <h3>实现类层次（答辩要点）</h3>
 * <ul>
 *   <li>{@link TableTuple} — 磁盘记录的列解码（offset/len → Value）</li>
 *   <li>{@link JoinTuple} — 两路 JOIN 结果的列合并</li>
 *   <li>{@link ProjectTuple} — 投影后的列子集</li>
 *   <li>{@link AggregateTuple} — 聚合函数结果行</li>
 *   <li>{@link CorrelatedTuple} — 相关子查询的外层+内层行合并</li>
 *   <li>{@link TempTuple} — 临时值列表（无列名，仅用于 INSERT 等）</li>
 * </ul>
 *
 * <h3>表达式求值（本类 vs ExpressionEvaluator）</h3>
 * <p>
 * 本类提供轻量级的 {@link #eval_expr(Expression)} 和 {@link #evaluateExpression(Expression)}，
 * 支持 AND/OR/比较运算/常量/列引用等基础表达式。
 * 完整的 WHERE 求值（含 NOT、IN、EXISTS 子查询）由
 * {@link edu.sustech.cs307.optimizer.ExpressionEvaluator} 负责：
 * </p>
 * <ul>
 *   <li><b>IN</b>：解析左表达式得 Value，收集右表达式候选集（常量列表或子查询结果），
 *       逐一比较；支持 {@code NOT IN}。</li>
 *   <li><b>EXISTS</b>：对内层子查询执行扫描，用 {@link CorrelatedTuple} 绑定外层行，
 *       若存在满足 WHERE 的内层行则返回 true。</li>
 * </ul>
 * <p>
 * {@code FilterOperator} 在 Task 2 中调用 {@code ExpressionEvaluator.evaluate(tuple, whereExpr, dbManager)}
 * 对每行进行过滤，是本类 {@code eval_expr} 的完整替代。
 * </p>
 *
 * @see edu.sustech.cs307.optimizer.ExpressionEvaluator 完整表达式求值器（IN/EXISTS/NOT）
 */
public abstract class Tuple {
    /**
     * 按 (表名, 列名) 从本元组中读取一个列值。
     * 若该列不属于本元组，子类应返回 null（由上层 JoinTuple/CorrelatedTuple 转发）。
     */
    public abstract Value getValue(TabCol tabCol) throws DBException;

    /** 返回本元组的列模式（Schema）。 */
    public abstract TabCol[] getTupleSchema();

    /** 按 Schema 顺序返回所有列值的数组。 */
    public abstract Value[] getValues() throws DBException;

    /**
     * 对给定 WHERE 表达式求布尔值（简化版，不含 IN/EXISTS）。
     * 生产路径请使用 {@link edu.sustech.cs307.optimizer.ExpressionEvaluator}。
     *
     * @param expr JSQLParser 解析后的表达式 AST 节点
     * @return 表达式在当前元组上下文下的真值
     */
    public boolean eval_expr(Expression expr) throws DBException {
        return evaluateCondition(this, expr);
    }

    /**
     * 递归求值条件表达式：支持 AND、OR、二元比较、括号。
     * 采用短路求值：AND 左假则不求右，OR 左真则不求右。
     */
    private boolean evaluateCondition(Tuple tuple, Expression whereExpr) {
        if (whereExpr instanceof AndExpression andExpr) {
            return evaluateCondition(tuple, andExpr.getLeftExpression())
                    && evaluateCondition(tuple, andExpr.getRightExpression());
        } else if (whereExpr instanceof OrExpression orExpr) {
            return evaluateCondition(tuple, orExpr.getLeftExpression())
                    || evaluateCondition(tuple, orExpr.getRightExpression());
        } else if (whereExpr instanceof BinaryExpression binaryExpression) {
            return evaluateBinaryExpression(tuple, binaryExpression);
        } else if (whereExpr instanceof Parenthesis parenthesed) {
            return evaluateCondition(tuple, parenthesed.getExpression());
        } else if (whereExpr instanceof net.sf.jsqlparser.expression.operators.relational.ParenthesedExpressionList parenthesedList) {
            if (!parenthesedList.isEmpty()) {
                return evaluateCondition(tuple, (Expression) parenthesedList.get(0));
            }
            return true;
        } else {
            return true;
        }
    }

    /**
     * 求值二元比较表达式（=, &gt;, &lt;, &gt;=, &lt;=, !=, &lt;&gt;）。
     * <p>
     * 左/右操作数可以是列引用（从当前元组取值）或常量（StringValue/LongValue/DoubleValue）。
     * 比较通过 {@link ValueComparer#compare} 完成，遵循 SQL 三值逻辑中 NULL 的处理规则
     * （任一侧为 null 则返回 false）。
     * </p>
     */
    private boolean evaluateBinaryExpression(Tuple tuple, BinaryExpression binaryExpr) {
        Expression leftExpr = binaryExpr.getLeftExpression();
        Expression rightExpr = binaryExpr.getRightExpression();
        String operator = binaryExpr.getStringExpression();
        Value leftValue = null;
        Value rightValue = null;

        try {
            if (leftExpr instanceof Column leftColumn) {
                String table_name = leftColumn.getTableName();
                // TableTuple 无 SQL 别名信息，用物理表名覆盖
                if (tuple instanceof TableTuple) {
                    TableTuple tableTuple = (TableTuple) tuple;
                    table_name = tableTuple.getTableName();
                }
                leftValue = tuple.getValue(new TabCol(table_name, leftColumn.getColumnName()));
                if (leftValue.type == ValueType.CHAR) {
                    leftValue = new Value(leftValue.toString());
                }
            } else {
                leftValue = getConstantValue(leftExpr);
            }

            if (rightExpr instanceof Column rightColumn) {
                String table_name = rightColumn.getTableName();
                if (tuple instanceof TableTuple) {
                    TableTuple tableTuple = (TableTuple) tuple;
                    table_name = tableTuple.getTableName();
                }
                rightValue = tuple.getValue(new TabCol(table_name, rightColumn.getColumnName()));
            } else {
                rightValue = getConstantValue(rightExpr);
            }

            if (leftValue == null || rightValue == null)
                return false;

            int comparisonResult = ValueComparer.compare(leftValue, rightValue);
            if (operator.equals("=")) {
                return comparisonResult == 0;
            } else if (operator.equals(">")) {
                return comparisonResult > 0;
            } else if (operator.equals("<")) {
                return comparisonResult < 0;
            } else if (operator.equals(">=")) {
                return comparisonResult >= 0;
            } else if (operator.equals("<=")) {
                return comparisonResult <= 0;
            } else if (operator.equals("!=") || operator.equals("<>")) {
                return comparisonResult != 0;
            }

        } catch (DBException e) {
            e.printStackTrace();
        }
        return false;
    }

    /**
     * 将 JSQLParser 字面量节点转换为 {@link Value}。
     * 支持字符串、整数、浮点数三种常量类型。
     */
    private Value getConstantValue(Expression expr) {
        if (expr instanceof StringValue) {
            return new Value(((StringValue) expr).getValue(), ValueType.CHAR);
        } else if (expr instanceof DoubleValue) {
            return new Value(((DoubleValue) expr).getValue(), ValueType.FLOAT);
        } else if (expr instanceof LongValue) {
            return new Value(((LongValue) expr).getValue(), ValueType.INTEGER);
        }
        return null;
    }

    /**
     * 将任意表达式（常量或列引用）求值为 {@link Value}，用于 SELECT 列表、UPDATE SET 等场景。
     * 不支持算术运算和函数调用——复杂表达式由 {@code ExpressionEvaluator} 扩展处理。
     *
     * @param expr JSQLParser 表达式节点
     * @return 求值结果
     * @throws DBException 不支持的表达式类型
     */
    public Value evaluateExpression(Expression expr) throws DBException {
        if (expr instanceof StringValue) {
            return new Value(((StringValue) expr).getValue(), ValueType.CHAR);
        } else if (expr instanceof DoubleValue) {
            return new Value(((DoubleValue) expr).getValue(), ValueType.FLOAT);
        } else if (expr instanceof LongValue) {
            return new Value(((LongValue) expr).getValue(), ValueType.INTEGER);
        } else if (expr instanceof Column) {
            Column col = (Column) expr;
            return getValue(new TabCol(col.getTableName(), col.getColumnName()));
        } else {
            throw new DBException(ExceptionTypes.UnsupportedExpression(expr));
        }
    }
}
