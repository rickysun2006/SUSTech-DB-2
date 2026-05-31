package edu.sustech.cs307.optimizer;

import java.io.StringReader;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.logicalOperator.LogicalAggregateOperator;
import edu.sustech.cs307.logicalOperator.LogicalDeleteOperator;
import edu.sustech.cs307.logicalOperator.LogicalFilterOperator;
import edu.sustech.cs307.logicalOperator.LogicalInsertOperator;
import edu.sustech.cs307.logicalOperator.LogicalJoinOperator;
import edu.sustech.cs307.logicalOperator.LogicalOperator;
import edu.sustech.cs307.logicalOperator.LogicalProjectOperator;
import edu.sustech.cs307.logicalOperator.LogicalSortOperator;
import edu.sustech.cs307.logicalOperator.LogicalTableScanOperator;
import edu.sustech.cs307.logicalOperator.LogicalUpdateOperator;
import edu.sustech.cs307.logicalOperator.ddl.AlterTableExecutor;
import edu.sustech.cs307.logicalOperator.ddl.CreateIndexExecutor;
import edu.sustech.cs307.logicalOperator.ddl.CreateTableExecutor;
import edu.sustech.cs307.logicalOperator.ddl.DescribeTableExecutor;
import edu.sustech.cs307.logicalOperator.ddl.DropIndexExecutor;
import edu.sustech.cs307.logicalOperator.ddl.DropTableExecutor;
import edu.sustech.cs307.logicalOperator.ddl.ExplainExecutor;
import edu.sustech.cs307.logicalOperator.ddl.ShowDatabaseExecutor;
import edu.sustech.cs307.system.DBManager;
import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.parser.CCJSqlParserManager;
import net.sf.jsqlparser.parser.JSqlParser;
import net.sf.jsqlparser.statement.Commit;
import net.sf.jsqlparser.statement.DescribeStatement;
import net.sf.jsqlparser.statement.ExplainStatement;
import net.sf.jsqlparser.statement.ShowStatement;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.create.index.CreateIndex;
import net.sf.jsqlparser.statement.alter.Alter;
import net.sf.jsqlparser.statement.create.table.CreateTable;
import net.sf.jsqlparser.statement.drop.Drop;
import net.sf.jsqlparser.statement.delete.Delete;
import net.sf.jsqlparser.statement.insert.Insert;
import net.sf.jsqlparser.statement.select.Join;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;
import net.sf.jsqlparser.statement.select.SelectItem;
import net.sf.jsqlparser.statement.show.ShowTablesStatement;
import net.sf.jsqlparser.statement.update.Update;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.Function;

/**
 * 逻辑计划器：把用户 SQL 编译成逻辑计划树（LogicalOperator）。
 * 
 * 说明：Planner 与 Operator 的分工
 * 
 *   LogicalPlanner（本类）：只描述"要做什么"——扫哪张表、是否过滤、如何连接、投影哪些列。
 *       不涉及 SeqScan 还是 IndexScan、NestedLoop 还是 HashJoin 等物理细节。
 *   PhysicalPlanner：递归遍历逻辑树，为每个节点选择具体物理算法并实例化 迭代器 算子。
 *   PhysicalOperator：真正执行，通过 Begin/hasNext/Next/Current/Close 向上层"吐"元组。
 * 
 * 
 * 说明：SELECT 的逻辑树构建顺序（从扫描表开始，一层层往外包）
 * 
 *   TableScan（FROM 表，叶节点）
 *     → Join*（每多一个 JOIN 包一层，左深树）
 *     → Filter（仅当 WHERE 非空；之后可能经 IndexScanOptimizer 优化为 IndexScan）
 *     → Project 或 Aggregate（有 GROUP BY / 聚合函数则 Aggregate，否则 Project）
 *     → Sort（仅当 ORDER BY 非空，通常成为根）
 * 
 * 
 * 注意：DDL 与 DML 的不同路径
 * CREATE/DROP/ALTER/EXPLAIN 等语句在本类中直接调用 ddl 包下的 Executor 执行，
 * 返回 null，因此不会进入 PhysicalPlanner。
 */
