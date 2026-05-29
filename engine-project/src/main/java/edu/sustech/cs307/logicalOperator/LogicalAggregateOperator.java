package edu.sustech.cs307.logicalOperator;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.meta.TabCol;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.Function;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.statement.select.SelectItem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class LogicalAggregateOperator extends LogicalOperator {
    private final List<SelectItem<?>> selectItems;
    private final List<Expression> groupByExprs;
    private final LogicalOperator child;

    public LogicalAggregateOperator(LogicalOperator child, List<SelectItem<?>> selectItems,
                                     List<Expression> groupByExprs) {
        super(Collections.singletonList(child));
        this.child = child;
        this.selectItems = selectItems;
        this.groupByExprs = groupByExprs == null ? List.of() : groupByExprs;
    }

    public LogicalOperator getChild() {
        return child;
    }

    public List<SelectItem<?>> getSelectItems() {
        return selectItems;
    }

    public List<Expression> getGroupByExprs() {
        return groupByExprs;
    }

    public List<TabCol> getOutputSchema() throws DBException {
        List<TabCol> outputSchema = new ArrayList<>();
        for (SelectItem<?> selectItem : selectItems) {
            if (selectItem.getExpression() instanceof Function function) {
                String params = function.isAllColumns() ? "*" : function.getParameters().toString();
                outputSchema.add(new TabCol("", function.getName().toUpperCase() + "(" + params + ")"));
            } else if (selectItem.getExpression() instanceof Column column) {
                String tableName = column.getTable() != null ? column.getTable().getName() : null;
                outputSchema.add(new TabCol(tableName, column.getColumnName()));
            } else {
                throw new DBException(ExceptionTypes.NotSupportedOperation(selectItem.getExpression()));
            }
        }
        return outputSchema;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        String nodeHeader = "AggregateOperator(selectItems=" + selectItems + ", groupBy=" + groupByExprs + ")";
        String[] childLines = child.toString().split("\\R");

        sb.append(nodeHeader);
        if (childLines.length > 0) {
            sb.append("\n└── ").append(childLines[0]);
            for (int i = 1; i < childLines.length; i++) {
                sb.append("\n    ").append(childLines[i]);
            }
        }
        return sb.toString();
    }
}
