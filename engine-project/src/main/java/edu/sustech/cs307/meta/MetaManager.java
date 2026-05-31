package edu.sustech.cs307.meta;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.Reader;
import java.io.Writer;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;

/**
 * 元数据管理器（MetaManager）：数据库 Catalog 的统一入口，负责表/列/索引元信息的 CRUD 与持久化。
 * <p>
 * Catalog（数据字典）记录数据库中有哪些表、每张表有哪些列（类型、偏移、长度）、
 * 建立了哪些索引等信息。{@code MetaManager} 在内存中维护 {@code Map<String, TableMeta>}，
 * 并通过 JSON 文件 {@code meta_data.json} 实现持久化，使引擎重启后能恢复 Schema。
 * </p>
 *
 * <h3>持久化机制（答辩要点）</h3>
 * <ol>
 *   <li><b>启动加载</b>：构造时调用 {@link #loadFromJson()}，从 {@code ROOT_DIR/meta_data.json}
 *       反序列化为 {@code Map<String, TableMeta>}（Jackson + {@link TableMeta} 的 @JsonCreator）；</li>
 *   <li><b>变更保存</b>：每次 CREATE/DROP TABLE、ADD/DROP COLUMN、CREATE/DROP INDEX 后
 *       调用 {@link #saveToJson()} 将整个 tables 映射写回 JSON；</li>
 *   <li><b>目录保障</b>：save 前检查 ROOT_DIR 是否存在，不存在则 {@code mkdirs()}。</li>
 * </ol>
 *
 * <h3>DDL 操作一览</h3>
 * <ul>
 *   <li>{@link #createTable} / {@link #dropTable} — 表的创建与删除</li>
 *   <li>{@link #addColumnInTable} / {@link #dropColumnInTable} — 列的增删</li>
 *   <li>{@link #createIndex} / {@link #dropIndex} — B+ 树索引的元信息注册与移除</li>
 *   <li>{@link #getTable} / {@link #getTableNames} — 查询 Catalog</li>
 * </ul>
 *
 * <h3>与存储层的关系</h3>
 * <p>
 * {@link TableMeta} 中的 {@link ColumnMeta#offset} 和 {@link ColumnMeta#len}
 * 定义了定长记录在页面中的列布局，{@link edu.sustech.cs307.tuple.TableTuple}
 * 依赖这些信息完成字节 → Value 的解码。
 * </p>
 *
 * @see TableMeta  单张表的元数据
 * @see ColumnMeta 列级元数据（name, type, offset, len）
 * @see IndexMeta  索引元数据（indexName, columnName, type）
 */
public class MetaManager {
    /** 元数据持久化文件名，位于 ROOT_DIR 下。 */
    private static final String META_FILE = "meta_data.json";
    /** 数据库根目录，所有数据文件（表文件、元数据、索引）的根路径。 */
    private final String ROOT_DIR;
    /** 内存中的 Catalog：表名 → 表元数据。 */
    private final Map<String, TableMeta> tables;
    /** Jackson 对象映射器，用于 JSON 序列化/反序列化。 */
    private final ObjectMapper objectMapper;

    /**
     * 构造 MetaManager 并尝试从磁盘加载已有元数据。
     *
     * @param root_dir 数据库根目录路径
     * @throws DBException 元数据文件存在但解析失败时抛出
     */
    public MetaManager(String root_dir) throws DBException {
        this.objectMapper = new ObjectMapper();
        this.tables = new HashMap<>();
        this.ROOT_DIR = root_dir;
        loadFromJson();
    }

    /**
     * CREATE TABLE：注册新表元数据并持久化。
     * 校验表名不重复且至少有一列。
     *
     * @param tableMeta 新表的完整元数据（含 columns_list）
     */
    public void createTable(TableMeta tableMeta) throws DBException {
        String tableName = tableMeta.tableName;
        if (tables.containsKey(tableName)) {
            throw new DBException(ExceptionTypes.TableAlreadyExist(tableName));
        }
        if (tableMeta.columnCount() == 0) {
            throw new DBException(ExceptionTypes.TableHasNoColumn(tableName));
        }
        tables.put(tableName, tableMeta);
        saveToJson();
    }

    /**
     * DROP TABLE：从 Catalog 中移除表并持久化。
     *
     * @param tableName 待删除的表名
     */
    public void dropTable(String tableName) throws DBException {
        if (!tables.containsKey(tableName)) {
            throw new DBException(ExceptionTypes.TableDoesNotExist(tableName));
        }
        tables.remove(tableName);
        saveToJson();
    }

