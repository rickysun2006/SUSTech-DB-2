package edu.sustech.cs307.logicalOperator;

import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.operators.relational.ExpressionList;
import net.sf.jsqlparser.schema.Column;

import java.util.Collections;

/**
 * 逻辑插入算子，表示 SQL {@code INSERT INTO ... VALUES ...} 的数据修改操作。
 * <p>
 * <b>逻辑计划节点含义</b>：向表 {@code tableName} 插入一行或多行数据；
 * {@code columns} 指定目标列（可为 null，表示按表定义顺序填全部列），
 * {@code values} 为 VALUES 子句的 JSQLParser 表达式（单行或多行括号列表）。
 * <p>
 * <b>在 LogicalPlanner 树中的位置</b>：
 * {@code LogicalPlanner.handleInsert} 对 INSERT 语句直接返回本算子作为<b>整棵逻辑计划的根</b>，
 * 无子节点（叶节点且同时为根）。不经过 Join/Filter/Project 等查询算子。
 * {@code resolveAndPlan} 将返回的 {@code LogicalInsertOperator} 交给
 * {@code PhysicalPlanner.generateOperator} 执行。
 * <p>
 * <b>与 PhysicalPlanner 的对应</b>：
 * {@link edu.sustech.cs307.optimizer.PhysicalPlanner#handleInsert} 负责：
 * <ol>
 *   <li>校验列名、列数、类型与表元数据一致；</li>
 *   <li>将 VALUES 中的字面量解析为 {@link edu.sustech.cs307.value.Value}；</li>
 *   <li>构造 {@link edu.sustech.cs307.physicalOperator.InsertOperator} 写入数据页与索引。</li>
 * </ol>
 * INSERT 的列/值解析在物理层完成，逻辑层仅保存原始 AST 片段。
 *
 * @see edu.sustech.cs307.optimizer.LogicalPlanner#handleInsert
 */
public class LogicalInsertOperator extends LogicalOperator {
    /** 目标表名。 */
    public final String tableName;
    /** INSERT 指定的列列表；null 表示插入所有列（按表定义顺序）。 */
    public final ExpressionList<Column> columns;
    /** VALUES 子句表达式（{@code Values} 或括号表达式列表）。 */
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
