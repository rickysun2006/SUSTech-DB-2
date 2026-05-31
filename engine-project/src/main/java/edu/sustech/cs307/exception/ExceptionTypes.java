package edu.sustech.cs307.exception;
import edu.sustech.cs307.value.ValueType;
import net.sf.jsqlparser.expression.Expression;

/**
 * 异常类型枚举（ExceptionTypes）：引擎所有可预期错误的分类与消息工厂。
 * <p>
 * 采用枚举单例 + 可变 {@code error_result} 字段的模式：
 * 每个静态工厂方法先调用 {@link #SetErrorResult} 设置本次具体的错误描述，
 * 再返回对应的枚举常量，由 {@link DBException} 构造器拼接最终异常消息。
 * </p>
 *
 * <h3>错误分类（答辩要点）</h3>
 * <ul>
 *   <li><b>类型系统</b>：{@link #WRONG_COMPARISON_TYPE}、{@link #UNSUPPORTED_VALUE_TYPE}、
 *       {@link #UNSUPPORTED_EXPRESSION}</li>
 *   <li><b>Catalog / 元数据</b>：{@link #TABLE_ALREADY_EXIST}、{@link #TABLE_DOES_NOT_EXIST}、
 *       {@link #COLUMN_ALREADY_EXIST}、{@link #COLUMN_DOES_NOT_EXIST}、
 *       {@link #UNABLE_LOAD_METADATA}、{@link #UNABLE_SAVE_METADATA}</li>
 *   <li><b>索引</b>：{@link #INDEX_ALREADY_EXIST}、{@link #INDEX_DOES_NOT_EXIST}</li>
 *   <li><b>DML 校验</b>：{@link #INSERT_COLUMN_SIZE_NOT_MATCH} 等 INSERT 相关错误</li>
 *   <li><b>事务</b>：{@link #TRANSACTION_REQUIRED}、{@link #SAVEPOINT_DOES_NOT_EXIST} 等</li>
 *   <li><b>元组访问</b>：{@link #GET_VALUE_FROM_TEMP_TUPLE}（TempTuple 不支持按列名访问）</li>
 * </ul>
 *
 * <h3>工厂方法模式</h3>
 * <p>
 * 每个 {@code static ExceptionTypes XxxError(...)} 方法负责：
 * ① 格式化人类可读的错误描述 → ② {@code SetErrorResult} → ③ 返回枚举常量。
 * 调用方写法：{@code throw new DBException(ExceptionTypes.TableDoesNotExist("emp"));}
 * </p>
 *
 * @see DBException 统一异常包装类
 */
public enum ExceptionTypes {
    /** 比较两侧 Value 的 type 不一致。 */
    WRONG_COMPARISON_TYPE,
    /** I/O 读写错误。 */
    BAD_IO_TYPE,
    /** SQL 语法或语义无效。 */
    INVALID_SQL,
    /** 不支持的 SQL 命令类型。 */
    UNSUPPORTED_COMMAND_TYPE,
    /** 不支持的运算符。 */
    UNSUPPORTED_OPERATOR_TYPE,
    /** 不支持的数据类型。 */
    UNSUPPORTED_VALUE_TYPE,
    /** 不支持的表达式（含 IN/EXISTS 以外的复杂表达式）。 */
    UNSUPPORTED_EXPRESSION,
    /** 元数据 JSON 加载失败。 */
    UNABLE_LOAD_METADATA,
    /** 元数据 JSON 保存失败。 */
    UNABLE_SAVE_METADATA,
    /** CREATE TABLE 时表名已存在。 */
    TABLE_ALREADY_EXIST,
    /** 引用了不存在的表。 */
    TABLE_DOES_NOT_EXIST,
    /** ADD COLUMN 时列名已存在。 */
    COLUMN_ALREADY_EXIST,
    /** 引用了不存在的列。 */
    COLUMN_DOES_NOT_EXIST,
    /** CREATE TABLE 未指定任何列。 */
    TABLE_HAS_NO_COLUMN,
    /** 表记录宽度不合法。 */
    INVALID_TABLE_WIDTH,
    /** INSERT 列数与 VALUES 数量不匹配。 */
    INSERT_COLUMN_SIZE_NOT_MATCH,
    /** INSERT 列名不匹配。 */
    INSERT_COLUMN_NAME_NOT_MATCH,
    /** INSERT 列类型不匹配。 */
    INSERT_COLUMN_TYPE_NOT_MATCH,
    /** 尝试对 TempTuple 按列名 getValue。 */
    GET_VALUE_FROM_TEMP_TUPLE,
    /** 不支持的操作。 */
    NOT_SUPPORTED_OPERATION,
    /** 需要活跃事务但未开启。 */
    TRANSACTION_REQUIRED,
    /** 重复 BEGIN TRANSACTION。 */
    TRANSACTION_ALREADY_ACTIVE,
    /** ROLLBACK TO 不存在的 savepoint。 */
    SAVEPOINT_DOES_NOT_EXIST,
    /** CREATE INDEX 时索引名已存在。 */
    INDEX_ALREADY_EXIST,
    /** DROP INDEX 时索引不存在。 */
    INDEX_DOES_NOT_EXIST
    ;

