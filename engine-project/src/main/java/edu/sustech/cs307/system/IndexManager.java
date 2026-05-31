package edu.sustech.cs307.system;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.index.BPlusTreeIndex;
import edu.sustech.cs307.meta.IndexMeta;
import edu.sustech.cs307.meta.TabCol;
import edu.sustech.cs307.meta.TableMeta;
import edu.sustech.cs307.physicalOperator.SeqScanOperator;
import edu.sustech.cs307.record.RID;
import edu.sustech.cs307.tuple.TableTuple;
import edu.sustech.cs307.value.Value;
import edu.sustech.cs307.value.ValueComparer;
import org.pmw.tinylog.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 索引管理器——维护内存中的 B+ 树索引，与 DML 及元数据联动。
 *
 * 职责：
 * 
 *   启动 / 快照恢复后 #loadIndexes 全表扫描重建索引
 *   CREATE/DROP INDEX 时更新 MetaManager 与内存 #indexes 映射
 *   INSERT/UPDATE 时 #onInsert / #onUpdate 同步索引项
 *   DROP TABLE/COLUMN 时级联删除相关索引
 * 
 *
 * 索引键为列值，值为 RID（pageNum + slotNum），供 IndexScan 定位物理记录。
 * * 相关：DBManager（* @see BPlusTreeIndex）
 */
public class IndexManager {
    private final DBManager dbManager;
    /** indexName → 内存 B+ 树实例。 */
    private final Map<String, BPlusTreeIndex> indexes = new HashMap<>();
    /** indexName → 所属表名，便于校验与 drop。 */
    private final Map<String, String> indexToTable = new HashMap<>();

    public IndexManager(DBManager dbManager) {
        this.dbManager = dbManager;
    }

    /**
     * 从 MetaManager 读取所有索引定义，对每个索引全表 SeqScan 重建 B+ 树。
     * 快照恢复后由 DBManager.restoreFromSnapshot 调用。
     */
    public void loadIndexes() throws DBException {
        indexes.clear();
        indexToTable.clear();
        for (String tableName : dbManager.getMetaManager().getTableNames()) {
            TableMeta table = dbManager.getMetaManager().getTable(tableName);
            if (table.getIndexes() == null || table.getIndexes().isEmpty()) {
                continue;
            }
            for (IndexMeta indexMeta : table.getIndexes().values()) {
                BPlusTreeIndex index = new BPlusTreeIndex();
                indexes.put(indexMeta.indexName, index);
                indexToTable.put(indexMeta.indexName, tableName);
                rebuildIndex(indexMeta.indexName, tableName, indexMeta.columnName);
            }
        }
    }

    /** 创建索引：写元数据 + 全表扫描 build 树。 */
    public void createIndex(String indexName, String tableName, String columnName) throws DBException {
        dbManager.getMetaManager().createIndex(indexName, tableName, columnName);
        BPlusTreeIndex index = new BPlusTreeIndex();
        indexes.put(indexName, index);
        indexToTable.put(indexName, tableName);
        rebuildIndex(indexName, tableName, columnName);
    }

    public void dropIndex(String indexName) throws DBException {
        if (!indexes.containsKey(indexName)) {
            throw new DBException(ExceptionTypes.IndexDoesNotExist(indexName));
        }
        dbManager.getMetaManager().dropIndex(indexName);
        indexes.remove(indexName);
        indexToTable.remove(indexName);
    }

    /** DROP TABLE 时移除该表所有索引的内存实例（元数据由 MetaManager 处理）。 */
    public void dropIndexesForTable(String tableName) throws DBException {
        TableMeta table = dbManager.getMetaManager().getTable(tableName);
        if (table.getIndexes() == null || table.getIndexes().isEmpty()) {
            return;
        }
        for (String indexName : table.getIndexes().keySet()) {
            indexes.remove(indexName);
            indexToTable.remove(indexName);
        }
    }

    /** INSERT 成功后：对表上每个索引 insert(key, rid)。 */
    public void onInsert(String tableName, RID rid, List<String> columnNames, List<Value> rowValues)
            throws DBException {
        TableMeta table = dbManager.getMetaManager().getTable(tableName);
        if (table.getIndexes() == null || table.getIndexes().isEmpty()) {
            return;
        }
        for (IndexMeta indexMeta : table.getIndexes().values()) {
            BPlusTreeIndex index = indexes.get(indexMeta.indexName);
            if (index == null) {
                continue;
            }
            Value key = getKeyValue(table, columnNames, rowValues, indexMeta.columnName);
            index.insert(key, rid);
        }
    }

