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

/**
 * 索引扫描优化器（Task 3）：在<b>逻辑计划层</b>做规则优化。
 * <p>
 * 【答辩核心 — 优化发生在哪一层】
 * 本类在 LogicalPlanner 构建完 Filter 之后调用，仍产出 LogicalOperator，
 * 只是把 {@code Filter → TableScan} 替换为 {@code LogicalIndexScanOperator}。
 * PhysicalPlanner 随后把 IndexScan 映射为 {@code BPlusTreeIndexScanOperator}。
 * <p>
 * 【答辩核心 — 当前支持的优化模式】
 * 仅当 WHERE 是（或可剥括号后变成）<b>单列等值条件</b> {@code col = 常量}，
 * 且该列在表上存在 B+ 树索引时，才做替换。
 * 范围查询、复合条件、无索引列仍走 SeqScan + Filter。
 * <p>
 * 【答辩可对比 — 优化前后逻辑树】
 * <pre>
 * 优化前: Filter(WHERE) → TableScan(t)
 * 优化后: LogicalIndexScanOperator(t, index, col, value)   // Filter 被"吸收"进 IndexScan
 * </pre>
 */
public final class IndexScanOptimizer {

    private IndexScanOptimizer() {
    }

    /**
     * 尝试把 Filter+TableScan 替换为 IndexScan。
     *
     * @param root      当前逻辑子树根（通常是 Filter 或更上层节点）
     * @param dbManager 用于查表元数据与索引 Catalog
     * @return 优化后的逻辑树；若不满足条件则原样返回 root
     */
    public static LogicalOperator tryOptimizeFilterScan(LogicalOperator root, DBManager dbManager) throws DBException {
        // 模式匹配：根必须是 Filter，且子节点必须是单表 TableScan
        if (!(root instanceof LogicalFilterOperator filterOp)) {
            return root;
        }
        if (!(filterOp.getChild() instanceof LogicalTableScanOperator scanOp)) {
            return root;
        }

        // 从 WHERE 解析 col = const
        EqualityMatch match = parseEquality(filterOp.getWhereExpr(), scanOp.getTableName());
        if (match == null) {
            return root;
        }

        // 在表元数据中查找该列是否有索引
        String indexName = findIndexForColumn(dbManager, scanOp.getTableName(), match.columnName);
        if (indexName == null) {
            return root;
        }

        // 替换：不再保留 Filter 节点，查找键已编码进 IndexScan
        return new LogicalIndexScanOperator(
                scanOp.getTableName(),
                indexName,
                match.columnName,
                match.lookupValue,
                dbManager);
    }

    /** 遍历表的 IndexMeta，找 columnName 对应的索引名（忽略大小写） */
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

    /**
     * 解析 {@code col = 常量} 形式的等值谓词。
     * 支持 {@code col = 5} 与 {@code 5 = col} 两种写法；常量仅支持整型/浮点/字符串。
     */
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
        // 若 SQL 写了表前缀，必须与当前 Scan 的表名一致
        if (column.getTable() != null
                && column.getTable().getName() != null
                && !column.getTable().getName().equalsIgnoreCase(tableName)) {
            return null;
        }
        return new EqualityMatch(column.getColumnName(), lookupValue);
    }

    /** 剥掉外层括号，便于识别 EqualsTo */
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

    /** 把 JSQLParser 字面量转为引擎内部 Value（CHAR 截断至 64 字节） */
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

    /** 等值匹配结果：列名 + 查找常量 */
    private record EqualityMatch(String columnName, Value lookupValue) {
    }
}
