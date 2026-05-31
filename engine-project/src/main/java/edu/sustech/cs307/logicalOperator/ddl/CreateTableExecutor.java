package edu.sustech.cs307.logicalOperator.ddl;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.meta.ColumnMeta;
import edu.sustech.cs307.system.DBManager;
import edu.sustech.cs307.value.Value;
import edu.sustech.cs307.value.ValueType;
import net.sf.jsqlparser.statement.create.table.CreateTable;
import net.sf.jsqlparser.statement.create.table.ColDataType;
import org.pmw.tinylog.Logger;

import java.util.ArrayList;

/**
 * {@code CREATE TABLE} 语句执行器。
 * <p>
 * <b>对应 SQL</b>：
 * <pre>
 * CREATE TABLE 表名 (
 *   列名 CHAR | INT | FLOAT,
 *   ...
 * );
 * </pre>
 * 仅支持 {@code CHAR}、{@code INT}、{@code FLOAT} 三种列类型；列名长度 1～10。
 * <p>
 * <b>在 LogicalPlanner 中的位置</b>：
 * {@code resolveAndPlan} 解析到 {@link CreateTable} 后构造本 Executor 并 {@code execute()}，
 * 不返回 {@code LogicalOperator}，不经 {@code PhysicalPlanner}。
 * <p>
 * <b>元数据与磁盘变更</b>：
 * <ol>
 *   <li>将每列解析为 {@link ColumnMeta}（表名、列名、{@link ValueType}、定长字节数、行内 offset）；</li>
 *   <li>调用 {@link DBManager#createTable(String, ArrayList)}：
 *     <ul>
 *       <li>在元数据/catalog 中注册新 {@code TableMeta}；</li>
 *       <li>在磁盘上创建对应的数据文件（空表，含页头结构）；</li>
 *     </ul>
 *   </li>
 * </ol>
 * 不创建索引；索引需单独 {@code CREATE INDEX}。
 *
 * @see DropTableExecutor
 * @see AlterTableExecutor
 */
public class CreateTableExecutor implements DMLExecutor {
    // Logger Logger = LoggerFactory.getLogger(CreateTableExecutor.class); //
    // Removed SLF4j LoggerFactory

    /** JSQLParser 解析后的 CREATE TABLE 语句 AST。 */
    private final CreateTable createTableStmt;
    /** 数据库管理器，负责元数据与存储层创建表。 */
    private final DBManager dbManager;
    /** 原始 SQL 字符串，用于错误信息。 */
    private final String sql;

    public CreateTableExecutor(CreateTable createTable, DBManager dbManager, String sql) {
        this.createTableStmt = createTable;
        this.dbManager = dbManager;
        this.sql = sql;
    }

    @Override
    public void execute() throws DBException {
        String table = createTableStmt.getTable().getName();
        ArrayList<ColumnMeta> colMapping = new ArrayList<>();
        int offset = 0;
        if (null == createTableStmt.getColumnDefinitions()) {
            throw new DBException(ExceptionTypes.TableHasNoColumn(table));
        }
        for (var col : createTableStmt.getColumnDefinitions()) {
            // transform the column definition to ColumnMeta
            // we only accept the char, int, float type
            String colName = col.getColumnName();
            if (colName.isEmpty() || colName.length() > 10) {
                throw new DBException(
                        ExceptionTypes.InvalidSQL(sql, String.format("INVALID COLUMN NAME = %s", colName)));
            }
            ColDataType colType = col.getColDataType();
            if (colType.getDataType().equalsIgnoreCase("char")) {
                colMapping.add(new ColumnMeta(table, colName, ValueType.CHAR, Value.CHAR_SIZE, offset));
                offset += Value.CHAR_SIZE;
            } else if (colType.getDataType().equalsIgnoreCase("int")) {
                colMapping.add(new ColumnMeta(table, colName, ValueType.INTEGER, Value.INT_SIZE, offset));
                offset += Value.INT_SIZE;
            } else if (colType.getDataType().equalsIgnoreCase("float")) {
                colMapping.add(new ColumnMeta(table, colName, ValueType.FLOAT, Value.FLOAT_SIZE, offset));
                offset += Value.FLOAT_SIZE;
            } else {
                throw new DBException(ExceptionTypes.UnsupportedCommand(String.format("CREATE TABLE %s", table)));
            }
        }
        dbManager.createTable(table, colMapping);
        Logger.info("Successfully created table: {}", table); // Modified to Tinylog format
    }

}
