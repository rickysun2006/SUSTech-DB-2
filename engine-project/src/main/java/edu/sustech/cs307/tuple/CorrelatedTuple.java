package edu.sustech.cs307.tuple;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.meta.TabCol;
import edu.sustech.cs307.value.Value;

public class CorrelatedTuple extends Tuple {
    private final Tuple outerTuple;
    private final Tuple innerTuple;

    public CorrelatedTuple(Tuple outerTuple, Tuple innerTuple) {
        this.outerTuple = outerTuple;
        this.innerTuple = innerTuple;
    }

    @Override
    public Value getValue(TabCol tabCol) throws DBException {
        Value innerValue = innerTuple.getValue(tabCol);
        if (innerValue != null) {
            return innerValue;
        }
        return outerTuple.getValue(tabCol);
    }

    @Override
    public TabCol[] getTupleSchema() {
        TabCol[] outerSchema = outerTuple.getTupleSchema();
        TabCol[] innerSchema = innerTuple.getTupleSchema();
        TabCol[] combined = new TabCol[outerSchema.length + innerSchema.length];
        System.arraycopy(outerSchema, 0, combined, 0, outerSchema.length);
        System.arraycopy(innerSchema, 0, combined, outerSchema.length, innerSchema.length);
        return combined;
    }

    @Override
    public Value[] getValues() throws DBException {
        Value[] outerValues = outerTuple.getValues();
        Value[] innerValues = innerTuple.getValues();
        Value[] combined = new Value[outerValues.length + innerValues.length];
        System.arraycopy(outerValues, 0, combined, 0, outerValues.length);
        System.arraycopy(innerValues, 0, combined, outerValues.length, innerValues.length);
        return combined;
    }
}