public class LogicalPlanner {

    /** 匹配 BEGIN / BEGIN WORK / BEGIN TRANSACTION（事务开始，Task 4） */
    private static final Pattern BEGIN_PATTERN = Pattern.compile("(?i)^BEGIN(?:\\s+(?:WORK|TRANSACTION))?$");
    private static final Pattern START_TRANSACTION_PATTERN = Pattern.compile("(?i)^START\\s+TRANSACTION$");
    private static final Pattern ROLLBACK_PATTERN = Pattern.compile("(?i)^ROLLBACK$");
    private static final Pattern SAVEPOINT_PATTERN =
            Pattern.compile("(?i)^SAVEPOINT\\s+([A-Za-z_][A-Za-z0-9_]*)$");
    private static final Pattern ROLLBACK_TO_SAVEPOINT_PATTERN =
            Pattern.compile("(?i)^ROLLBACK\\s+TO\\s+SAVEPOINT\\s+([A-Za-z_][A-Za-z0-9_]*)$");
    /** SHOW INDEX idx_name — JSQLParser 未内置，用手写正则解析 */
    private static final Pattern SHOW_INDEX_PATTERN =
            Pattern.compile("(?i)^SHOW\\s+INDEX\\s+([A-Za-z_][A-Za-z0-9_]*)$");
    private static final Pattern RELEASE_SAVEPOINT_PATTERN =
            Pattern.compile("(?i)^RELEASE(?:\\s+SAVEPOINT)?\\s+([A-Za-z_][A-Za-z0-9_]*)$");

    /**
     * SQL 编译入口：解析语句 → 生成逻辑计划或执行 DDL/事务命令。
     *
     * @param dbManager 数据库门面，供 Executor 和 TableScan 查元数据
     * @param sql       用户输入的原始 SQL 字符串
     * @return 逻辑计划树根；若语句已在内部执行完毕（DDL/COMMIT/事务命令）则返回 null
     */
    public static LogicalOperator resolveAndPlan(DBManager dbManager, String sql) throws DBException {
        if (sql == null || sql.isBlank()) {
            return null;
        }

        // 事务控制语句不走 JSQLParser，直接交给 DBManager/TransactionManager
        if (handleManualTransactionCommand(dbManager, sql)) {
            return null;
        }

        String normalizedSql = normalizeSql(sql);
        Matcher showIndexMatcher = SHOW_INDEX_PATTERN.matcher(normalizedSql);
        if (showIndexMatcher.matches()) {
            dbManager.showIndex(showIndexMatcher.group(1));
            return null;
        }

        // 使用 JSQLParser 把 SQL 文本解析为 Statement 对象
        JSqlParser parser = new CCJSqlParserManager();
        Statement stmt = null;
        try {
            stmt = parser.parse(new StringReader(sql));
        } catch (JSQLParserException e) {
            throw new DBException(ExceptionTypes.InvalidSQL(sql, e.getMessage()));
        }

        LogicalOperator operator = null;

        // ---------- DML / 查询：生成逻辑算子树 ----------
        if (stmt instanceof Select selectStmt) {
            operator = handleSelect(dbManager, selectStmt);
        } else if (stmt instanceof Insert insertStmt) {
            operator = handleInsert(dbManager, insertStmt);
        } else if (stmt instanceof Update updateStmt) {
            operator = handleUpdate(dbManager, updateStmt);
        } else if (stmt instanceof Delete deleteStmt) {
            operator = handleDelete(dbManager, deleteStmt);
        } else if (stmt instanceof Commit) {
            dbManager.commitTransaction();
            return null;
        }

        // ---------- DDL / 元数据命令：直接执行，不生成逻辑树 ----------
        else if (stmt instanceof CreateTable createTableStmt) {
            CreateTableExecutor createTable = new CreateTableExecutor(createTableStmt, dbManager, sql);
            createTable.execute();
            return null;
        } else if (stmt instanceof CreateIndex createIndexStmt) {
            CreateIndexExecutor createIndexExecutor = new CreateIndexExecutor(createIndexStmt, dbManager);
            createIndexExecutor.execute();
            return null;
        } else if (stmt instanceof ExplainStatement explainStatement) {
            ExplainExecutor explainExecutor = new ExplainExecutor(explainStatement, dbManager);
            explainExecutor.execute();
            return null;
        } else if (stmt instanceof ShowStatement showStatement) {
            ShowDatabaseExecutor showDatabaseExecutor = new ShowDatabaseExecutor(showStatement, dbManager);
            showDatabaseExecutor.execute();
            return null;
        } else if (stmt instanceof ShowTablesStatement) {
            dbManager.showTables();
            return null;
        } else if (stmt instanceof Drop dropStatement) {
            if (dropStatement.getType().equalsIgnoreCase("INDEX")) {
                DropIndexExecutor dropIndexExecutor = new DropIndexExecutor(dropStatement, dbManager);
                dropIndexExecutor.execute();
            } else {
                DropTableExecutor dropTableExecutor = new DropTableExecutor(dropStatement, dbManager);
                dropTableExecutor.execute();
            }
            return null;
        } else if (stmt instanceof Alter alterStmt) {
            AlterTableExecutor alterTableExecutor = new AlterTableExecutor(alterStmt, dbManager);
            alterTableExecutor.execute();
            return null;
        } else if (stmt instanceof DescribeStatement descStatement) {
            DescribeTableExecutor descExecutor = new DescribeTableExecutor(descStatement, dbManager);
            descExecutor.execute();
            return null;
        } else {
            throw new DBException(ExceptionTypes.UnsupportedCommand((stmt.toString())));
        }
        return operator;
    }

