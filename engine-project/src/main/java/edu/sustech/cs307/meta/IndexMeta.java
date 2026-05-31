package edu.sustech.cs307.meta;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 索引元数据（IndexMeta）：描述一张表上某个索引的逻辑信息。
 * <p>
 * 索引元信息存储在 {@link TableMeta#getIndexes()} 中，由 {@link MetaManager#createIndex}
 * 注册并持久化到 {@code meta_data.json}。实际的 B+ 树数据结构由
 * {@link edu.sustech.cs307.index.BPlusTreeIndex} 在运行时维护。
 * </p>
 *
 * <h3>字段说明</h3>
 * <ul>
 *   <li>{@code indexName} — 索引的全局唯一名称</li>
 *   <li>{@code columnName} — 被索引的列名（当前仅支持单列索引）</li>
 *   <li>{@code type} — 索引类型，当前仅 {@link TableMeta.IndexType#BTREE}</li>
 * </ul>
 *
 * @see TableMeta.IndexType 索引类型枚举
 * @see MetaManager#createIndex  CREATE INDEX 的 Catalog 注册
 * @see edu.sustech.cs307.index.BPlusTreeIndex  B+ 树物理实现
 */
public class IndexMeta {
    /** 索引名称，全局唯一。 */
    @JsonProperty("indexName")
    public String indexName;

    /** 被索引的列名。 */
    @JsonProperty("columnName")
    public String columnName;

    /** 索引类型，默认 B+ 树。 */
    @JsonProperty("type")
    public TableMeta.IndexType type;

    /** 默认构造：索引类型为 BTREE。 */
    public IndexMeta() {
        this.type = TableMeta.IndexType.BTREE;
    }

    /**
     * Jackson 反序列化 / 手动构造索引元数据。
     *
     * @param indexName  索引名
     * @param columnName 被索引列名
     * @param type       索引类型（null 时默认为 BTREE）
     */
    @JsonCreator
    public IndexMeta(@JsonProperty("indexName") String indexName,
                     @JsonProperty("columnName") String columnName,
                     @JsonProperty("type") TableMeta.IndexType type) {
        this.indexName = indexName;
        this.columnName = columnName;
        this.type = type == null ? TableMeta.IndexType.BTREE : type;
    }
}
