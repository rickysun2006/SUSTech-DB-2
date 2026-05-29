package edu.sustech.cs307.logicalOperator.ddl;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.system.DBManager;
import net.sf.jsqlparser.statement.drop.Drop;
import org.pmw.tinylog.Logger;

public class DropIndexExecutor implements DMLExecutor {
    private final Drop dropStmt;
    private final DBManager dbManager;

    public DropIndexExecutor(Drop dropStmt, DBManager dbManager) {
        this.dropStmt = dropStmt;
        this.dbManager = dbManager;
    }

    @Override
    public void execute() throws DBException {
        if (!dropStmt.getType().equalsIgnoreCase("INDEX")) {
            throw new DBException(ExceptionTypes.UnsupportedCommand("Only DROP INDEX is supported"));
        }
        String indexName = dropStmt.getName().getName();
        try {
            dbManager.dropIndex(indexName);
            Logger.info("Successfully dropped index: {}", indexName);
        } catch (DBException e) {
            if (dropStmt.isIfExists()) {
                Logger.info("Index {} does not exist, skipping drop.", indexName);
            } else {
                throw e;
            }
        }
    }
}
