package edu.sustech.cs307.logicalOperator.ddl;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.system.DBManager;
import net.sf.jsqlparser.statement.DescribeStatement;

/**
 * DESCRIBE / DESC 表结构查询执行器。
 * 
 * 对应 SQL：
 * 
 * DESCRIBE 表名;
 * DESC 表名;
 * 
 * 
 * 在 LogicalPlanner 中的位置：
 * 解析 DescribeStatement 后直接执行；只读，不修改元数据或磁盘。
 * 
 * 元数据与磁盘变更：
 * 无写操作。调用 DBManager#descTable(String) 从 catalog 读取
 * TableMeta（列名、类型、offset 等）并格式化输出到日志/控制台，
 * 等价于 MySQL 的 DESCRIBE 结果展示。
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