    /**
     * 为 SELECT 语句构建逻辑计划树。
     * 
     * 可以这样说：为什么 Filter 在 Join 之后
     * WHERE 条件作用在 FROM+JOIN 得到的宽表上；Join 先产生多表列，Filter 再按谓词删行。
     * 若 WHERE 是 col = 常量 且 col 有索引，IndexScanOptimizer 会把
     * Filter→TableScan 替换为 LogicalIndexScanOperator（逻辑层索引扫描）。
     */
    public static LogicalOperator handleSelect(DBManager dbManager, Select selectStmt) throws DBException {
        PlainSelect plainSelect = selectStmt.getPlainSelect();
        if (plainSelect.getFromItem() == null) {
            throw new DBException(ExceptionTypes.UnsupportedCommand((plainSelect.toString())));
        }

        // 叶节点：扫描 FROM 子句中的第一张表
        LogicalOperator root = new LogicalTableScanOperator(plainSelect.getFromItem().toString(), dbManager);

        // 左深 Join 树：每遇到一个 JOIN，用新的 Join 节点包住「左子树 + 右表 Scan」
        int depth = 0;
        if (plainSelect.getJoins() != null) {
            for (Join join : plainSelect.getJoins()) {
                root = new LogicalJoinOperator(
                        root,
                        new LogicalTableScanOperator(join.getRightItem().toString(), dbManager),
                        join.getOnExpressions(),
                        depth);
                depth += 1;
            }
        }

        // WHERE 非空时才插入 Filter；无 WHERE 的 SELECT 不会有 Filter 节点（答辩常考点）
        if (plainSelect.getWhere() != null) {
            root = new LogicalFilterOperator(root, plainSelect.getWhere());
            // 尝试把「等值谓词 + 有索引的列」优化为 IndexScan（Task 3）
            root = IndexScanOptimizer.tryOptimizeFilterScan(root, dbManager);
        }

        // 收集 GROUP BY 列
        List<Expression> groupByExprs = List.of();
        if (plainSelect.getGroupBy() != null
                && plainSelect.getGroupBy().getGroupByExpressionList() != null) {
            groupByExprs = plainSelect.getGroupBy().getGroupByExpressionList();
        }

        boolean hasGroupBy = !groupByExprs.isEmpty();
        boolean hasAggregateFunction = false;
        for (SelectItem<?> item : plainSelect.getSelectItems()) {
            if (item.getExpression() instanceof Function) {
                hasAggregateFunction = true;
                break;
            }
        }

        // 有分组或聚合函数 → Aggregate；否则 → Project（列裁剪）
        if (hasGroupBy || hasAggregateFunction) {
            root = new LogicalAggregateOperator(root, plainSelect.getSelectItems(), groupByExprs);
        } else {
            root = new LogicalProjectOperator(root, plainSelect.getSelectItems());
        }

        // ORDER BY 最外层包裹 Sort
        if (plainSelect.getOrderByElements() != null && !plainSelect.getOrderByElements().isEmpty()) {
            root = new LogicalSortOperator(root, plainSelect.getOrderByElements());
        }
        return root;
    }

