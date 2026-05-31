package edu.sustech.cs307.logicalOperator;

import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.operators.relational.ExpressionList;
import net.sf.jsqlparser.schema.Column;

import java.util.Collections;

/**
 * 逻辑插入算子，表示 SQL INSERT INTO ... VALUES ... 的数据修改操作。
 * 
 * 逻辑计划节点含义：向表 tableName 插入一行或多行数据；
 * columns 指定目标列（可为 null，表示按表定义顺序填全部列），
 * values 为 VALUES 子句的 JSQLParser 表达式（单行或多行括号列表）。
 * 
 * 在 LogicalPlanner 树中的位置：
 * LogicalPlanner.handleInsert 对 INSERT 语句直接返回本算子作为整棵逻辑计划的根，
 * 无子节点（叶节点且同时为根）。不经过 Join/Filter/Project 等查询算子。
 * resolveAndPlan 将返回的 LogicalInsertOperator 交给
 * PhysicalPlanner.generateOperator 执行。
 * 
 * 与 PhysicalPlanner 的对应：
 * PhysicalPlanner#handleInsert 负责：
 * 
 *   校验列名、列数、类型与表元数据一致；
 *   将 VALUES 中的字面量解析为 Value；
 *   构造 InsertOperator 写入数据页与索引。
 * 
 * INSERT 的列/值解析在物理层完成，逻辑层仅保存原始 AST 片段。
 */
public class LogicalInsertOperator extends LogicalOperator {
    /** 目标表名。 */
    public final String tableName;
    /** INSERT 指定的列列表；null 表示插入所有列（按表定义顺序）。 */
    public final ExpressionList<Column> columns;
    /** VALUES 子句表达式（Values 或括号表达式列表）。 */
    public final Expression values;

    /**
     * @param tableName 表名
     * @param columns   列列表，可为 null
     * @param values    VALUES 表达式
     */
    public LogicalInsertOperator(String tableName, ExpressionList<Column> columns, Expression values) {
        super(Collections.emptyList());
        this.tableName = tableName;
        this.columns = columns;
        this.values = values;
    }

    @Override
    public String toString() {
        return "InsertOperator(table=" + tableName + ", columns=" + columns + ", values=" + values + ")";
    }
}
