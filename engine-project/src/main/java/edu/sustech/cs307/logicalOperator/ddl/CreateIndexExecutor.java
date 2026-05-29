package edu.sustech.cs307.logicalOperator.ddl;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.system.DBManager;
import net.sf.jsqlparser.statement.create.index.CreateIndex;
import org.pmw.tinylog.Logger;

import java.util.List;

public class CreateIndexExecutor implements DMLExecutor {
    private final CreateIndex createIndexStmt;
    private final DBManager dbManager;

    public CreateIndexExecutor(CreateIndex createIndexStmt, DBManager dbManager) {
        this.createIndexStmt = createIndexStmt;
        this.dbManager = dbManager;
    }

    @Override
    public void execute() throws DBException {
        String indexName = createIndexStmt.getIndex().getName();
        String tableName = createIndexStmt.getTable().getName();
        List<String> columns = createIndexStmt.getIndex().getColumnsNames();
        if (columns == null || columns.isEmpty()) {
            throw new DBException(ExceptionTypes.InvalidSQL(createIndexStmt.toString(), "Index requires a column"));
        }
        if (columns.size() != 1) {
            throw new DBException(ExceptionTypes.UnsupportedCommand("Only single-column indexes are supported"));
        }
        dbManager.createIndex(indexName, tableName, columns.get(0));
        Logger.info("Successfully created index: {} on {}({})", indexName, tableName, columns.get(0));
    }
}
