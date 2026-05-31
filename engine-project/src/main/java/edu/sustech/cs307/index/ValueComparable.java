package edu.sustech.cs307.index;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.value.Value;
import edu.sustech.cs307.value.ValueComparer;

import java.util.Objects;

/**
 * {@link Value} 的 Comparable 包装器，使 B+ 树能以索引列值作为排序键。
 * <p>
 * Java 标准库的 {@code TreeMap}/{@code BPlusTree} 要求键类型实现 {@link Comparable}。
 * 而本引擎的 {@link Value} 本身不实现 Comparable（比较逻辑集中在 {@link ValueComparer}，
 * 需处理 NULL 语义和跨类型检查），因此通过本包装类桥接。
 * </p>
 *
 * <h3>比较与相等语义</h3>
 * <ul>
 *   <li>{@link #compareTo} 委托 {@link ValueComparer#compare}，遵循 SQL 排序规则</li>
 *   <li>{@link #equals} / {@link #hashCode} 基于 Value 的 type + value 字段，
 *       保证 B+ 树中键的唯一性和 Hash 一致性</li>
 * </ul>
 *
 * @see BPlusTreeIndex 使用 ValueComparable 作为 B+ 树键类型
 * @see ValueComparer  统一的 Value 比较器（含 NULL 处理）
 */
public final class ValueComparable implements Comparable<ValueComparable> {
    /** 被包装的索引列值。 */
    private final Value value;

    /**
     * @param value 索引列的 Value（INTEGER / FLOAT / CHAR）
     */
    public ValueComparable(Value value) {
        this.value = value;
    }

    /** @return 内部持有的 Value 对象 */
    public Value getValue() {
        return value;
    }

    /**
     * 按 SQL 语义比较两个索引键的大小。
     * 比较规则与 WHERE 谓词中的 =, &lt;, &gt; 一致。
     */
    @Override
    public int compareTo(ValueComparable other) {
        try {
            return ValueComparer.compare(this.value, other.value);
        } catch (DBException e) {
            throw new RuntimeException(e);
        }
    }

    /** 两键 ValueComparer.compare == 0 时视为相等。 */
    @Override
    public boolean equals(Object obj) {
        if (!(obj instanceof ValueComparable other)) {
            return false;
        }
        try {
            return ValueComparer.compare(this.value, other.value) == 0;
        } catch (DBException e) {
            return false;
        }
    }

    @Override
    public int hashCode() {
        return Objects.hash(value.type, value.value);
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
