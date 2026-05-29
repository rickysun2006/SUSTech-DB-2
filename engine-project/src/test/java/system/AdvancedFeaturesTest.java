package system;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.logicalOperator.LogicalOperator;
import edu.sustech.cs307.meta.MetaManager;
import edu.sustech.cs307.meta.TableMeta;
import edu.sustech.cs307.optimizer.LogicalPlanner;
import edu.sustech.cs307.optimizer.PhysicalPlanner;
import edu.sustech.cs307.physicalOperator.PhysicalOperator;
import edu.sustech.cs307.storage.BufferPool;
import edu.sustech.cs307.storage.DiskManager;
import edu.sustech.cs307.storage.replacer.ClockReplacer;
import edu.sustech.cs307.storage.replacer.PageReplacer;
import edu.sustech.cs307.system.DBManager;
import edu.sustech.cs307.system.RecordManager;
import edu.sustech.cs307.system.TransactionManager;
import edu.sustech.cs307.tuple.Tuple;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.function.IntFunction;

import static org.assertj.core.api.Assertions.assertThat;

class AdvancedFeaturesTest {

    @TempDir
    Path tempDir;

    private DBManager dbManager;

    @BeforeEach
    void setUp() throws DBException {
        dbManager = buildDbManager();
        seedTables();
    }

    @Test
    void inWithConstantListFiltersRows() throws DBException {
        List<Long> ids = selectLongColumn("SELECT t.id FROM t WHERE t.id IN (2, 4, 6)");
        assertThat(ids).containsExactly(2L, 4L, 6L);
    }

    @Test
    void notInWithConstantListFiltersRows() throws DBException {
        List<Long> ids = selectLongColumn("SELECT t.id FROM t WHERE t.id NOT IN (2, 4, 6)");
        assertThat(ids).containsExactly(1L, 3L, 5L);
    }

    @Test
    void inWithSubqueryFiltersRows() throws DBException {
        executeStatement("CREATE TABLE t2 (id int, tag char)");
        executeStatement("INSERT INTO t2 VALUES (2, 'x'), (5, 'y')");

        List<Long> ids = selectLongColumn("SELECT t.id FROM t WHERE t.id IN (SELECT t2.id FROM t2)");
        assertThat(ids).containsExactly(2L, 5L);
    }

    @Test
    void existsWithCorrelatedSubqueryFiltersRows() throws DBException {
        executeStatement("CREATE TABLE t2 (id int, age int)");
        executeStatement("INSERT INTO t2 VALUES (1, 18), (4, 19)");

        List<Long> ids = selectLongColumn(
                "SELECT t.id FROM t WHERE EXISTS (SELECT 1 FROM t2 WHERE t2.id = t.id)");
        assertThat(ids).containsExactly(1L, 4L);
    }

    @Test
    void notExistsFiltersRows() throws DBException {
        executeStatement("CREATE TABLE t2 (id int)");
        executeStatement("INSERT INTO t2 VALUES (1), (3), (5)");

        List<Long> ids = selectLongColumn(
                "SELECT t.id FROM t WHERE NOT EXISTS (SELECT 1 FROM t2 WHERE t2.id = t.id)");
        assertThat(ids).containsExactly(2L, 4L, 6L);
    }

    @Test
    void alterTableAddAndDropColumnUpdatesMetadata() throws DBException {
        executeStatement("ALTER TABLE t ADD COLUMN score int");
        TableMeta tableMeta = dbManager.getMetaManager().getTable("t");
        assertThat(tableMeta.hasColumn("score")).isTrue();
        assertThat(tableMeta.columns_list).extracting(column -> column.name)
                .containsExactly("id", "name", "age", "gpa", "score");

        executeStatement("ALTER TABLE t DROP COLUMN score");
        tableMeta = dbManager.getMetaManager().getTable("t");
        assertThat(tableMeta.hasColumn("score")).isFalse();
        assertThat(tableMeta.columns_list).hasSize(4);
    }

    private void seedTables() throws DBException {
        executeStatement("CREATE TABLE t (id int, name char, age int, gpa float)");
        executeStatement("INSERT INTO t (id, name, age, gpa) VALUES (1, 'a', 18, 3.6)");
        executeStatement("INSERT INTO t (id, name, age, gpa) VALUES (2, 'b', 19, 3.65)");
        executeStatement("INSERT INTO t (id, name, age, gpa) VALUES (3, 'abb', 18, 3.86)");
        executeStatement("INSERT INTO t (id, name, age, gpa) VALUES (4, 'abc', 19, 2.34)");
        executeStatement("INSERT INTO t (id, name, age, gpa) VALUES (5, 'ef', 20, 3.25)");
        executeStatement("INSERT INTO t (id, name, age, gpa) VALUES (6, 'bbc', 21, 3.2)");
    }

    private List<Long> selectLongColumn(String sql) throws DBException {
        LogicalOperator logicalOperator = LogicalPlanner.resolveAndPlan(dbManager, sql);
        PhysicalOperator physicalOperator = PhysicalPlanner.generateOperator(dbManager, logicalOperator);
        List<Long> values = new ArrayList<>();
        physicalOperator.Begin();
        while (physicalOperator.hasNext()) {
            physicalOperator.Next();
            Tuple tuple = physicalOperator.Current();
            values.add((Long) tuple.getValues()[0].value);
        }
        physicalOperator.Close();
        return values;
    }

    private void executeStatement(String sql) throws DBException {
        LogicalOperator logicalOperator = LogicalPlanner.resolveAndPlan(dbManager, sql);
        if (logicalOperator == null) {
            return;
        }
        PhysicalOperator physicalOperator = PhysicalPlanner.generateOperator(dbManager, logicalOperator);
        physicalOperator.Begin();
        while (physicalOperator.hasNext()) {
            physicalOperator.Next();
            physicalOperator.Current();
        }
        physicalOperator.Close();
        dbManager.getBufferPool().FlushAllPages("");
    }

    private DBManager buildDbManager() throws DBException {
        HashMap<String, Integer> fileOffsets = new HashMap<>();
        DiskManager diskManager = new DiskManager(tempDir.toString(), fileOffsets);
        IntFunction<PageReplacer> replacerFactory = ClockReplacer::new;
        BufferPool bufferPool = new BufferPool(16, diskManager, replacerFactory.apply(16));
        RecordManager recordManager = new RecordManager(diskManager, bufferPool);
        MetaManager metaManager = new MetaManager(tempDir.resolve("meta").toString());
        DBManager manager = new DBManager(diskManager, bufferPool, recordManager, metaManager, null,
                replacerFactory);
        manager.setTransactionManager(new TransactionManager(manager));
        return manager;
    }
}
