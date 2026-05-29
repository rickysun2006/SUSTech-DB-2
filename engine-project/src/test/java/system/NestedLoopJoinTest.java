package system;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.logicalOperator.LogicalOperator;
import edu.sustech.cs307.meta.MetaManager;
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
import edu.sustech.cs307.value.Value;
import edu.sustech.cs307.value.ValueType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.function.IntFunction;

import static org.assertj.core.api.Assertions.assertThat;

class NestedLoopJoinTest {

    @TempDir
    Path tempDir;

    @Test
    void equiJoinReturnsMatchingPairs() throws DBException {
        DBManager dbManager = buildDbManager();
        seedJoinTables(dbManager);

        List<String> rows = executeSelect(dbManager,
                "SELECT t1.id, t2.name FROM t1 JOIN t2 ON t1.id = t2.id");

        assertThat(rows).containsExactly("1|a", "2|b");
    }

    @Test
    void joinWithWhereFiltersAfterJoin() throws DBException {
        DBManager dbManager = buildDbManager();
        seedJoinTables(dbManager);

        List<String> rows = executeSelect(dbManager,
                "SELECT t1.id, t2.name FROM t1 JOIN t2 ON t1.id = t2.id WHERE t1.age > 18");

        assertThat(rows).containsExactly("2|b");
    }

    @Test
    void joinWithNoMatchesReturnsEmptyResult() throws DBException {
        DBManager dbManager = buildDbManager();
        seedJoinTables(dbManager);

        List<String> rows = executeSelect(dbManager,
                "SELECT t1.id, t2.name FROM t1 JOIN t2 ON t1.id = t2.id WHERE t1.age > 100");

        assertThat(rows).isEmpty();
    }

    @Test
    void logicalPlanContainsJoinOperator() throws DBException {
        DBManager dbManager = buildDbManager();
        seedJoinTables(dbManager);

        LogicalOperator plan = LogicalPlanner.resolveAndPlan(dbManager,
                "SELECT t1.id, t2.name FROM t1 JOIN t2 ON t1.id = t2.id");

        assertThat(plan.toString()).contains("LogicalJoinOperator");
    }

    private void seedJoinTables(DBManager dbManager) throws DBException {
        executeStatement(dbManager, "CREATE TABLE t1 (id int, age int)");
        executeStatement(dbManager, "CREATE TABLE t2 (id int, name char)");
        executeStatement(dbManager, "INSERT INTO t1 (id, age) VALUES (1, 18)");
        executeStatement(dbManager, "INSERT INTO t1 (id, age) VALUES (2, 19)");
        executeStatement(dbManager, "INSERT INTO t2 (id, name) VALUES (1, 'a')");
        executeStatement(dbManager, "INSERT INTO t2 (id, name) VALUES (2, 'b')");
    }

    private DBManager buildDbManager() throws DBException {
        HashMap<String, Integer> fileOffsets = new HashMap<>();
        DiskManager diskManager = new DiskManager(tempDir.toString(), fileOffsets);
        IntFunction<PageReplacer> replacerFactory = ClockReplacer::new;
        BufferPool bufferPool = new BufferPool(16, diskManager, replacerFactory.apply(16));
        RecordManager recordManager = new RecordManager(diskManager, bufferPool);
        MetaManager metaManager = new MetaManager(tempDir.resolve("meta").toString());
        DBManager dbManager = new DBManager(diskManager, bufferPool, recordManager, metaManager, null,
                replacerFactory);
        dbManager.setTransactionManager(new TransactionManager(dbManager));
        return dbManager;
    }

    private void executeStatement(DBManager dbManager, String sql) throws DBException {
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

    private List<String> executeSelect(DBManager dbManager, String sql) throws DBException {
        LogicalOperator logicalOperator = LogicalPlanner.resolveAndPlan(dbManager, sql);
        PhysicalOperator physicalOperator = PhysicalPlanner.generateOperator(dbManager, logicalOperator);
        List<String> rows = new ArrayList<>();
        physicalOperator.Begin();
        while (physicalOperator.hasNext()) {
            physicalOperator.Next();
            Tuple tuple = physicalOperator.Current();
            rows.add(formatRow(tuple));
        }
        physicalOperator.Close();
        return rows;
    }

    private String formatRow(Tuple tuple) throws DBException {
        StringBuilder row = new StringBuilder();
        Value[] values = tuple.getValues();
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                row.append('|');
            }
            row.append(formatValue(values[i]));
        }
        return row.toString();
    }

    private String formatValue(Value value) {
        if (value == null || value.value == null) {
            return "";
        }
        if (value.type == ValueType.CHAR) {
            return value.toString().trim();
        }
        return value.value.toString();
    }
}