    /** DELETE 时：从每个索引中移除对应键。 */
    public void onDelete(String tableName, TabCol[] schema, Value[] values, RID rid) throws DBException {
        TableMeta table = dbManager.getMetaManager().getTable(tableName);
        if (table.getIndexes() == null || table.getIndexes().isEmpty()) {
            return;
        }
        for (IndexMeta indexMeta : table.getIndexes().values()) {
            BPlusTreeIndex index = indexes.get(indexMeta.indexName);
            if (index == null) {
                continue;
            }
            Value key = getKeyValueFromSchema(schema, values, indexMeta.columnName);
            index.delete(key);
        }
    }

    /** UPDATE 时：若索引列值变化则 delete 旧键 + insert 新键。 */
    public void onUpdate(String tableName, TabCol[] schema, Value[] oldValues, Value[] newValues, RID rid)
            throws DBException {
        TableMeta table = dbManager.getMetaManager().getTable(tableName);
        if (table.getIndexes() == null || table.getIndexes().isEmpty()) {
            return;
        }
        for (IndexMeta indexMeta : table.getIndexes().values()) {
            BPlusTreeIndex index = indexes.get(indexMeta.indexName);
            if (index == null) {
                continue;
            }
            Value oldKey = getKeyValueFromSchema(schema, oldValues, indexMeta.columnName);
            Value newKey = getKeyValueFromSchema(schema, newValues, indexMeta.columnName);
            if (ValueComparer.compare(oldKey, newKey) == 0) {
                continue;
            }
            index.delete(oldKey);
            index.insert(newKey, rid);
        }
    }

    /** SHOW INDEX：打印 B+ 树结构。 */
    public void printIndex(String indexName) throws DBException {
        BPlusTreeIndex index = indexes.get(indexName);
        if (index == null) {
            throw new DBException(ExceptionTypes.IndexDoesNotExist(indexName));
        }
        Logger.info(index.printTree());
    }

    public BPlusTreeIndex getIndex(String indexName) {
        return indexes.get(indexName);
    }

    /** DROP COLUMN 时删除该列上的所有索引。 */
    public void dropIndexesOnColumn(String tableName, String columnName) throws DBException {
        TableMeta table = dbManager.getMetaManager().getTable(tableName);
        List<String> toDrop = new ArrayList<>();
        for (IndexMeta indexMeta : table.getIndexes().values()) {
            if (indexMeta.columnName.equalsIgnoreCase(columnName)) {
                toDrop.add(indexMeta.indexName);
            }
        }
        for (String indexName : toDrop) {
            dropIndex(indexName);
        }
    }

    public String getTableNameForIndex(String indexName) {
        return indexToTable.get(indexName);
    }

    /** 全表顺序扫描，逐行 insert 到 B+ 树（建索引 / 恢复后重建）。 */
    private void rebuildIndex(String indexName, String tableName, String columnName) throws DBException {
        BPlusTreeIndex index = indexes.get(indexName);
        if (index == null) {
            return;
        }
        index.clear();
        SeqScanOperator scan = new SeqScanOperator(tableName, dbManager);
        scan.Begin();
        while (scan.hasNext()) {
            scan.Next();
            TableTuple tuple = (TableTuple) scan.Current();
            Value key = getKeyValueFromSchema(tuple.getTupleSchema(), tuple.getValues(), columnName);
            index.insert(key, tuple.getRID());
        }
        scan.Close();
    }

    /** 从 INSERT 的列名列表或表 schema 顺序解析索引列的值。 */
    private Value getKeyValue(TableMeta table, List<String> columnNames, List<Value> rowValues, String columnName)
            throws DBException {
        int index = findColumnIndex(columnNames, columnName);
        if (index >= 0) {
            return rowValues.get(index);
        }
        for (int i = 0; i < table.columns_list.size(); i++) {
            if (table.columns_list.get(i).name.equalsIgnoreCase(columnName)) {
                return rowValues.get(i);
            }
        }
        throw new DBException(ExceptionTypes.ColumnDoesNotExist(columnName));
    }

    private Value getKeyValueFromSchema(TabCol[] schema, Value[] values, String columnName) throws DBException {
        for (int i = 0; i < schema.length; i++) {
            if (schema[i].getColumnName().equalsIgnoreCase(columnName)) {
                return values[i];
            }
        }
        throw new DBException(ExceptionTypes.ColumnDoesNotExist(columnName));
    }

    private int findColumnIndex(List<String> columnNames, String columnName) {
        for (int i = 0; i < columnNames.size(); i++) {
            if (columnNames.get(i).equalsIgnoreCase(columnName)) {
                return i;
            }
        }
        return -1;
    }
}