    /**
     * ALTER TABLE ADD COLUMN：向已有表追加列定义。
     * 列的 offset/len 由 {@link TableMeta#addColumn} 内部计算。
     */
    public void addColumnInTable(String tableName, ColumnMeta column) throws DBException {
        if (!tables.containsKey(tableName)) {
            throw new DBException(ExceptionTypes.TableDoesNotExist(tableName));
        }
        this.tables.get(tableName).addColumn(column);
        saveToJson();
    }

    /**
     * ALTER TABLE DROP COLUMN：从表中移除列，并级联删除引用该列的索引元信息。
     */
    public void dropColumnInTable(String tableName, String columnName) throws DBException {
        if (!tables.containsKey(tableName)) {
            throw new DBException(ExceptionTypes.TableDoesNotExist(tableName));
        }
        this.tables.get(tableName).dropColumn(columnName);
        saveToJson();
    }

    /**
     * 按表名获取表元数据。
     *
     * @param tableName 表名
     * @return 对应的 TableMeta
     * @throws DBException 表不存在时抛出
     */
    public TableMeta getTable(String tableName) throws DBException {
        if (tables.containsKey(tableName)) {
            return tables.get(tableName);
        }
        throw new DBException(ExceptionTypes.TableDoesNotExist(tableName));
    }

    /** @return 当前 Catalog 中所有表名的集合 */
    public Set<String> getTableNames() {
        return this.tables.keySet();
    }

    /**
     * CREATE INDEX：在指定表的指定列上注册 B+ 树索引元信息。
     * 索引名全局唯一（跨表不可重复）。实际 B+ 树构建由存储/执行层负责。
     *
     * @param indexName  索引名称
     * @param tableName  目标表名
     * @param columnName 被索引的列名
     */
    public void createIndex(String indexName, String tableName, String columnName) throws DBException {
        TableMeta table = getTable(tableName);
        if (!table.hasColumn(columnName)) {
            throw new DBException(ExceptionTypes.ColumnDoesNotExist(columnName));
        }
        for (TableMeta existingTable : tables.values()) {
            if (existingTable.getIndexes().containsKey(indexName)) {
                throw new DBException(ExceptionTypes.IndexAlreadyExist(indexName));
            }
        }
        IndexMeta indexMeta = new IndexMeta(indexName, columnName, TableMeta.IndexType.BTREE);
        table.addIndex(indexMeta);
        saveToJson();
    }

    /**
     * DROP INDEX：从 Catalog 中移除索引元信息（遍历所有表查找索引名）。
     */
    public void dropIndex(String indexName) throws DBException {
        for (TableMeta table : tables.values()) {
            if (table.getIndexes().containsKey(indexName)) {
                table.removeIndex(indexName);
                saveToJson();
                return;
            }
        }
        throw new DBException(ExceptionTypes.IndexDoesNotExist(indexName));
    }

    /**
     * 将内存中的 tables 映射序列化为 JSON 并写入 {@code ROOT_DIR/meta_data.json}。
     * 每次 DDL 变更后调用，保证 Catalog 与磁盘一致。
     */
    public void saveToJson() throws DBException {
        if (!new File(ROOT_DIR).exists()) {
            new File(ROOT_DIR).mkdirs();
        }

        try (Writer writer = new FileWriter(String.format("%s/%s", ROOT_DIR, META_FILE))) {
            objectMapper.writeValue(writer, tables);
        } catch (Exception e) {
            throw new DBException(ExceptionTypes.UnableSaveMetadata(e.getMessage()));
        }
    }

    /**
     * 从 {@code ROOT_DIR/meta_data.json} 反序列化加载 Catalog。
     * 文件不存在时静默跳过（空数据库首次启动）。
     */
    private void loadFromJson() throws DBException {
        File file = new File(ROOT_DIR + "/" + META_FILE);
        if (!file.exists())
            return;

        try (Reader reader = new FileReader(ROOT_DIR + "/" + META_FILE)) {
            TypeReference<Map<String, TableMeta>> typeRef = new TypeReference<>() {
            };
            Map<String, TableMeta> loadedTables = objectMapper.readValue(reader, typeRef);
            if (loadedTables != null) {
                tables.putAll(loadedTables);
            }
        } catch (Exception e) {
            throw new DBException(ExceptionTypes.UnableLoadMetadata(e.getMessage()));
        }
    }

    /**
     * 清空内存 Catalog 并重新从 JSON 加载（用于测试或外部修改元数据后的刷新）。
     */
    public void reloadFromJson() throws DBException {
        tables.clear();
        loadFromJson();
    }
}
