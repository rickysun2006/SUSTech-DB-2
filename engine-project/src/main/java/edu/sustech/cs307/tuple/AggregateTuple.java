package edu.sustech.cs307.tuple;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.meta.TabCol;
import edu.sustech.cs307.value.Value;

import java.util.ArrayList;
import java.util.List;

/**
 * 聚合元组（AggregateTuple）：表示 GROUP BY / 无 GROUP BY 聚合查询的结果行。
 * <p>
 * 聚合算子（AggregateOperator）在完成 COUNT/SUM/AVG/MIN/MAX 等计算后，
 * 将聚合列的 Schema 与对应的聚合结果值封装为本类实例输出。
 * 与 {@link TableTuple} 不同，聚合元组的数据完全在内存中，不绑定物理 RID。
 * </p>
 *
 * <h3>列查找</h3>
 * <p>
 * 通过 (表名, 列名) 在 {@code schema} 列表中线性匹配，命中后返回 {@code values} 中同下标的值。
 * GROUP BY 列与聚合列均作为 Schema 条目存储。
 * </p>
 *
 * @see ProjectTuple 普通投影元组（非聚合）
 */
public class AggregateTuple extends Tuple {
    /** 输出列模式：GROUP BY 列 + 聚合函数列。 */
    private final List<TabCol> schema;
    /** 与 schema 一一对应的结果值。 */
    private final List<Value> values;

    /**
     * @param schema 聚合输出的列模式
     * @param values 与 schema 对应的聚合结果值
     */
    public AggregateTuple(List<TabCol> schema, List<Value> values) {
        this.schema = schema;
        this.values = values;
    }

    /**
     * 按 TabCol 匹配 schema 中下标，返回对应聚合值。
     * 表名匹配允许 null（表示不限制表名）。
     */
    @Override
    public Value getValue(TabCol tabCol) throws DBException {
        for (int i = 0; i < schema.size(); i++) {
            TabCol col = schema.get(i);
            boolean tableMatch = col.getTableName() == null || tabCol.getTableName() == null || col.getTableName().equals(tabCol.getTableName());
            boolean colMatch = col.getColumnName() != null && col.getColumnName().equals(tabCol.getColumnName());
            if (tableMatch && colMatch) {
                return values.get(i);
            }
        }
        return null;
    }

    @Override
    public TabCol[] getTupleSchema() {
        return schema.toArray(new TabCol[0]);
    }

    @Override
    public Value[] getValues() throws DBException {
        return values.toArray(new Value[0]);
    }
}
