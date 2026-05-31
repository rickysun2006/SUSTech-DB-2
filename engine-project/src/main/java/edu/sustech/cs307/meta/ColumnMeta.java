package edu.sustech.cs307.meta;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import edu.sustech.cs307.value.*;

/**
 * 列级元数据（ColumnMeta）：描述表中一列的名称、数据类型及在定长记录中的物理布局。
 * <p>
 * 是连接 Catalog（逻辑 Schema）与存储层（物理 Record 字节块）的关键桥梁。
 * {@link edu.sustech.cs307.tuple.TableTuple} 通过本类的 {@code offset} 和 {@code len}
 * 从 {@link edu.sustech.cs307.record.Record} 中精确切片并解码为 {@link Value}。
 * </p>
 *
 * <h3>物理布局字段（答辩要点）</h3>
 * <table>
 *   <tr><th>字段</th><th>含义</th><th>示例</th></tr>
 *   <tr><td>{@code offset}</td><td>该列在记录字节块中的起始字节偏移</td><td>第 2 列 INTEGER：offset=8</td></tr>
 *   <tr><td>{@code len}</td><td>该列占用的字节长度</td><td>INTEGER/FLOAT=8, CHAR=64</td></tr>
 *   <tr><td>{@code type}</td><td>逻辑数据类型</td><td>{@link ValueType#INTEGER} 等</td></tr>
 *   <tr><td>{@code name}</td><td>列名</td><td>"id", "name", "salary"</td></tr>
 *   <tr><td>{@code tableName}</td><td>所属表名</td><td>用于 TabCol 标识</td></tr>
 * </table>
 *
 * <p>
 * 本类通过 Jackson {@code @JsonProperty} 注解参与 {@code meta_data.json} 的序列化/反序列化，
 * 保证引擎重启后列布局信息不丢失。
 * </p>
 *
 * @see TableMeta  所属表的元数据容器
 * @see ValueType  列的逻辑类型枚举
 * @see edu.sustech.cs307.tuple.TableTuple  字节 → Value 解码
 */
public class ColumnMeta {

    /** 列名，在表内唯一。 */
    @JsonProperty("name")
    public String name;

    /** 列的逻辑数据类型（INTEGER / FLOAT / CHAR）。 */
    @JsonProperty("type")
    public ValueType type;

    /** 该列在定长记录中占用的字节长度。 */
    @JsonProperty("len")
    public int len;

    /** 该列在定长记录中的起始字节偏移（从 0 开始累加）。 */
    @JsonProperty("offset")
    public int offset;

    /** 该列所属的表名。 */
    @JsonProperty("tableName")
    public String tableName;

    /**
     * Jackson 反序列化 / 手动构造列元数据。
     *
     * @param tableName 所属表名
     * @param name      列名
     * @param type      数据类型
     * @param len       字节长度
     * @param offset    字节偏移
     */
    @JsonCreator
    public ColumnMeta(@JsonProperty("tableName") String tableName,
                      @JsonProperty("name") String name,
                      @JsonProperty("type") ValueType type,
                      @JsonProperty("len") int len,
                      @JsonProperty("offset") int offset) {
        this.tableName = tableName;
        this.name = name;
        this.type = type;
        this.len = len;
        this.offset = offset;
    }

    /** @return 列在记录中的字节长度 */
    public int getLen() {
        return len;
    }

    /** @return 列在记录中的起始字节偏移 */
    public int getOffset() {
        return offset;
    }
}
