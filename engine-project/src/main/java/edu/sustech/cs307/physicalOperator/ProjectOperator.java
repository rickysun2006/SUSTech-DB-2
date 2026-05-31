package edu.sustech.cs307.physicalOperator;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.meta.ColumnMeta;
import edu.sustech.cs307.tuple.ProjectTuple;
import edu.sustech.cs307.tuple.Tuple;
import edu.sustech.cs307.meta.TabCol;
import edu.sustech.cs307.value.ValueType;

import java.util.ArrayList;
import java.util.List;

/**
 * 投影（Projection）物理算子，实现 SQL {@code SELECT} 列列表的列裁剪。
 * <p>
 * <b>Volcano 模型中的角色</b>：一元算子，对子算子输出的每一行按 {@code outputSchema} 指定的
 * (表名, 列名) 对提取子集，包装为 {@link ProjectTuple} 向上返回。Schema 变窄但行数不变
 * （与 Filter 相反：Filter 减行，Project 减列）。
 * </p>
 * <p>
 * <b>与上下游算子的关系</b>：
 * <ul>
 *   <li><b>上游</b>：Filter、Join、Aggregate、Sort 等（逻辑计划中 Project 通常在 Filter 之后，
 *       有 ORDER BY 时 Sort 在 Project 之前）；</li>
 *   <li><b>下游</b>：执行引擎 {@code DBEntry} 直接消费，或作为计划树根节点；</li>
 *   <li><b>逻辑对应</b>：{@code LogicalProjectOperator}，由 {@code PhysicalPlanner.handleProject} 生成。</li>
 * </ul>
 * </p>
 * <p>
 * <b>SELECT * 处理</b>：若 outputSchema 仅含 {@code ("*", "*")}，构造时将展开为子算子全部列，
 * 等价于不做列裁剪但仍走 ProjectTuple 包装路径。
 * </p>
 * <p>
 * <b>Task 对应关系</b>：<b>Task 2 基础</b> — SELECT 任意列投影（非仅 *），
 * 是逻辑计划构建中「无聚合则 Project、有聚合则 Aggregate」二选一分支的物理实现。
 * </p>
 *
 * @see ProjectTuple
 */
public class ProjectOperator implements PhysicalOperator {

    /** 子算子，提供完整宽表元组 */
    private PhysicalOperator child;
    /** 需要输出的 (表名, 列名) 列表，决定投影后的 Schema */
    private List<TabCol> outputSchema;
    /** 当前投影后的元组，供 Current() 返回 */
    private Tuple currentTuple;

    /**
     * 构造投影算子。
     *
     * @param child        子算子
     * @param outputSchema SELECT 列列表；若为 * 则自动展开为子算子全部列
     */
    public ProjectOperator(PhysicalOperator child, List<TabCol> outputSchema) {
        this.child = child;
        this.outputSchema = outputSchema;
        // SELECT * ：展开为子算子 outputSchema 中的每一列
        if (this.outputSchema.size() == 1 && this.outputSchema.get(0).getTableName().equals("*")) {
            List<TabCol> newOutputSchema = new ArrayList<>();
            for (ColumnMeta tabCol : child.outputSchema()) {
                newOutputSchema.add(new TabCol(tabCol.tableName, tabCol.name));
            }
            this.outputSchema = newOutputSchema;
        }
    }

    /**
     * Volcano 探测：直接委托子算子，投影不改变行数。
     */
    @Override
    public boolean hasNext() throws DBException {
        return child.hasNext();
    }

    /**
     * Volcano 打开：递归初始化子算子。
     */
    @Override
    public void Begin() throws DBException {
        child.Begin();
    }

    /**
     * Volcano 前进：从子算子取一行并构造 ProjectTuple。
     * <p>
     * 拉取链：hasNext 确认有数据 → child.Next() → child.Current() → new ProjectTuple(...)。
     * ProjectTuple 按 TabCol 列表从输入 Tuple 中按名取值，支持跨表 JOIN 后的列消歧。
     * </p>
     */
    @Override
    public void Next() throws DBException {
        if (hasNext()) {
            child.Next();
            Tuple inputTuple = child.Current();
            if (inputTuple != null) {
                currentTuple = new ProjectTuple(inputTuple, outputSchema);
            } else {
                currentTuple = null;
            }
        } else {
            currentTuple = null;
        }
    }

    /**
     * Volcano 读取：返回当前投影后的元组。
     */
    @Override
    public Tuple Current() {
        return currentTuple;
    }

    /**
     * Volcano 关闭：递归关闭子算子。
     */
    @Override
    public void Close() {
        child.Close();
        currentTuple = null;
    }

    /**
     * 根据 outputSchema 中的 TabCol，从子算子 Schema 中匹配并返回对应的 ColumnMeta 列表。
     */
    @Override
    public ArrayList<ColumnMeta> outputSchema() {
        ArrayList<ColumnMeta> result = new ArrayList<>();
        ArrayList<ColumnMeta> childSchema = child.outputSchema();
        for (TabCol tabCol : outputSchema) {
            for (ColumnMeta meta : childSchema) {
                // 表名可为 null（未限定表名时匹配任意表）；列名必须精确匹配
                if ((tabCol.getTableName() == null || tabCol.getTableName().equals(meta.tableName)) 
                    && tabCol.getColumnName().equals(meta.name)) {
                    result.add(meta);
                    break;
                }
            }
        }
        return result;
    }
}
