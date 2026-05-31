package edu.sustech.cs307.logicalOperator.ddl;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.system.DBManager;
import edu.sustech.cs307.value.ValueType;
import net.sf.jsqlparser.statement.alter.Alter;
import net.sf.jsqlparser.statement.alter.AlterExpression;
import net.sf.jsqlparser.statement.alter.AlterOperation;
import net.sf.jsqlparser.statement.create.table.ColDataType;
import org.pmw.tinylog.Logger;

/**
 * {@code ALTER TABLE} 语句执行器，支持加列与删列。
 * <p>
 * <b>对应 SQL</b>：
 * <pre>
 * ALTER TABLE 表名 ADD COLUMN 列名 INT | FLOAT | CHAR | ...;
 * ALTER TABLE 表名 DROP COLUMN 列名;
 * </pre>
 * 其他 ALTER 操作（RENAME、MODIFY 等）暂不支持。
 * <p>
 * <b>在 LogicalPlanner 中的位置</b>：
 * 解析 {@link Alter} 后直接 {@code execute()}，不构建逻辑计划。
 * <p>
 * <b>元数据与磁盘变更</b>：
 * <ul>
 *   <li><b>ADD COLUMN</b> — {@link DBManager#addColumn(String, String, ValueType)}：
 *     扩展 {@code TableMeta} 列定义与行长度；已有数据行对新列填默认值/空值；
 *     可能触发数据页 rewrite 以容纳更宽元组。</li>
 *   <li><b>DROP COLUMN</b> — {@link DBManager#dropColumn(String, String)}：
 *     从元数据移除列并重算 offset；重写或标记表中各行以删除该列存储。</li>
 * </ul>
 * 表上已有索引若涉及被删列，行为由 {@code DBManager} 层定义（答辩时可结合实现说明）。
 *
 * @see CreateTableExecutor
 */
public class AlterTableExecutor implements DMLExecutor {
    private final Alter alterStmt;
    private final DBManager dbManager;

    public AlterTableExecutor(Alter alterStmt, DBManager dbManager) {
        this.alterStmt = alterStmt;
        this.dbManager = dbManager;
    }

    @Override
    public void execute() throws DBException {
        String tableName = alterStmt.getTable().getName();
        for (AlterExpression alterExpression : alterStmt.getAlterExpressions()) {
            AlterOperation operation = alterExpression.getOperation();
            if (operation == AlterOperation.ADD) {
                if (alterExpression.getColDataTypeList() == null || alterExpression.getColDataTypeList().isEmpty()) {
                    throw new DBException(ExceptionTypes.UnsupportedCommand("ADD COLUMN requires a column definition"));
                }
                var columnDefinition = alterExpression.getColDataTypeList().get(0);
                String columnName = columnDefinition.getColumnName();
                ColDataType colDataType = columnDefinition.getColDataType();
                dbManager.addColumn(tableName, columnName, parseType(colDataType));
                Logger.info("Successfully added column {} to table {}", columnName, tableName);
            } else if (operation == AlterOperation.DROP) {
                String columnName = alterExpression.getColumnName();
                dbManager.dropColumn(tableName, columnName);
                Logger.info("Successfully dropped column {} from table {}", columnName, tableName);
            } else {
                throw new DBException(ExceptionTypes.UnsupportedCommand("Unsupported ALTER operation: " + operation));
            }
        }
    }

    /**
     * 将 SQL 列类型字符串映射为引擎 {@link ValueType}。
     *
     * @param colDataType JSQLParser 列类型
     * @return CHAR / INTEGER / FLOAT
     * @throws DBException 不支持的类型名
     */
    private ValueType parseType(ColDataType colDataType) throws DBException {
        String type = colDataType.getDataType();
        if (type.equalsIgnoreCase("int") || type.equalsIgnoreCase("integer")) {
            return ValueType.INTEGER;
        }
        if (type.equalsIgnoreCase("float") || type.equalsIgnoreCase("double")) {
            return ValueType.FLOAT;
        }
        if (type.equalsIgnoreCase("char") || type.equalsIgnoreCase("varchar")) {
            return ValueType.CHAR;
        }
        throw new DBException(ExceptionTypes.UnsupportedCommand("Unsupported column type: " + type));
    }
}
