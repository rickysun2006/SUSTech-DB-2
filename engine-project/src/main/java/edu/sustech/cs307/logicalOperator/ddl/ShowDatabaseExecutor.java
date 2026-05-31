package edu.sustech.cs307.logicalOperator.ddl;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.system.DBManager;
import net.sf.jsqlparser.statement.ShowStatement;
import org.pmw.tinylog.Logger;

/**
 * SHOW DATABASES / SHOW TABLES 执行器。
 * 
 * 对应 SQL：
 * 
 * SHOW DATABASES;
 * SHOW TABLES;
 * 
 * 注：SHOW TABLES 也可由 ShowTablesStatement 在 LogicalPlanner 中
 * 直接调用 dbManager.showTables()，与本类 TABLES 分支效果相同。
 * SHOW INDEX 由 LogicalPlanner 正则单独处理，不在本类。
 * 
 * 在 LogicalPlanner 中的位置：
 * 解析通用 ShowStatement 时调用；只读 catalog。
 * 
 * 元数据与磁盘变更：
 * 
 *   SHOW DATABASES — 无磁盘访问；本引擎单库固定输出 CS307 表格到日志。
 *   SHOW TABLES — DBManager#showTables() 读取元数据中的表名列表并打印，不修改任何文件。
 * 
 */
public class ShowDatabaseExecutor implements DMLExecutor {

    private final ShowStatement showStatement;
    private final DBManager dbManager;

    public ShowDatabaseExecutor(ShowStatement showStatement, DBManager dbManager) {
        this.showStatement = showStatement;
        this.dbManager = dbManager;
    }

    @Override
    public void execute() throws DBException {
        String command = showStatement.getName();
        if (command.equalsIgnoreCase("DATABASES")) {
            // we only have one database
            Logger.info("|-----------|");
            Logger.info("| Databases |");
            Logger.info("|-----------|");
            Logger.info("|   CS307   |");
            Logger.info("|-----------|");
        } else if (command.equalsIgnoreCase("TABLES")) {
            dbManager.showTables();
        } else {
            throw new DBException(ExceptionTypes.UnsupportedCommand(String.format("SHOW %s", command)));
        }
    }

}
