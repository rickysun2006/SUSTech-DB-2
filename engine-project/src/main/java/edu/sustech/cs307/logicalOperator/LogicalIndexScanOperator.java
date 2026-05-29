package edu.sustech.cs307.logicalOperator;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.system.DBManager;
import edu.sustech.cs307.value.Value;

import java.util.Collections;

public class LogicalIndexScanOperator extends LogicalOperator {
    private final String tableName;
    private final String indexName;
    private final String columnName;
    private final Value lookupValue;
    private final DBManager dbManager;

    public LogicalIndexScanOperator(String tableName, String indexName, String columnName,
                                    Value lookupValue, DBManager dbManager) throws DBException {
        super(Collections.emptyList());
        this.tableName = tableName;
        this.indexName = indexName;
        this.columnName = columnName;
        this.lookupValue = lookupValue;
        this.dbManager = dbManager;
        if (!dbManager.isTableExists(tableName)) {
            throw new DBException(ExceptionTypes.TableDoesNotExist(tableName));
        }
        if (dbManager.getIndexManager().getIndex(indexName) == null) {
            throw new DBException(ExceptionTypes.IndexDoesNotExist(indexName));
        }
    }

    public String getTableName() {
        return tableName;
    }

    public String getIndexName() {
        return indexName;
    }

    public String getColumnName() {
        return columnName;
    }

    public Value getLookupValue() {
        return lookupValue;
    }

    @Override
    public String toString() {
        return "IndexScanOperator(table=" + tableName + ", index=" + indexName
                + ", condition=" + columnName + " = " + lookupValue + ")";
    }
}
