package edu.sustech.cs307.logicalOperator.ddl;

import edu.sustech.cs307.exception.DBException;

/**
 * DDL/DML 语句执行器统一接口。
 * 
 * 与查询类 LogicalOperator 不同：
 * DDL 及元数据查询语句在 LogicalPlanner#resolveAndPlan
 * 中不构建逻辑计划树，而是实例化对应 Executor 并直接 #execute()，
 * 执行完毕后返回 null（无 PhysicalPlanner 参与）。
 * 
 * 实现类位于 logicalOperator.ddl 包，各自对应一条或多条 SQL 命令，
 * 负责修改元数据、索引文件或打印 catalog 信息。
 */
public interface DMLExecutor {
    /**
     * 执行该 DDL/DML 命令：更新元数据、磁盘文件或输出 catalog 信息。
     *
     * @throws DBException 语法不支持、对象不存在等业务异常
     */
    void execute() throws DBException;
}
