package edu.sustech.cs307.logicalOperator.ddl;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.system.DBManager;
import net.sf.jsqlparser.statement.drop.Drop;
import org.pmw.tinylog.Logger;

public class DropTableExecutor implements DMLExecutor {

    private final Drop dropStmt;
    private final DBManager dbManager;

    public DropTableExecutor(Drop dropStmt, DBManager dbManager) {
        this.dropStmt = dropStmt;
        this.dbManager = dbManager;
    }

    @Override
    public void execute() throws DBException {
        if (!dropStmt.getType().equalsIgnoreCase("TABLE")) {
            throw new DBException(ExceptionTypes.UnsupportedCommand("Only DROP TABLE is supported"));
        }
        String tableName = dropStmt.getName().getName();
        try {
            dbManager.dropTable(tableName);
        } catch (DBException e) {
            if (dropStmt.isIfExists()) {
                Logger.info("Table {} does not exist, skipping drop.", tableName);
            } else {
                throw e;
            }
        }
    }
}
