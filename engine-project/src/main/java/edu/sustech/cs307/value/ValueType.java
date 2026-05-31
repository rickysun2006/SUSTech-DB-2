package edu.sustech.cs307.value;

/**
 * 逻辑数据类型枚举（ValueType）：定义引擎支持的 SQL 标量类型。
 * <p>
 * 是类型系统的标签（Tag），与 {@link Value#value} 中实际存储的 Java 对象类型一一对应。
 * 在 Catalog（{@link edu.sustech.cs307.meta.ColumnMeta#type}）、
 * 表达式求值、比较运算、字节序列化等各层广泛使用。
 * </p>
 *
 * <h3>类型映射（答辩要点）</h3>
 * <table>
 *   <tr><th>枚举值</th><th>SQL 类型</th><th>Java 载体</th><th>存储大小</th></tr>
 *   <tr><td>{@link #CHAR}</td><td>CHAR / VARCHAR</td><td>String</td><td>64 字节</td></tr>
 *   <tr><td>{@link #INTEGER}</td><td>INT / BIGINT</td><td>Long</td><td>8 字节</td></tr>
 *   <tr><td>{@link #FLOAT}</td><td>FLOAT / DOUBLE</td><td>Double</td><td>8 字节</td></tr>
 *   <tr><td>{@link #UNKNOWN}</td><td>未识别</td><td>—</td><td>—</td></tr>
 * </table>
 *
 * <p>
 * {@link ValueComparer} 要求比较两侧 type 一致，否则抛出类型不匹配异常，
 * 这体现了引擎的强类型检查策略。
 * </p>
 *
 * @see Value  值的运行时载体
 * @see edu.sustech.cs307.meta.ColumnMeta  列的类型声明
 */
public enum ValueType {
    /** 定长/变长字符串类型。 */
    CHAR,
    /** 64 位整数类型。 */
    INTEGER,
    /** 64 位浮点数类型（IEEE 754 double）。 */
    FLOAT,
    /** 未知或未初始化的类型。 */
    UNKNOWN;

    /**
     * 返回 SQL 风格的类型名称字符串（用于错误消息和 EXPLAIN 输出）。
     *
     * @return "char" / "int" / "float" / "unknown"
     */
    @Override
    public String toString() {
        return switch (this) {
            case CHAR -> "char";
            case INTEGER -> "int";
            case FLOAT -> "float";
            case UNKNOWN -> "unknown";
        };
    }
}
