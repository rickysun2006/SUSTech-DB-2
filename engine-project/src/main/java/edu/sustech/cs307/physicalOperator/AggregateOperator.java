package edu.sustech.cs307.physicalOperator;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.meta.ColumnMeta;
import edu.sustech.cs307.meta.TabCol;
import edu.sustech.cs307.tuple.AggregateTuple;
import edu.sustech.cs307.tuple.Tuple;
import edu.sustech.cs307.value.Value;
import edu.sustech.cs307.value.ValueComparer;
import edu.sustech.cs307.value.ValueType;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.Function;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.statement.select.SelectItem;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class AggregateOperator implements PhysicalOperator {
    private final PhysicalOperator child;
    private final List<SelectItem<?>> selectItems;
    private final List<Expression> groupByExprs;
    private final List<TabCol> outputSchema;

    private List<AggregateTuple> resultTuples = new ArrayList<>();
    private int currentIndex;
    private Tuple currentTuple;
    private boolean isEvaluated;
    private boolean isOpen;

    public AggregateOperator(PhysicalOperator child, List<SelectItem<?>> selectItems,
                             List<Expression> groupByExprs, List<TabCol> outputSchema) {
        this.child = child;
        this.selectItems = selectItems;
        this.groupByExprs = groupByExprs == null ? List.of() : groupByExprs;
        this.outputSchema = outputSchema;
    }

    @Override
    public boolean hasNext() throws DBException {
        if (!isOpen) {
            return false;
        }
        if (!isEvaluated) {
            evaluateAggregations();
        }
        return currentIndex < resultTuples.size();
    }

    @Override
    public void Begin() throws DBException {
        child.Begin();
        resultTuples = new ArrayList<>();
        currentIndex = 0;
        currentTuple = null;
        isEvaluated = false;
        isOpen = true;
    }

    @Override
    public void Next() throws DBException {
        if (!hasNext()) {
            currentTuple = null;
            return;
        }
        currentTuple = resultTuples.get(currentIndex);
        currentIndex++;
    }

    @Override
    public Tuple Current() {
        return currentTuple;
    }

    @Override
    public void Close() {
        child.Close();
        resultTuples = new ArrayList<>();
        currentIndex = 0;
        currentTuple = null;
        isEvaluated = false;
        isOpen = false;
    }

    @Override
    public ArrayList<ColumnMeta> outputSchema() {
        ArrayList<ColumnMeta> result = new ArrayList<>();
        int offset = 0;
        for (TabCol tc : outputSchema) {
            ValueType type = inferOutputType(tc);
            int len = type == ValueType.CHAR ? Value.CHAR_SIZE : 8;
            result.add(new ColumnMeta(
                    tc.getTableName() != null ? tc.getTableName() : "",
                    tc.getColumnName(),
                    type,
                    len,
                    offset));
            offset += len;
        }
        return result;
    }

    private ValueType inferOutputType(TabCol tabCol) {
        String name = tabCol.getColumnName();
        if (name != null && name.startsWith("COUNT(")) {
            return ValueType.INTEGER;
        }
        if (name != null && (name.startsWith("MAX(") || name.startsWith("MIN("))) {
            return ValueType.FLOAT;
        }
        return ValueType.INTEGER;
    }

    private void evaluateAggregations() throws DBException {
        Map<String, GroupAccumulator> groups = new LinkedHashMap<>();

        while (child.hasNext()) {
            child.Next();
            Tuple inputTuple = child.Current();
            if (inputTuple == null) {
                continue;
            }
            String groupKey = buildGroupKey(inputTuple);
            GroupAccumulator accumulator = groups.get(groupKey);
            if (accumulator == null) {
                groups.put(groupKey, new GroupAccumulator(inputTuple));
            } else {
                accumulator.accumulateRow(inputTuple);
            }
        }

        resultTuples = new ArrayList<>();
        for (GroupAccumulator accumulator : groups.values()) {
            resultTuples.add(accumulator.toTuple());
        }
        isEvaluated = true;
        currentIndex = 0;
    }

    private String buildGroupKey(Tuple tuple) throws DBException {
        if (groupByExprs.isEmpty()) {
            return "";
        }
        StringBuilder keyBuilder = new StringBuilder();
        for (Expression expr : groupByExprs) {
            Value value = tuple.evaluateExpression(expr);
            keyBuilder.append(formatKeyPart(value)).append('|');
        }
        return keyBuilder.toString();
    }

    private static String formatKeyPart(Value value) {
        if (value == null || value.value == null) {
            return "null";
        }
        return value.type + ":" + value.value;
    }

    private static Expression getFunctionArgument(Function function) {
        if (function.isAllColumns()) {
            return null;
        }
        if (function.getParameters() == null || function.getParameters().isEmpty()) {
            return null;
        }
        return (Expression) function.getParameters().get(0);
    }

    private static Value cloneValue(Value value) {
        return new Value(value.value, value.type);
    }

    private final class GroupAccumulator {
        private final List<Value> groupValues = new ArrayList<>();
        private final int[] counts;
        private final Value[] maxValues;
        private final boolean[] maxInitialized;
        private final Value[] minValues;
        private final boolean[] minInitialized;

        private GroupAccumulator(Tuple firstTuple) throws DBException {
            for (Expression expr : groupByExprs) {
                groupValues.add(firstTuple.evaluateExpression(expr));
            }
            counts = new int[selectItems.size()];
            maxValues = new Value[selectItems.size()];
            maxInitialized = new boolean[selectItems.size()];
            minValues = new Value[selectItems.size()];
            minInitialized = new boolean[selectItems.size()];
            accumulateRow(firstTuple);
        }

        void accumulateRow(Tuple tuple) throws DBException {
            for (int i = 0; i < selectItems.size(); i++) {
                SelectItem<?> selectItem = selectItems.get(i);
                if (selectItem.getExpression() instanceof Function function) {
                    accumulateFunction(tuple, i, function);
                }
            }
        }

        private void accumulateFunction(Tuple tuple, int index, Function function) throws DBException {
            String name = function.getName();
            if (name.equalsIgnoreCase("COUNT")) {
                counts[index]++;
                return;
            }
            Expression argExpr = getFunctionArgument(function);
            Value value = argExpr == null ? new Value(1L) : tuple.evaluateExpression(argExpr);
            if (value == null) {
                return;
            }
            if (name.equalsIgnoreCase("MAX")) {
                if (!maxInitialized[index] || ValueComparer.compare(value, maxValues[index]) > 0) {
                    maxValues[index] = cloneValue(value);
                    maxInitialized[index] = true;
                }
            } else if (name.equalsIgnoreCase("MIN")) {
                if (!minInitialized[index] || ValueComparer.compare(value, minValues[index]) < 0) {
                    minValues[index] = cloneValue(value);
                    minInitialized[index] = true;
                }
            } else {
                throw new DBException(ExceptionTypes.NotSupportedOperation(function));
            }
        }

        AggregateTuple toTuple() throws DBException {
            List<Value> results = new ArrayList<>();
            for (int i = 0; i < selectItems.size(); i++) {
                SelectItem<?> selectItem = selectItems.get(i);
                if (selectItem.getExpression() instanceof Column column) {
                    results.add(resolveGroupColumnValue(column));
                } else if (selectItem.getExpression() instanceof Function function) {
                    results.add(getAggregateValue(i, function));
                } else {
                    throw new DBException(ExceptionTypes.NotSupportedOperation(selectItem.getExpression()));
                }
            }
            return new AggregateTuple(outputSchema, results);
        }

        private Value resolveGroupColumnValue(Column column) throws DBException {
            if (groupByExprs.isEmpty()) {
                throw new DBException(ExceptionTypes.NotSupportedOperation(column));
            }
            int index = findGroupIndex(column);
            return cloneValue(groupValues.get(index));
        }

        private int findGroupIndex(Column column) {
            for (int i = 0; i < groupByExprs.size(); i++) {
                Expression groupExpr = groupByExprs.get(i);
                if (groupExpr instanceof Column groupColumn
                        && groupColumn.getColumnName().equalsIgnoreCase(column.getColumnName())) {
                    String table = column.getTable() != null ? column.getTable().getName() : null;
                    String groupTable = groupColumn.getTable() != null ? groupColumn.getTable().getName() : null;
                    if (table == null || groupTable == null || table.equalsIgnoreCase(groupTable)) {
                        return i;
                    }
                }
            }
            return 0;
        }

        private Value getAggregateValue(int index, Function function) throws DBException {
            String name = function.getName();
            if (name.equalsIgnoreCase("COUNT")) {
                return new Value((long) counts[index]);
            }
            if (name.equalsIgnoreCase("MAX")) {
                if (!maxInitialized[index]) {
                    return new Value(0L);
                }
                return cloneValue(maxValues[index]);
            }
            if (name.equalsIgnoreCase("MIN")) {
                if (!minInitialized[index]) {
                    return new Value(0L);
                }
                return cloneValue(minValues[index]);
            }
            throw new DBException(ExceptionTypes.NotSupportedOperation(function));
        }
    }
}
