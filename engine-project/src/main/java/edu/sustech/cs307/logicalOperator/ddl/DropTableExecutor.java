package edu.sustech.cs307.logicalOperator.ddl;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.system.DBManager;
import net.sf.jsqlparser.statement.drop.Drop;
import org.pmw.tinylog.Logger;

/**
 * DROP TABLE 语句执行器。
 * 
 * 对应 SQL：
 * 
 * DROP TABLE [IF EXISTS] 表名;
 * 
 * LogicalPlanner 对 DROP 语句按 type 分支：非 INDEX 类型由本类处理。
 * 
 * 在 LogicalPlanner 中的位置：
 * 直接 execute()，不生成逻辑/物理计划。
 * 
 * 元数据与磁盘变更：
 * 调用 DBManager#dropTable(String)：
 * 
 *   从 catalog 删除 TableMeta 及关联索引元数据；
 *   删除或回收该表的数据文件；
 *   删除该表上所有索引的磁盘文件。
 * 
 * 若表不存在且 SQL 含 IF EXISTS，记录日志并忽略；否则抛出异常。
 */
public class DropTableExecutor implements DMLExecutor {

    /** JSQLParser DROP 语句（type 应为 TABLE）。 */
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
