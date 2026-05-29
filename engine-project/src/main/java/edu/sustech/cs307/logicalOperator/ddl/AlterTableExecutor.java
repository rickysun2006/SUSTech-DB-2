package edu.sustech.cs307.logicalOperator.ddl;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.system.DBManager;
import edu.sustech.cs307.value.ValueType;
import net.sf.jsqlparser.statement.alter.Alter;
import net.sf.jsqlparser.statement.alter.AlterExpression;
import net.sf.jsqlparser.statement.alter.AlterOperation;
import net.sf.jsqlparser.statement.create.table.ColDataType;
import org.pmw.tinylog.Logger;

public class AlterTableExecutor implements DMLExecutor {
    private final Alter alterStmt;
    private final DBManager dbManager;

    public AlterTableExecutor(Alter alterStmt, DBManager dbManager) {
        this.alterStmt = alterStmt;
        this.dbManager = dbManager;
    }

    @Override
    public void execute() throws DBException {
        String tableName = alterStmt.getTable().getName();
        for (AlterExpression alterExpression : alterStmt.getAlterExpressions()) {
            AlterOperation operation = alterExpression.getOperation();
            if (operation == AlterOperation.ADD) {
                if (alterExpression.getColDataTypeList() == null || alterExpression.getColDataTypeList().isEmpty()) {
                    throw new DBException(ExceptionTypes.UnsupportedCommand("ADD COLUMN requires a column definition"));
                }
                var columnDefinition = alterExpression.getColDataTypeList().get(0);
                String columnName = columnDefinition.getColumnName();
                ColDataType colDataType = columnDefinition.getColDataType();
                dbManager.addColumn(tableName, columnName, parseType(colDataType));
                Logger.info("Successfully added column {} to table {}", columnName, tableName);
            } else if (operation == AlterOperation.DROP) {
                String columnName = alterExpression.getColumnName();
                dbManager.dropColumn(tableName, columnName);
                Logger.info("Successfully dropped column {} from table {}", columnName, tableName);
            } else {
                throw new DBException(ExceptionTypes.UnsupportedCommand("Unsupported ALTER operation: " + operation));
            }
        }
    }

    private ValueType parseType(ColDataType colDataType) throws DBException {
        String type = colDataType.getDataType();
        if (type.equalsIgnoreCase("int") || type.equalsIgnoreCase("integer")) {
            return ValueType.INTEGER;
        }
        if (type.equalsIgnoreCase("float") || type.equalsIgnoreCase("double")) {
            return ValueType.FLOAT;
        }
        if (type.equalsIgnoreCase("char") || type.equalsIgnoreCase("varchar")) {
            return ValueType.CHAR;
        }
        throw new DBException(ExceptionTypes.UnsupportedCommand("Unsupported column type: " + type));
    }
}
