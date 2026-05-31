package edu.sustech.cs307.meta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;

/**
 * 表级元数据（TableMeta）：描述一张表的 Schema、列布局与索引信息。
 * <p>
 * 是 Catalog 的核心数据结构，被 {@link MetaManager} 管理并持久化到 {@code meta_data.json}。
 * 存储层和执行层均依赖 TableMeta 来定位列、计算记录宽度、查找索引。
 * </p>
 *
 * <h3>双索引结构（答辩要点）</h3>
 * <ul>
 *   <li>{@link #columns_list} — 有序列表，保持列的物理存储顺序（决定 offset 累加）；
 *       JSON 序列化的主字段，重启后按此顺序重建布局。</li>
 *   <li>{@link #columns} — {@code Map<列名, ColumnMeta>}，{@code @JsonIgnore} 不参与持久化，
 *       由 columns_list 在构造/反序列化时重建，提供 O(1) 按名查找。</li>
 * </ul>
 *
 * <h3>定长记录布局</h3>
 * <p>
 * 每列在记录中的 {@code offset} 和 {@code len} 由 {@link ColumnMeta} 定义。
 * 创建表时按 columns_list 顺序累加：INTEGER/FLOAT 各占 8 字节，CHAR 占 64 字节。
 * {@link edu.sustech.cs307.tuple.TableTuple#getValue} 据此从 Record 字节块中切片解码。
 * </p>
 *
 * @see ColumnMeta 列级元数据
 * @see IndexMeta  索引元数据
 * @see MetaManager Catalog 管理器
 */
public class TableMeta {
    /** 表名，Catalog 中的唯一标识。 */
    public String tableName;
    /** 有序列列表，保持物理存储顺序，JSON 持久化的主列信息源。 */
    public ArrayList<ColumnMeta> columns_list;

    /** 列名 → 列元数据的哈希索引，运行时加速按名查找，不参与 JSON 序列化。 */
    @JsonIgnore
    public Map<String, ColumnMeta> columns;

    /** 索引名 → 索引元数据。 */
    private Map<String, IndexMeta> indexes;

    /** 列名 → 列序号（预留字段）。 */
    private Map<String, Integer> column_rank;

    /** 支持的索引类型枚举，当前仅实现 B+ 树（BTREE）。 */
    public enum IndexType {
        BTREE
    }

    /** 创建空表元数据（无列）。 */
    public TableMeta(String tableName) {
        this.tableName = tableName;
        this.columns = new HashMap<>();
        this.indexes = new HashMap<>();
    }

    /**
     * 创建带初始列列表的表元数据，同时构建 columns 哈希索引。
     */
    public TableMeta(String tableName, ArrayList<ColumnMeta> columns) {
        this.tableName = tableName;
        this.columns_list = columns;
        this.columns = new HashMap<>();
        this.indexes = new HashMap<>();
        for (ColumnMeta column : columns) {
            this.columns.put(column.name, column);
        }
    }

    /**
     * Jackson 反序列化构造器：从 JSON 恢复 TableMeta，重建 columns 哈希索引。
     */
    @JsonCreator
    public TableMeta(@JsonProperty("tableName") String tableName, @JsonProperty("columns_list") ArrayList<ColumnMeta> columns_list, @JsonProperty("indexes") Map<String, IndexMeta> indexes) {
        this.tableName = tableName;
        this.columns_list = columns_list;
        this.columns = new HashMap<>();
        this.indexes = indexes == null ? new HashMap<>() : indexes;
        for (var column : columns_list) {
            this.columns.put(column.name, column);
        }
    }

    /**
     * 向表追加一列：更新 columns_list 和 columns 双索引。
     *
     * @param column 新列元数据（含 name, type, offset, len）
     */
    public void addColumn(ColumnMeta column) throws DBException {
        String columnName = column.name;
        if (this.columns.containsKey(columnName)) {
            throw new DBException(ExceptionTypes.ColumnAlreadyExist(columnName));
        }
        if (this.columns_list == null) {
            this.columns_list = new ArrayList<>();
        }
        this.columns.put(columnName, column);
        this.columns_list.add(column);
    }

    /**
     * 从表删除一列，并级联移除引用该列的索引元信息。
     */
    public void dropColumn(String columnName) throws DBException {
        if (!this.columns.containsKey(columnName)) {
            throw new DBException(ExceptionTypes.ColumnDoesNotExist(columnName));
        }
        this.columns.remove(columnName);
        if (this.columns_list != null) {
            this.columns_list.removeIf(column -> column.name.equalsIgnoreCase(columnName));
        }
        getIndexes().entrySet().removeIf(entry -> entry.getValue().columnName.equalsIgnoreCase(columnName));
    }

    /**
     * 按列名查找列元数据（O(1) 哈希查找）。
     *
     * @return ColumnMeta；列不存在时返回 null
     */
    public ColumnMeta getColumnMeta(String columnName) {
        if (this.columns.containsKey(columnName)) {
            return this.columns.get(columnName);
        }
        return null;
    }

    public Map<String, ColumnMeta> getColumns() {
        return this.columns;
    }

    public void setColumns(Map<String, ColumnMeta> columns) {
        this.columns = columns;
    }

    /** @return 当前表的列数 */
    public int columnCount() {
        return this.columns.size();
    }

    /** @return 表是否包含指定列名 */
    public boolean hasColumn(String columnName) {
        return this.columns.containsKey(columnName);
    }

    /** @return 本表所有索引的映射（懒初始化） */
    public Map<String, IndexMeta> getIndexes() {
        if (indexes == null) {
            indexes = new HashMap<>();
        }
        return indexes;
    }

    public void setIndexes(Map<String, IndexMeta> indexes) {
        this.indexes = indexes == null ? new HashMap<>() : indexes;
    }

    /**
     * 注册新索引元信息。
     *
     * @param indexMeta 索引名、列名、类型
     */
    public void addIndex(IndexMeta indexMeta) throws DBException {
        if (getIndexes().containsKey(indexMeta.indexName)) {
            throw new DBException(ExceptionTypes.IndexAlreadyExist(indexMeta.indexName));
        }
        getIndexes().put(indexMeta.indexName, indexMeta);
    }

    /** 移除指定名称的索引元信息。 */
    public void removeIndex(String indexName) throws DBException {
        if (!getIndexes().containsKey(indexName)) {
            throw new DBException(ExceptionTypes.IndexDoesNotExist(indexName));
        }
        getIndexes().remove(indexName);
    }

    /** @return 按索引名查找 IndexMeta，不存在时返回 null */
    public IndexMeta getIndexMeta(String indexName) {
        return getIndexes().get(indexName);
    }
}