    /** 本次异常的具体描述文本（由工厂方法设置）。 */
    private String error_result;

    /** 设置本次异常的详细描述。 */
    public void SetErrorResult(String error_result) {
        this.error_result = error_result;
    }

    /** @return 本次异常的详细描述文本 */
    public String GetErrorResult() {
        return error_result;
    }

    /** 构造类型不匹配比较错误。 */
    static public ExceptionTypes WrongComparisonError(ValueType left, ValueType right) {
        WRONG_COMPARISON_TYPE.SetErrorResult(
                String.format("The type of value not match, left is %s, right is %s", left, right));
        return WRONG_COMPARISON_TYPE;
    }

    /** 构造 I/O 错误。 */
    static public ExceptionTypes BadIOError(String IOExceptionMessage) {
        BAD_IO_TYPE.SetErrorResult(
                String.format(
                        "I/O is error, please check the message from system.\n Message:%s", IOExceptionMessage));
        return BAD_IO_TYPE;
    }

    /** 构造 SQL 无效错误。 */
    static public ExceptionTypes InvalidSQL(String sql, String reason) {
        INVALID_SQL.SetErrorResult(
                String.format("Invalid SQL: %s, the reason is: %s", sql, reason));
        return INVALID_SQL;
    }

    /** 构造不支持的命令类型错误。 */
    static public ExceptionTypes UnsupportedCommand(String type) {
        UNSUPPORTED_COMMAND_TYPE.SetErrorResult(
                String.format("Unsupported command type: %s", type));
        return UNSUPPORTED_COMMAND_TYPE;
    }

    /** 构造元数据加载失败错误。 */
    static public ExceptionTypes UnableLoadMetadata(String reason) {
        UNABLE_LOAD_METADATA.SetErrorResult(
                String.format("Unable to load metadata, the reason is: %s", reason));
        return UNABLE_LOAD_METADATA;
    }

    /** 构造元数据保存失败错误。 */
    static public ExceptionTypes UnableSaveMetadata(String reason) {
        UNABLE_SAVE_METADATA.SetErrorResult(
                String.format("Unable to save metadata, the reason is: %s", reason));
        return UNABLE_SAVE_METADATA;
    }

    /** 构造表已存在错误。 */
    static public ExceptionTypes TableAlreadyExist(String tableName) {
        TABLE_ALREADY_EXIST.SetErrorResult(
                String.format("Table is already exist: %s", tableName));
        return TABLE_ALREADY_EXIST;
    }

    /** 构造表不存在错误。 */
    static public ExceptionTypes TableDoesNotExist(String tableName) {
        TABLE_DOES_NOT_EXIST.SetErrorResult(
                String.format("Table does not exist: %s", tableName));
        return TABLE_DOES_NOT_EXIST;
    }

    /** 构造列已存在错误。 */
    static public ExceptionTypes ColumnAlreadyExist(String columnName) {
        COLUMN_ALREADY_EXIST.SetErrorResult(
                String.format("Column is already exist: %s", columnName));
        return COLUMN_ALREADY_EXIST;
    }

    /** 构造列不存在错误。 */
    static public ExceptionTypes ColumnDoesNotExist(String columnName) {
        COLUMN_DOES_NOT_EXIST.SetErrorResult(
                String.format("Column does not exist: %s", columnName));
        return COLUMN_DOES_NOT_EXIST;
    }

    /** 构造表无列错误。 */
    static public ExceptionTypes TableHasNoColumn(String tableName) {
        TABLE_HAS_NO_COLUMN.SetErrorResult(
                String.format("Table has no column: %s", tableName));
        return TABLE_HAS_NO_COLUMN;
    }

