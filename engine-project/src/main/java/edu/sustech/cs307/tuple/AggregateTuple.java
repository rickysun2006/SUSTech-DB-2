package edu.sustech.cs307.tuple;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.meta.TabCol;
import edu.sustech.cs307.value.Value;

import java.util.ArrayList;
import java.util.List;

public class AggregateTuple extends Tuple {
    private final List<TabCol> schema;
    private final List<Value> values;

    public AggregateTuple(List<TabCol> schema, List<Value> values) {
        this.schema = schema;
        this.values = values;
    }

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
        return null; // Not found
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
