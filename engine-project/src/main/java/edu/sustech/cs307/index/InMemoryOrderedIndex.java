package edu.sustech.cs307.index;

import edu.sustech.cs307.record.RID;
import edu.sustech.cs307.value.Value;
import java.util.TreeMap;

import org.pmw.tinylog.Logger;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.File;
import java.io.IOException;
import java.util.Iterator;
import java.util.Map.Entry;
import java.util.NavigableMap;

/**
 * 基于 {@link TreeMap} 的内存有序索引实现（含完整范围扫描能力）。
 * <p>
 * 与 {@link BPlusTreeIndex} 不同，本类利用 Java {@code TreeMap} 的红黑树实现
 * 自动维护键的有序性，并原生支持 {@code headMap}/{@code tailMap}/{@code subMap} 等范围视图。
 * 可作为 Task 3 范围索引扫描的参考实现，或用于测试/原型阶段。
 * </p>
 *
 * <h3>持久化</h3>
 * <p>
 * 构造时若 {@code persistPath} 指向的 JSON 文件存在，则反序列化加载索引数据；
 * 键值对为 {@code Value → RID}，依赖 Jackson 的多态序列化。
 * </p>
 *
 * @see BPlusTreeIndex 基于 B+ 树的索引（Task 3 主路径）
 * @see Index 索引访问接口
 */
public class InMemoryOrderedIndex implements Index {

    /** 有序索引映射：索引列 Value → 堆记录 RID。TreeMap 保证键按 Value 自然序排列。 */
    private TreeMap<Value, RID> indexMap;

    /**
     * 构造索引，可选从 JSON 文件加载已有数据。
     *
     * @param persistPath 索引持久化文件路径；文件不存在则创建空索引
     */
    public InMemoryOrderedIndex(String persistPath) {
        try {
            File file = new File(persistPath);
            if (file.exists()) {
                ObjectMapper objectMapper = new ObjectMapper();
                TypeReference<TreeMap<Value, RID>> typeRef = new TypeReference<>() {
                };
                this.indexMap = new TreeMap<>(objectMapper.readValue(file, typeRef));
            }
        } catch (IOException e) {
            Logger.error("Error loading index data: " + e.getMessage());
        }
    }

    /**
     * 等值查找：O(log n) 红黑树查找。
     *
     * @param value 索引键
     * @return 匹配的 RID，不存在时返回 null
     */
    @Override
    public RID EqualTo(Value value) {
        return indexMap.getOrDefault(value, null);
    }

    /**
     * 小于扫描：返回所有 key &lt; value（或 &lt;=，取决于 isEqual）的条目。
     * <p>
     * 使用 {@code headMap(value, isEqual)} 获取子视图，
     * 再通过 {@code descendingMap()} 从大到小遍历（适合 ORDER BY DESC 场景）。
     * </p>
     *
     * @param value   比较上界
     * @param isEqual 是否包含等于 value 的边界
     * @return 满足条件的条目迭代器（降序）
     */
    @Override
    public Iterator<Entry<Value, RID>> LessThan(Value value, boolean isEqual) {
        NavigableMap<Value, RID> subMap = indexMap.headMap(value, isEqual);
        return subMap.descendingMap().entrySet().iterator();
    }

    /**
     * 大于扫描：返回所有 key &gt; value（或 &gt;=，取决于 isEqual）的条目。
     * 使用 {@code tailMap(value, isEqual)} 获取子视图，升序遍历。
     *
     * @param value   比较下界
     * @param isEqual 是否包含等于 value 的边界
     * @return 满足条件的条目迭代器（升序）
     */
    @Override
    public Iterator<Entry<Value, RID>> MoreThan(Value value, boolean isEqual) {
        NavigableMap<Value, RID> subMap = indexMap.tailMap(value, isEqual);
        return subMap.entrySet().iterator();
    }

    /**
     * 区间扫描：[low, high] 范围内的所有条目。
     * <p>
     * {@code subMap(low, leftEqual, high, rightEqual)} 精确控制左右边界开闭，
     * 对应 SQL 的 {@code BETWEEN}、{@code col >= low AND col <= high} 等谓词。
     * </p>
     *
     * @param low        区间下界
     * @param high       区间上界
     * @param leftEqual  下界是否闭区间
     * @param rightEqual 上界是否闭区间
     * @return 区间内的条目迭代器（升序）
     */
    @Override
    public Iterator<Entry<Value, RID>> Range(Value low, Value high, boolean leftEqual, boolean rightEqual) {
        NavigableMap<Value, RID> subMap = indexMap.subMap(
                low, leftEqual,
                high, rightEqual);

        return subMap.entrySet().iterator();
    }
}
