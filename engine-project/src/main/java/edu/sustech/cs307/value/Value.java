package edu.sustech.cs307.value;

import java.nio.ByteBuffer;

/**
 * 统一值类型（Value）：引擎类型系统的核心载体，表示 SQL 中的一个标量值。
 * <p>
 * {@code Value} 将 Java 原生对象（{@code Long}、{@code Double}、{@code String}）
 * 与逻辑类型标签 {@link ValueType} 绑定，在解析器、执行器、存储层、索引层之间传递。
 * 所有算子的列访问（{@link edu.sustech.cs307.tuple.Tuple#getValue}）、
 * 表达式比较（{@link ValueComparer}）、索引键排序（{@link edu.sustech.cs307.index.ValueComparable}）
 * 均基于 Value 进行。
 * </p>
 *
 * <h3>类型系统（答辩要点）</h3>
 * <table>
 *   <tr><th>ValueType</th><th>Java 载体</th><th>存储字节数</th><th>编码格式</th></tr>
 *   <tr><td>INTEGER</td><td>Long</td><td>8</td><td>Big-endian long</td></tr>
 *   <tr><td>FLOAT</td><td>Double</td><td>8</td><td>IEEE 754 double</td></tr>
 *   <tr><td>CHAR</td><td>String</td><td>64</td><td>4 字节长度前缀 + UTF-8 字节</td></tr>
 * </table>
 *
 * <h3>字节序列化</h3>
 * <ul>
 *   <li>{@link #ToByte()} — Value → byte[]，写入定长 Record 时使用</li>
 *   <li>{@link #FromByte(byte[], ValueType)} — byte[] → Value，从 Record 读取时使用</li>
 * </ul>
 * <p>
 * {@link edu.sustech.cs307.tuple.TableTuple#convertByteBufToValue} 的解码逻辑
 * 与 {@code FromByte} 保持对称，确保写入/读取一致。
 * </p>
 *
 * @see ValueType   逻辑类型枚举
 * @see ValueComparer  比较运算（WHERE 谓词、ORDER BY、索引排序）
 */
public class Value {
    /** 实际存储的 Java 对象（Long / Double / String）。 */
    public Object value;
    /** 逻辑类型标签，决定序列化/比较/显示方式。 */
    public ValueType type;

    /** INTEGER 类型的固定存储字节数。 */
    public static final int INT_SIZE = 8;
    /** FLOAT 类型的固定存储字节数。 */
    public static final int FLOAT_SIZE = 8;
    /** CHAR 类型的固定存储字节数（含长度前缀）。 */
    public static final int CHAR_SIZE = 64;

    /**
     * 通用构造：显式指定值对象和类型标签。
     *
     * @param value Java 原生值
     * @param type  逻辑类型
     */
    public Value(Object value, ValueType type) {
        this.value = value;
        this.type = type;
    }

    /** 构造 INTEGER 类型值。 */
    public Value(Long value) {
        this.value = value;
        type = ValueType.INTEGER;
    }

    /** 构造 FLOAT 类型值。 */
    public Value(Double value) {
        this.value = value;
        type = ValueType.FLOAT;
    }

    /** 构造 CHAR 类型值。 */
    public Value(String value) {
        this.value = value;
        type = ValueType.CHAR;
    }

    /**
     * 将 Value 序列化为定长字节数组，用于写入 Record 页面。
     * <p>
     * CHAR 编码：前 4 字节存字符串 UTF-8 长度，后续存 UTF-8 字节（总占用 64 字节槽位）。
     * INTEGER/FLOAT 编码：8 字节 Big-endian。
     * </p>
     *
     * @return 序列化后的字节数组
     * @throws RuntimeException 不支持的类型
     */
    public byte[] ToByte() {
        return switch (type) {
            case INTEGER -> {
                ByteBuffer buffer1 = ByteBuffer.allocate(8);
                buffer1.putLong((long) value);
                yield buffer1.array();
            }
            case FLOAT -> {
                ByteBuffer buffer2 = ByteBuffer.allocate(8);
                buffer2.putDouble((double) value);
                yield buffer2.array();
            }
            case CHAR -> {
                String str = (String) value;
                ByteBuffer buffer3 = ByteBuffer.allocate(64);
                buffer3.putInt(str.length());
                buffer3.put(str.getBytes());
                yield buffer3.array();
            }
            default -> throw new RuntimeException("Unsupported value type: " + type);
        };
    }

    /**
     * 从字节数组反序列化为 Value（与 {@link #ToByte()} 对称）。
     *
     * @param bytes 原始字节
     * @param type  目标逻辑类型
     * @return 解码后的 Value
     */
    public static Value FromByte(byte[] bytes, ValueType type) {
        return switch (type) {
            case INTEGER -> {
                ByteBuffer buffer1 = ByteBuffer.wrap(bytes);
                yield new Value(buffer1.getLong());
            }
            case FLOAT -> {
                ByteBuffer buffer2 = ByteBuffer.wrap(bytes);
                yield new Value(buffer2.getDouble());
            }
            case CHAR -> {
                ByteBuffer buffer3 = ByteBuffer.wrap(bytes);
                var length = buffer3.getInt();
                String s = new String(bytes, 4, length);
                yield new Value(s);
            }
            default -> throw new RuntimeException("Unsupported value type: " + type);
        };

    }

    /**
     * 将 Value 转为可显示的字符串（SELECT 输出、日志等）。
     * INTEGER/FLOAT 直接 toString；CHAR 按长度前缀解码。
     */
    @Override
    public String toString() {
        switch (type) {
            case INTEGER, FLOAT ->{
                return this.value.toString();
            }
            case CHAR -> {
                byte[] bytes = ((String) this.value).getBytes();
                ByteBuffer buffer3 = ByteBuffer.wrap(bytes);
                var length = buffer3.getInt();
                return new String(bytes, 4, length);
            }
            default -> throw new RuntimeException("Unsupported value type: " + type);
        }
    }
}
