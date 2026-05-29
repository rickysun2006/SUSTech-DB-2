package edu.sustech.cs307.physicalOperator;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.meta.ColumnMeta;
import edu.sustech.cs307.tuple.Tuple;
import edu.sustech.cs307.value.Value;
import edu.sustech.cs307.value.ValueComparer;
import net.sf.jsqlparser.statement.select.OrderByElement;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class SortOperator implements PhysicalOperator {
    private final PhysicalOperator child;
    private final List<OrderByElement> orderByElements;
    private final List<Tuple> sortedTuples = new ArrayList<>();
    private int currentIndex;
    private Tuple currentTuple;
    private boolean isOpen;

    public SortOperator(PhysicalOperator child, List<OrderByElement> orderByElements) {
        this.child = child;
        this.orderByElements = orderByElements;
    }

    @Override
    public void Begin() throws DBException {
        child.Begin();
        sortedTuples.clear();
        while (child.hasNext()) {
            child.Next();
            Tuple tuple = child.Current();
            if (tuple != null) {
                sortedTuples.add(tuple);
            }
        }
        sortedTuples.sort(buildComparator());
        currentIndex = 0;
        currentTuple = null;
        isOpen = true;
    }

    @Override
    public boolean hasNext() {
        if (!isOpen) {
            return false;
        }
        return currentIndex < sortedTuples.size();
    }

    @Override
    public void Next() {
        if (!isOpen || !hasNext()) {
            currentTuple = null;
            return;
        }
        currentTuple = sortedTuples.get(currentIndex);
        currentIndex++;
    }

    @Override
    public Tuple Current() {
        return currentTuple;
    }

    @Override
    public void Close() {
        child.Close();
        sortedTuples.clear();
        currentIndex = 0;
        currentTuple = null;
        isOpen = false;
    }

    @Override
    public ArrayList<ColumnMeta> outputSchema() {
        return child.outputSchema();
    }

    private Comparator<Tuple> buildComparator() {
        return (left, right) -> {
            try {
                for (OrderByElement element : orderByElements) {
                    Value leftValue = left.evaluateExpression(element.getExpression());
                    Value rightValue = right.evaluateExpression(element.getExpression());
                    int cmp = ValueComparer.compare(leftValue, rightValue);
                    if (cmp != 0) {
                        boolean ascending = element.isAsc();
                        return ascending ? cmp : -cmp;
                    }
                }
                return 0;
            } catch (DBException e) {
                throw new RuntimeException(e);
            }
        };
    }
}
