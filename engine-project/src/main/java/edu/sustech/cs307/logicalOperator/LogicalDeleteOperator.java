package edu.sustech.cs307.logicalOperator;

import net.sf.jsqlparser.expression.Expression;

import java.util.Collections;

/**
 * 逻辑删除算子，表示 SQL DELETE FROM table WHERE ...。
 *
 * 逻辑树形状（与 UPDATE 对称）：
 *
 *   LogicalDeleteOperator  （保存 tableName、whereExpr）
 *     └── LogicalTableScanOperator  （FROM 的那张表）
 *
 * 说明：
 *   不在逻辑层单独建 Filter 节点；WHERE 表达式挂在本节点，由物理 DeleteOperator 在扫表循环里求值。
 *   PhysicalPlanner 将其映射为 DeleteOperator + SeqScanOperator。
 *
 * 对应：LogicalPlanner.handleDelete → PhysicalPlanner.handleDelete
 */
public class LogicalDeleteOperator extends LogicalOperator {
    private final String tableName;
    private final Expression whereExpr;

    public LogicalDeleteOperator(LogicalOperator child, String tableName, Expression whereExpr) {
        super(Collections.singletonList(child));
        this.tableName = tableName;
        this.whereExpr = whereExpr;
    }

    public String getTableName() {
        return tableName;
    }

    public Expression getWhereExpr() {
        return whereExpr;
    }

    @Override
    public String toString() {
        return "DeleteOperator(table=" + tableName + ", where=" + whereExpr + ")\n ├── "
                + childern.get(0);
    }
}
