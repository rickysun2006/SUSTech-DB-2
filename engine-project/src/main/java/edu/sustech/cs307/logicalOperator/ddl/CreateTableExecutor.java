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
 * CREATE TABLE 语句执行器。
 * 
 * 对应 SQL：
 * 
 * CREATE TABLE 表名 (
 *   列名 CHAR | INT | FLOAT,
 *   ...
 * );
 * 
 * 仅支持 CHAR、INT、FLOAT 三种列类型；列名长度 1～10。
 * 
 * 在 LogicalPlanner 中的位置：
 * resolveAndPlan 解析到 CreateTable 后构造本 Executor 并 execute()，
 * 不返回 LogicalOperator，不经 PhysicalPlanner。
 * 
 * 元数据与磁盘变更：
 * 
 *   将每列解析为 ColumnMeta（表名、列名、ValueType、定长字节数、行内 offset）；
 *   调用 ArrayList)：
 *     
 *       在元数据/catalog 中注册新 TableMeta；
 *       在磁盘上创建对应的数据文件（空表，含页头结构）；
 *     
 *   
 * 
 * 不创建索引；索引需单独 CREATE INDEX。
 * * 相关：DropTableExecutor（* @see AlterTableExecutor）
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
