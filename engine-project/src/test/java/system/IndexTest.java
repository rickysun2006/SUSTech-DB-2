package system;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.index.BPlusTreeIndex;
import edu.sustech.cs307.logicalOperator.LogicalOperator;
import edu.sustech.cs307.meta.IndexMeta;
import edu.sustech.cs307.meta.MetaManager;
import edu.sustech.cs307.meta.TableMeta;
import edu.sustech.cs307.optimizer.LogicalPlanner;
import edu.sustech.cs307.optimizer.PhysicalPlanner;
import edu.sustech.cs307.physicalOperator.PhysicalOperator;
import edu.sustech.cs307.record.RID;
import edu.sustech.cs307.storage.BufferPool;
import edu.sustech.cs307.storage.DiskManager;
import edu.sustech.cs307.storage.replacer.ClockReplacer;
import edu.sustech.cs307.system.DBManager;
import edu.sustech.cs307.system.RecordManager;
import edu.sustech.cs307.value.Value;
import edu.sustech.cs307.value.ValueType;
import edu.sustech.cs307.tuple.Tuple;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.function.IntFunction;

import static org.assertj.core.api.Assertions.assertThat;

class IndexTest {

    @TempDir
    Path tempDir;

    @Test
    void createIndexInsertLookupAndDrop() throws DBException {
        DBManager dbManager = buildDbManager();
        LogicalPlanner.resolveAndPlan(dbManager, "CREATE TABLE t (id int, name char)");
        LogicalPlanner.resolveAndPlan(dbManager, "CREATE INDEX idx_id ON t (id)");

        TableMeta tableMeta = dbManager.getMetaManager().getTable("t");
        IndexMeta indexMeta = tableMeta.getIndexMeta("idx_id");
        assertThat(indexMeta).isNotNull();
        assertThat(indexMeta.columnName).isEqualTo("id");

        executeInsert(dbManager, "INSERT INTO t VALUES (1, 'a'), (3, 'c')");

        BPlusTreeIndex index = dbManager.getIndexManager().getIndex("idx_id");
        assertThat(index).isNotNull();
        RID rid = index.EqualTo(new Value(3L, ValueType.INTEGER));
        assertThat(rid).isNotNull();

        String tree = index.printTree();
        assertThat(tree).contains("{");
        assertThat(tree).contains("3");

        LogicalPlanner.resolveAndPlan(dbManager, "DROP INDEX idx_id");
        assertThat(dbManager.getMetaManager().getTable("t").getIndexMeta("idx_id")).isNull();
        assertThat(dbManager.getIndexManager().getIndex("idx_id")).isNull();
    }

    @Test
    void showIndexPrintsTreeStructure() throws DBException {
        DBManager dbManager = buildDbManager();
        LogicalPlanner.resolveAndPlan(dbManager, "CREATE TABLE t (id int)");
        LogicalPlanner.resolveAndPlan(dbManager, "CREATE INDEX idx_id ON t (id)");
        executeInsert(dbManager, "INSERT INTO t VALUES (10), (20)");

        BPlusTreeIndex index = dbManager.getIndexManager().getIndex("idx_id");
        assertThat(index.printTree()).contains("10");
        LogicalPlanner.resolveAndPlan(dbManager, "SHOW INDEX idx_id");
    }

    @Test
    void indexScanOptimizerUsesIndexForEqualityPredicate() throws DBException {
        DBManager dbManager = buildDbManager();
        LogicalPlanner.resolveAndPlan(dbManager, "CREATE TABLE t (id int, name char)");
        LogicalPlanner.resolveAndPlan(dbManager, "CREATE INDEX idx_id ON t (id)");
        executeInsert(dbManager, "INSERT INTO t VALUES (1, 'a'), (2, 'b')");

        LogicalOperator plan = LogicalPlanner.resolveAndPlan(dbManager, "SELECT t.id FROM t WHERE t.id = 2");
        assertThat(plan.toString()).contains("IndexScanOperator");
    }

