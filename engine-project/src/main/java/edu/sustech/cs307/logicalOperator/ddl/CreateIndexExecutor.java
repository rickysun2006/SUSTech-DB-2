package edu.sustech.cs307.logicalOperator.ddl;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.system.DBManager;
import net.sf.jsqlparser.statement.create.index.CreateIndex;
import org.pmw.tinylog.Logger;

import java.util.List;

/**
 * {@code CREATE INDEX} 语句执行器。
 * <p>
 * <b>对应 SQL</b>：
 * <pre>
 * CREATE INDEX 索引名 ON 表名 (列名);
 * </pre>
 * 当前仅支持<b>单列</b> B+ 树索引。
 * <p>
 * <b>在 LogicalPlanner 中的位置</b>：
 * 解析 {@link CreateIndex} 后直接执行，不经逻辑/物理算子 pipeline。
 * <p>
 * <b>元数据与磁盘变更</b>：
 * 调用 {@link DBManager#createIndex(String, String, String)}：
 * <ol>
 *   <li>在 {@code TableMeta} 中注册 {@code IndexMeta}（索引名、表名、列名）；</li>
 *   <li>扫描表中已有数据，构建 B+ 树索引文件并持久化到磁盘；</li>
 *   <li>后续 {@code IndexScanOptimizer} 可据此将 Filter+Scan 优化为索引扫描。</li>
 * </ol>
 * 不修改表数据页 layout，仅增索引结构与元数据。
 *
 * @see DropIndexExecutor
 * @see edu.sustech.cs307.optimizer.IndexScanOptimizer
 */
public class CreateIndexExecutor implements DMLExecutor {
    private final CreateIndex createIndexStmt;
    private final DBManager dbManager;

    public CreateIndexExecutor(CreateIndex createIndexStmt, DBManager dbManager) {
        this.createIndexStmt = createIndexStmt;
        this.dbManager = dbManager;
    }

    @Override
    public void execute() throws DBException {
        String indexName = createIndexStmt.getIndex().getName();
        String tableName = createIndexStmt.getTable().getName();
        List<String> columns = createIndexStmt.getIndex().getColumnsNames();
        if (columns == null || columns.isEmpty()) {
            throw new DBException(ExceptionTypes.InvalidSQL(createIndexStmt.toString(), "Index requires a column"));
        }
        if (columns.size() != 1) {
            throw new DBException(ExceptionTypes.UnsupportedCommand("Only single-column indexes are supported"));
        }
        dbManager.createIndex(indexName, tableName, columns.get(0));
        Logger.info("Successfully created index: {} on {}({})", indexName, tableName, columns.get(0));
    }
}
