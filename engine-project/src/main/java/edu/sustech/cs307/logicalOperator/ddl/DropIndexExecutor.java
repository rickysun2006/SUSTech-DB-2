package edu.sustech.cs307.logicalOperator.ddl;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.system.DBManager;
import net.sf.jsqlparser.statement.drop.Drop;
import org.pmw.tinylog.Logger;

/**
 * DROP INDEX 语句执行器。
 * 
 * 对应 SQL：
 * 
 * DROP INDEX [IF EXISTS] 索引名;
 * 
 * LogicalPlanner 当 dropStmt.getType() 为 INDEX 时调用本类。
 * 
 * 在 LogicalPlanner 中的位置：
 * 直接执行，不经过 PhysicalPlanner。
 * 
 * 元数据与磁盘变更：
 * 调用 DBManager#dropIndex(String)：
 * 
 *   从表元数据及全局索引管理中移除 IndexMeta；
 *   删除磁盘上的 B+ 树索引文件。
 * 
 * 表数据文件不受影响；删除索引后相关查询回退为全表扫描。
 * IF EXISTS 时索引不存在仅打日志不抛错。
 */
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
