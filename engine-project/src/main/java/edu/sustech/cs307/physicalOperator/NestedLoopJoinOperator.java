package edu.sustech.cs307.physicalOperator;

import java.util.ArrayList;
import java.util.Collection;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.meta.ColumnMeta;
import edu.sustech.cs307.meta.TabCol;
import edu.sustech.cs307.tuple.JoinTuple;
import edu.sustech.cs307.tuple.Tuple;
import net.sf.jsqlparser.expression.Expression;

public class NestedLoopJoinOperator implements PhysicalOperator {

    private final PhysicalOperator leftOperator;
    private final PhysicalOperator rightOperator;
    private final ArrayList<ColumnMeta> outputSchema;
    private final TabCol[] joinSchema;

    private Tuple leftTuple;
    private JoinTuple currentTuple;
    private boolean isOpen;
    private boolean readyForNext;
    private boolean needNewLeft;

    public NestedLoopJoinOperator(PhysicalOperator leftOperator, PhysicalOperator rightOperator,
            Collection<Expression> expr) {
        this.leftOperator = leftOperator;
        this.rightOperator = rightOperator;
        this.outputSchema = mergeOutputSchema(leftOperator.outputSchema(), rightOperator.outputSchema());
        this.joinSchema = buildJoinSchema(this.outputSchema);
    }

    @Override
    public boolean hasNext() throws DBException {
        if (!isOpen) {
            return false;
        }
        if (!readyForNext) {
            return advance();
        }
        return currentTuple != null;
    }

    @Override
    public void Begin() throws DBException {
        leftOperator.Begin();
        rightOperator.Begin();
        isOpen = true;
        leftTuple = null;
        currentTuple = null;
        readyForNext = false;
        needNewLeft = true;
    }

    @Override
    public void Next() throws DBException {
        if (!isOpen) {
            return;
        }
        if (!readyForNext) {
            advance();
        }
        readyForNext = false;
    }

    @Override
    public Tuple Current() {
        return currentTuple;
    }

    @Override
    public void Close() {
        leftOperator.Close();
        rightOperator.Close();
        isOpen = false;
        leftTuple = null;
        currentTuple = null;
        readyForNext = false;
        needNewLeft = true;
    }

    @Override
    public ArrayList<ColumnMeta> outputSchema() {
        return outputSchema;
    }

    private boolean advance() throws DBException {
        while (true) {
            if (needNewLeft) {
                if (!leftOperator.hasNext()) {
                    currentTuple = null;
                    return false;
                }
                leftOperator.Next();
                leftTuple = leftOperator.Current();
                rightOperator.Close();
                rightOperator.Begin();
                needNewLeft = false;
            }

            if (rightOperator.hasNext()) {
                rightOperator.Next();
                Tuple rightTuple = rightOperator.Current();
                currentTuple = new JoinTuple(leftTuple, rightTuple, joinSchema);
                readyForNext = true;
                return true;
            }

            needNewLeft = true;
        }
    }

    private static ArrayList<ColumnMeta> mergeOutputSchema(ArrayList<ColumnMeta> leftSchema,
            ArrayList<ColumnMeta> rightSchema) {
        ArrayList<ColumnMeta> merged = new ArrayList<>();
        if (leftSchema != null) {
            merged.addAll(leftSchema);
        }
        if (rightSchema != null) {
            merged.addAll(rightSchema);
        }
        return merged;
    }

    private static TabCol[] buildJoinSchema(ArrayList<ColumnMeta> schema) {
        TabCol[] tabCols = new TabCol[schema.size()];
        for (int i = 0; i < schema.size(); i++) {
            ColumnMeta columnMeta = schema.get(i);
            tabCols[i] = new TabCol(columnMeta.tableName, columnMeta.name);
        }
        return tabCols;
    }
}
