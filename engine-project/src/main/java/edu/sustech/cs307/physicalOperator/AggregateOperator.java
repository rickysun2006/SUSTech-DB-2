package edu.sustech.cs307.physicalOperator;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.meta.ColumnMeta;
import edu.sustech.cs307.meta.TabCol;
import edu.sustech.cs307.tuple.AggregateTuple;
import edu.sustech.cs307.tuple.Tuple;
import edu.sustech.cs307.value.Value;
import edu.sustech.cs307.value.ValueType;
import net.sf.jsqlparser.expression.Function;
import net.sf.jsqlparser.statement.select.SelectItem;

import java.util.ArrayList;
import java.util.List;

public class AggregateOperator implements PhysicalOperator {
    private final PhysicalOperator child;
    private final List<SelectItem<?>> selectItems;
    private final List<TabCol> outputSchema;
    private Tuple resultTuple;
    private boolean isEvaluated;
    private boolean isReturned;

    public AggregateOperator(PhysicalOperator child, List<SelectItem<?>> selectItems, List<TabCol> outputSchema) {
        this.child = child;
        this.selectItems = selectItems;
        this.outputSchema = outputSchema;
        this.isEvaluated = false;
        this.isReturned = false;
        this.resultTuple = null;
    }

    @Override
    public boolean hasNext() throws DBException {
        if (!isEvaluated) {
            evaluateAggregations();
        }
        return !isReturned;
    }

    @Override
    public void Begin() throws DBException {
        child.Begin();
        isEvaluated = false;
        isReturned = false;
        resultTuple = null;
    }

    @Override
    public void Next() throws DBException {
        if (hasNext()) {
            isReturned = true;
        }
    }

    @Override
    public Tuple Current() {
        return resultTuple;
    }

    @Override
    public void Close() {
        child.Close();
        isEvaluated = false;
        isReturned = false;
        resultTuple = null;
    }

    @Override
    public ArrayList<ColumnMeta> outputSchema() {
        ArrayList<ColumnMeta> result = new ArrayList<>();
        // In order to make header output logic work in DBEntry, we return a synthesized list of column metas
        int offset = 0;
        for (TabCol tc : outputSchema) {
            result.add(new ColumnMeta(tc.getTableName() != null ? tc.getTableName() : "", tc.getColumnName(), ValueType.INTEGER, 8, offset));
            offset += 8;
        }
        return result;
    }

    private void evaluateAggregations() throws DBException {
        int[] counts = new int[selectItems.size()];
        // Initialize default count=0
        for (int i = 0; i < counts.length; i++) counts[i] = 0;

        // Iterate through all child tuples to accumulate values
        while (child.hasNext()) {
            child.Next();
            Tuple inputTuple = child.Current();
            if (inputTuple != null) {
                for (int i = 0; i < selectItems.size(); i++) {
                    SelectItem<?> selectItem = selectItems.get(i);
                    if (selectItem.getExpression() instanceof Function function) {
                        if (function.getName().equalsIgnoreCase("COUNT")) {
                            counts[i]++;
                        } else {
                            throw new DBException(ExceptionTypes.NotSupportedOperation(function));
                        }
                    }
                }
            }
        }

        // Pack the result into AggregateTuple
        List<Value> results = new ArrayList<>();
        for (int count : counts) {
            results.add(new Value((long)count)); // Or integer if we want, our Value supports LONG for INTEGER ValueType
        }
        resultTuple = new AggregateTuple(outputSchema, results);
        isEvaluated = true;
    }
}