    @Test
    void bPlusTreeRangeQueriesReturnMatchingEntries() throws DBException {
        DBManager dbManager = buildDbManager();
        LogicalPlanner.resolveAndPlan(dbManager, "CREATE TABLE t (id int)");
        LogicalPlanner.resolveAndPlan(dbManager, "CREATE INDEX idx_id ON t (id)");
        executeInsert(dbManager, "INSERT INTO t VALUES (1), (3), (5), (7), (9)");

        BPlusTreeIndex index = dbManager.getIndexManager().getIndex("idx_id");
        List<Long> moreThan = new java.util.ArrayList<>();
        index.MoreThan(new Value(4L, ValueType.INTEGER), false).forEachRemaining(
                entry -> moreThan.add((Long) entry.getKey().value));
        assertThat(moreThan).containsExactly(5L, 7L, 9L);

        List<Long> lessThan = new java.util.ArrayList<>();
        index.LessThan(new Value(6L, ValueType.INTEGER), true).forEachRemaining(
                entry -> lessThan.add((Long) entry.getKey().value));
        assertThat(lessThan).containsExactly(1L, 3L, 5L);

        List<Long> inRange = new java.util.ArrayList<>();
        index.Range(new Value(3L, ValueType.INTEGER), new Value(7L, ValueType.INTEGER), true, true)
                .forEachRemaining(entry -> inRange.add((Long) entry.getKey().value));
        assertThat(inRange).containsExactly(3L, 5L, 7L);
    }

    @Test
    void deleteRemovesRowsAndIndexEntries() throws DBException {
        DBManager dbManager = buildDbManager();
        LogicalPlanner.resolveAndPlan(dbManager, "CREATE TABLE t (id int, name char)");
        LogicalPlanner.resolveAndPlan(dbManager, "CREATE INDEX idx_id ON t (id)");
        executeInsert(dbManager, "INSERT INTO t VALUES (1, 'a'), (2, 'b'), (3, 'c')");

        executeDml(dbManager, "DELETE FROM t WHERE t.id = 2");

        assertThat(selectLongColumn(dbManager, "SELECT t.id FROM t")).containsExactly(1L, 3L);
        assertThat(dbManager.getIndexManager().getIndex("idx_id").EqualTo(new Value(2L, ValueType.INTEGER))).isNull();
        assertThat(dbManager.getIndexManager().getIndex("idx_id").EqualTo(new Value(3L, ValueType.INTEGER))).isNotNull();
    }

    private List<Long> selectLongColumn(DBManager dbManager, String sql) throws DBException {
        LogicalOperator plan = LogicalPlanner.resolveAndPlan(dbManager, sql);
        PhysicalOperator physicalOperator = PhysicalPlanner.generateOperator(dbManager, plan);
        List<Long> ids = new java.util.ArrayList<>();
        physicalOperator.Begin();
        while (physicalOperator.hasNext()) {
            physicalOperator.Next();
            Tuple tuple = physicalOperator.Current();
            ids.add((Long) tuple.getValues()[0].value);
        }
        physicalOperator.Close();
        return ids;
    }

    private void executeDml(DBManager dbManager, String sql) throws DBException {
        LogicalOperator plan = LogicalPlanner.resolveAndPlan(dbManager, sql);
        PhysicalOperator physicalOperator = PhysicalPlanner.generateOperator(dbManager, plan);
        physicalOperator.Begin();
        physicalOperator.Close();
    }

    private void executeInsert(DBManager dbManager, String sql) throws DBException {
        LogicalOperator plan = LogicalPlanner.resolveAndPlan(dbManager, sql);
        PhysicalOperator physicalOperator = PhysicalPlanner.generateOperator(dbManager, plan);
        physicalOperator.Begin();
        physicalOperator.Close();
    }

    private DBManager buildDbManager() throws DBException {
        HashMap<String, Integer> fileOffsets = new HashMap<>();
        DiskManager diskManager = new DiskManager(tempDir.toString(), fileOffsets);
        IntFunction<edu.sustech.cs307.storage.replacer.PageReplacer> replacerFactory = ClockReplacer::new;
        BufferPool bufferPool = new BufferPool(16, diskManager, replacerFactory.apply(16));
        RecordManager recordManager = new RecordManager(diskManager, bufferPool);
        MetaManager metaManager = new MetaManager(tempDir.resolve("meta").toString());
        return new DBManager(diskManager, bufferPool, recordManager, metaManager, null, replacerFactory);
    }
}
