package edu.sustech.cs307.logicalOperator.ddl;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.system.DBManager;
import net.sf.jsqlparser.statement.ShowStatement;
import org.pmw.tinylog.Logger;

/**
 * {@code SHOW DATABASES} / {@code SHOW TABLES} 执行器。
 * <p>
 * <b>对应 SQL</b>：
 * <pre>
 * SHOW DATABASES;
 * SHOW TABLES;
 * </pre>
 * 注：{@code SHOW TABLES} 也可由 {@code ShowTablesStatement} 在 {@code LogicalPlanner} 中
 * 直接调用 {@code dbManager.showTables()}，与本类 {@code TABLES} 分支效果相同。
 * {@code SHOW INDEX} 由 {@code LogicalPlanner} 正则单独处理，不在本类。
 * <p>
 * <b>在 LogicalPlanner 中的位置</b>：
 * 解析通用 {@link ShowStatement} 时调用；只读 catalog。
 * <p>
 * <b>元数据与磁盘变更</b>：
 * <ul>
 *   <li><b>SHOW DATABASES</b> — 无磁盘访问；本引擎单库固定输出 {@code CS307} 表格到日志。</li>
 *   <li><b>SHOW TABLES</b> — {@link DBManager#showTables()} 读取元数据中的表名列表并打印，不修改任何文件。</li>
 * </ul>
 *
 * @see DescribeTableExecutor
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
