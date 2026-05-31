package edu.sustech.cs307.logicalOperator.ddl;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.system.DBManager;
import net.sf.jsqlparser.statement.drop.Drop;
import org.pmw.tinylog.Logger;

/**
 * {@code DROP TABLE} 语句执行器。
 * <p>
 * <b>对应 SQL</b>：
 * <pre>
 * DROP TABLE [IF EXISTS] 表名;
 * </pre>
 * {@code LogicalPlanner} 对 {@code DROP} 语句按 {@code type} 分支：非 INDEX 类型由本类处理。
 * <p>
 * <b>在 LogicalPlanner 中的位置</b>：
 * 直接 {@code execute()}，不生成逻辑/物理计划。
 * <p>
 * <b>元数据与磁盘变更</b>：
 * 调用 {@link DBManager#dropTable(String)}：
 * <ul>
 *   <li>从 catalog 删除 {@code TableMeta} 及关联索引元数据；</li>
 *   <li>删除或回收该表的数据文件；</li>
 *   <li>删除该表上所有索引的磁盘文件。</li>
 * </ul>
 * 若表不存在且 SQL 含 {@code IF EXISTS}，记录日志并忽略；否则抛出异常。
 *
 * @see CreateTableExecutor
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
