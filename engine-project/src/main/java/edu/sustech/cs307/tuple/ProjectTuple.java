package edu.sustech.cs307.tuple;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.meta.TabCol;
import edu.sustech.cs307.value.Value;

import java.util.ArrayList;
import java.util.List;

/**
 * 投影元组（ProjectTuple）：表示 SELECT 投影操作后的列子集视图。
 * <p>
 * Project 算子不改变行的“物理内容”，仅改变可见列集合：
 * 输入元组 {@code inputTuple} 可能包含 10 列，投影后 {@code schema} 只保留 3 列。
 * {@code ProjectTuple} 作为轻量包装器，将列访问请求转发给输入元组。
 * </p>
 *
 * <h3>列可见性规则</h3>
 * <p>
 * {@link #getValue(TabCol)} 仅在 {@code schema} 列表中存在的列才返回值，
 * 不在投影列表中的列返回 null（对上层而言“不可见”）。
 * 表名匹配采用宽松策略：任一侧 tableName 为 null 视为匹配。
 * </p>
 *
 * @see AggregateTuple 聚合投影（含 GROUP BY 列 + 聚合列）
 * @see JoinTuple     JOIN 后的宽表，Project 在其上裁剪列
 */
public class ProjectTuple extends Tuple {
    /** 投影后保留的列模式（SELECT 列表）。 */
    private final List<TabCol> schema;
    /** 投影算子的输入元组（完整宽表行）。 */
    private final Tuple inputTuple;

    /**
     * @param inputTuple 子算子输出的完整元组
     * @param schema     SELECT 列表对应的列模式
     */
    public ProjectTuple(Tuple inputTuple, List<TabCol> schema) {
        this.schema = schema;
        this.inputTuple = inputTuple;
    }

    /**
     * 若 tabCol 在投影 schema 中，则从 inputTuple 转发取值；否则返回 null。
     */
    @Override
    public Value getValue(TabCol tabCol) throws DBException {
        for (TabCol projectColumn : schema) {
            boolean tableMatch = (projectColumn.getTableName() == null || tabCol.getTableName() == null || projectColumn.getTableName().equals(tabCol.getTableName()));
            boolean columnMatch = (projectColumn.getColumnName() != null && projectColumn.getColumnName().equals(tabCol.getColumnName()));
            if (tableMatch && columnMatch) {
                return inputTuple.getValue(tabCol);
            }
        }
        return null;
    }

    /** @return 投影后的列模式（即 SELECT 列表） */
    @Override
    public TabCol[] getTupleSchema() {
        return schema.toArray(new TabCol[0]);
    }

    /** 按 schema 顺序从 inputTuple 提取投影列值。 */
    @Override
    public Value[] getValues() throws DBException {
        ArrayList<Value> values = new ArrayList<>();
        for (var tabCol : this.schema) {
            Value value = getValue(tabCol);
            values.add(value);
        }
        return values.toArray(new Value[0]);
    }
}
