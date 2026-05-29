package edu.sustech.cs307.physicalOperator;

import java.util.ArrayList;
import java.util.List;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.meta.ColumnMeta;
import edu.sustech.cs307.record.RID;
import edu.sustech.cs307.system.DBManager;
import edu.sustech.cs307.tuple.TempTuple;
import edu.sustech.cs307.tuple.Tuple;
import edu.sustech.cs307.value.Value;
import edu.sustech.cs307.value.ValueType;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

public class InsertOperator implements PhysicalOperator {
    private final String tableName;
    private final List<String> columnNames;
    private final List<Value> values;
    private final DBManager dbManager;
    private final int columnSize;
    private int rowCount;
    private boolean outputed;

    public InsertOperator(String tableName, List<String> columnNames, List<Value> values, DBManager dbManager) {
        this.tableName = tableName;
        this.columnNames = columnNames;
        this.values = values;
        this.dbManager = dbManager;
        this.columnSize = columnNames.size();
        this.rowCount = 0;
        this.outputed = false;
    }

    @Override
    public boolean hasNext() {
        return !this.outputed;
    }

    @Override
    public void Begin() throws DBException {
        var fileHandle = dbManager.getRecordManager().OpenFile(tableName);
        for (int rowStart = 0; rowStart < values.size(); rowStart += columnSize) {
            ByteBuf buffer = Unpooled.buffer();
            List<Value> rowValues = new ArrayList<>();
            for (int j = 0; j < columnSize; j++) {
                Value value = values.get(rowStart + j);
                buffer.writeBytes(value.ToByte());
                rowValues.add(value);
            }
            RID rid = fileHandle.InsertRecord(buffer);
            dbManager.getIndexManager().onInsert(tableName, rid, columnNames, rowValues);
        }
        this.rowCount = values.size() / columnSize;
    }

    @Override
    public void Next() {
    }

    @Override
    public Tuple Current() {
        ArrayList<Value> values = new ArrayList<>();
        values.add(new Value(rowCount, ValueType.INTEGER));
        this.outputed = true;
        return new TempTuple(values);
    }

    @Override
    public void Close() {
    }

    @Override
    public ArrayList<ColumnMeta> outputSchema() {
        ArrayList<ColumnMeta> outputSchema = new ArrayList<>();
        outputSchema.add(new ColumnMeta("insert", "numberOfInsertRows", ValueType.INTEGER, 0, 0));
        return outputSchema;
    }
}