    /** 构造表宽度无效错误。 */
    static public ExceptionTypes InvalidTableWidth(int width) {
        INVALID_TABLE_WIDTH.SetErrorResult(
                String.format("Invalid table width: %d", width));
        return INVALID_TABLE_WIDTH;
    }

    /** 构造不支持的运算符错误。 */
    static public ExceptionTypes UnsupportedOperator(String operatorType) {
        UNSUPPORTED_OPERATOR_TYPE.SetErrorResult(
                String.format("Unsupported operator type: %s", operatorType));
        return UNSUPPORTED_OPERATOR_TYPE;
    }

    /** 构造 INSERT 列数不匹配错误。 */
    static public ExceptionTypes InsertColumnSizeMismatch() {
        INSERT_COLUMN_SIZE_NOT_MATCH.SetErrorResult(
                String.format("Insert column size not match"));
        return INSERT_COLUMN_SIZE_NOT_MATCH;
    }

    /** 构造 INSERT 列名不匹配错误。 */
    static public ExceptionTypes InsertColumnNameMismatch() {
        INSERT_COLUMN_NAME_NOT_MATCH.SetErrorResult(
                String.format("Insert column name not match"));
        return INSERT_COLUMN_NAME_NOT_MATCH;
    }

    /** 构造 INSERT 列类型不匹配错误。 */
    static public ExceptionTypes InsertColumnTypeMismatch() {
        INSERT_COLUMN_TYPE_NOT_MATCH.SetErrorResult(
                String.format("Insert column type not match"));
        return INSERT_COLUMN_TYPE_NOT_MATCH;
    }

    /** 构造不支持的数据类型错误。 */
    static public ExceptionTypes UnsupportedValueType(ValueType valueType) {
        UNSUPPORTED_VALUE_TYPE.SetErrorResult(
                String.format("Unsupported value type: %s", valueType));
        return UNSUPPORTED_VALUE_TYPE;
    }

    /** 构造 TempTuple 按列名访问错误。 */
    static public ExceptionTypes GetValueFromTempTuple() {
        GET_VALUE_FROM_TEMP_TUPLE.SetErrorResult(
                String.format("Get value from temp tuple"));
        return GET_VALUE_FROM_TEMP_TUPLE;
    }

    /** 构造不支持的表达式错误。 */
    static public ExceptionTypes UnsupportedExpression(Expression expression) {
        UNSUPPORTED_EXPRESSION.SetErrorResult(
                String.format("Unsupported expression: %s", expression));
        return UNSUPPORTED_EXPRESSION;
    }

    /** 构造不支持的操作错误。 */
    static public ExceptionTypes NotSupportedOperation(Expression expression) {
        NOT_SUPPORTED_OPERATION.SetErrorResult(
                String.format("Unsupported operation: %s", expression)
        );
        return NOT_SUPPORTED_OPERATION;
    }

    /** 构造需要事务但未开启的错误。 */
    static public ExceptionTypes TransactionRequired() {
        TRANSACTION_REQUIRED.SetErrorResult("TRANSACTION_REQUIRED: Savepoint commands require an active transaction");
        return TRANSACTION_REQUIRED;
    }

    /** 构造重复开启事务的错误。 */
    static public ExceptionTypes TransactionAlreadyActive() {
        TRANSACTION_ALREADY_ACTIVE.SetErrorResult("TRANSACTION_ALREADY_ACTIVE: A transaction is already active");
        return TRANSACTION_ALREADY_ACTIVE;
    }

    /** 构造 savepoint 不存在的错误。 */
    static public ExceptionTypes SavepointDoesNotExist(String savepointName) {
        SAVEPOINT_DOES_NOT_EXIST.SetErrorResult(
                String.format("SAVEPOINT_DOES_NOT_EXIST: Savepoint %s does not exist", savepointName));
        return SAVEPOINT_DOES_NOT_EXIST;
    }

    /** 构造索引已存在错误。 */
    static public ExceptionTypes IndexAlreadyExist(String indexName) {
        INDEX_ALREADY_EXIST.SetErrorResult(
                String.format("Index already exists: %s", indexName));
        return INDEX_ALREADY_EXIST;
    }

    /** 构造索引不存在错误。 */
    static public ExceptionTypes IndexDoesNotExist(String indexName) {
        INDEX_DOES_NOT_EXIST.SetErrorResult(
                String.format("Index does not exist: %s", indexName));
        return INDEX_DOES_NOT_EXIST;
    }
}
