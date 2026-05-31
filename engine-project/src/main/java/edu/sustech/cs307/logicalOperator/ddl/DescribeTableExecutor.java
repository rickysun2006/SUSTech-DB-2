package edu.sustech.cs307.logicalOperator.ddl;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.system.DBManager;
import net.sf.jsqlparser.statement.DescribeStatement;

/**
 * {@code DESCRIBE} / {@code DESC} 表结构查询执行器。
 * <p>
 * <b>对应 SQL</b>：
 * <pre>
 * DESCRIBE 表名;
 * DESC 表名;
 * </pre>
 * <p>
 * <b>在 LogicalPlanner 中的位置</b>：
 * 解析 {@link DescribeStatement} 后直接执行；只读，不修改元数据或磁盘。
 * <p>
 * <b>元数据与磁盘变更</b>：
 * <b>无写操作</b>。调用 {@link DBManager#descTable(String)} 从 catalog 读取
 * {@code TableMeta}（列名、类型、offset 等）并格式化输出到日志/控制台，
 * 等价于 MySQL 的 {@code DESCRIBE} 结果展示。
 *
 * @see ShowDatabaseExecutor
 */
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
