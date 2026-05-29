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

public class IndexManager {
    private final DBManager dbManager;
    private final Map<String, BPlusTreeIndex> indexes = new HashMap<>();
    private final Map<String, String> indexToTable = new HashMap<>();

    public IndexManager(DBManager dbManager) {
        this.dbManager = dbManager;
    }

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
