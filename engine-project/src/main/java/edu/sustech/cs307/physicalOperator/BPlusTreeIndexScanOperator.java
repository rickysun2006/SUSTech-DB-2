package edu.sustech.cs307.physicalOperator;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.index.BPlusTreeIndex;
import edu.sustech.cs307.meta.ColumnMeta;
import edu.sustech.cs307.meta.TableMeta;
import edu.sustech.cs307.record.RID;
import edu.sustech.cs307.record.Record;
import edu.sustech.cs307.record.RecordFileHandle;
import edu.sustech.cs307.system.DBManager;
import edu.sustech.cs307.tuple.TableTuple;
import edu.sustech.cs307.tuple.Tuple;
import edu.sustech.cs307.value.Value;

import java.util.ArrayList;

public class BPlusTreeIndexScanOperator implements PhysicalOperator {
    private final String tableName;
    private final String indexName;
    private final Value lookupValue;
    private final DBManager dbManager;

    private TableMeta tableMeta;
    private RecordFileHandle fileHandle;
    private TableTuple currentTuple;
    private boolean isOpen;
    private boolean consumed;

    public BPlusTreeIndexScanOperator(String tableName, String indexName, Value lookupValue, DBManager dbManager) {
        this.tableName = tableName;
        this.indexName = indexName;
        this.lookupValue = lookupValue;
        this.dbManager = dbManager;
    }

    @Override
    public boolean hasNext() {
        return isOpen && !consumed && currentTuple != null;
    }

    @Override
    public void Begin() throws DBException {
        tableMeta = dbManager.getMetaManager().getTable(tableName);
        fileHandle = dbManager.getRecordManager().OpenFile(tableName);
        BPlusTreeIndex index = dbManager.getIndexManager().getIndex(indexName);
        if (index == null) {
            currentTuple = null;
        } else {
            RID rid = index.EqualTo(lookupValue);
            if (rid == null) {
                currentTuple = null;
            } else {
                Record record = fileHandle.GetRecord(rid);
                currentTuple = new TableTuple(tableName, tableMeta, record, rid);
            }
        }
        isOpen = true;
        consumed = false;
    }

    @Override
    public void Next() {
        consumed = true;
    }

    @Override
    public Tuple Current() {
        return currentTuple;
    }

    @Override
    public void Close() {
        if (fileHandle != null) {
            try {
                dbManager.getRecordManager().CloseFile(fileHandle);
            } catch (DBException e) {
                throw new RuntimeException(e);
            }
            fileHandle = null;
        }
        currentTuple = null;
        isOpen = false;
        consumed = false;
    }

    @Override
    public ArrayList<ColumnMeta> outputSchema() {
        return tableMeta == null ? new ArrayList<>() : tableMeta.columns_list;
    }
}