    /** INSERT 逻辑计划：单节点 LogicalInsertOperator，无子 Scan */
    private static LogicalOperator handleInsert(DBManager dbManager, Insert insertStmt) {
        return new LogicalInsertOperator(insertStmt.getTable().getName(), insertStmt.getColumns(),
                insertStmt.getValues());
    }

    /**
     * DELETE 逻辑计划：TableScan 全表 + LogicalDeleteOperator。
     * WHERE 在物理 DeleteOperator 中过滤。
     */
    private static LogicalOperator handleDelete(DBManager dbManager, Delete deleteStmt) throws DBException {
        LogicalOperator root = new LogicalTableScanOperator(deleteStmt.getTable().getName(), dbManager);
        return new LogicalDeleteOperator(root, deleteStmt.getTable().getName(), deleteStmt.getWhere());
    }

    /**
     * UPDATE 逻辑计划：TableScan 全表 + LogicalUpdateOperator。
     * WHERE 在 PhysicalPlanner 侧由 UpdateOperator 配合 Filter 处理。
     */
    private static LogicalOperator handleUpdate(DBManager dbManager, Update updateStmt) throws DBException {
        LogicalOperator root = new LogicalTableScanOperator(updateStmt.getTable().getName(), dbManager);
        return new LogicalUpdateOperator(root, updateStmt.getTable().getName(), updateStmt.getUpdateSets(),
                updateStmt.getWhere());
    }

    /** 去掉首尾空白和末尾分号，便于正则匹配 */
    private static String normalizeSql(String sql) {
        String normalizedSql = sql == null ? "" : sql.trim();
        while (normalizedSql.endsWith(";")) {
            normalizedSql = normalizedSql.substring(0, normalizedSql.length() - 1).trim();
        }
        return normalizedSql;
    }

    /**
     * 处理 BEGIN / ROLLBACK / SAVEPOINT 等事务命令（Task 4）。
     * @return true 表示 SQL 已被消费，调用方应 return null
     */
    private static boolean handleManualTransactionCommand(DBManager dbManager, String sql) throws DBException {
        String normalizedSql = normalizeSql(sql);
        if (BEGIN_PATTERN.matcher(normalizedSql).matches() || START_TRANSACTION_PATTERN.matcher(normalizedSql).matches()) {
            dbManager.beginTransaction();
            return true;
        }
        if (ROLLBACK_TO_SAVEPOINT_PATTERN.matcher(normalizedSql).matches()) {
            dbManager.rollbackToSavepoint(ROLLBACK_TO_SAVEPOINT_PATTERN.matcher(normalizedSql).replaceAll("$1"));
            return true;
        }
        if (ROLLBACK_PATTERN.matcher(normalizedSql).matches()) {
            dbManager.rollbackTransaction();
            return true;
        }
        var savepointMatcher = SAVEPOINT_PATTERN.matcher(normalizedSql);
        if (savepointMatcher.matches()) {
            dbManager.createSavepoint(savepointMatcher.group(1));
            return true;
        }
        var releaseMatcher = RELEASE_SAVEPOINT_PATTERN.matcher(normalizedSql);
        if (releaseMatcher.matches()) {
            dbManager.releaseSavepoint(releaseMatcher.group(1));
            return true;
        }
        return false;
    }
}
