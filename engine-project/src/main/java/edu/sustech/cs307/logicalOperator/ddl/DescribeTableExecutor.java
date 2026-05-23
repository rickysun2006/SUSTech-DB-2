package edu.sustech.cs307.logicalOperator.ddl;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.system.DBManager;
import net.sf.jsqlparser.statement.DescribeStatement;

public class DescribeTableExecutor implements DMLExecutor {
    private final DescribeStatement describeStmt;
    private final DBManager dbManager;

    public DescribeTableExecutor(DescribeStatement describeStmt, DBManager dbManager) {
        this.describeStmt = describeStmt;
        this.dbManager = dbManager;
    }

    @Override
    public void execute() throws DBException {
        String tableName = describeStmt.getTable().getName();
        dbManager.descTable(tableName);
    }
}
