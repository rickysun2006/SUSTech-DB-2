package system;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.logicalOperator.LogicalOperator;
import edu.sustech.cs307.logicalOperator.PlanPrinter;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.function.IntFunction;

import static org.assertj.core.api.Assertions.assertThat;

class AggregateOrderByTest {

    @TempDir
    Path tempDir;

    private DBManager dbManager;

    @BeforeEach
    void setUp() throws DBException {
        dbManager = buildDbManager();
        seedTables();
    }

    @Test
    @DisplayName("MAX 无 GROUP BY 应返回最大值")
    void testMaxWithoutGroupBy() throws DBException {
        Long maxAge = selectSingleLong("SELECT max(t.age) FROM t");
        assertThat(maxAge).isEqualTo(21L);
    }

    @Test
    @DisplayName("MIN + WHERE 应返回过滤后的最小值")
    void testMinWithWhere() throws DBException {
        Double minGpa = selectSingleDouble("SELECT min(t.gpa) FROM t WHERE t.age > 18");
        assertThat(minGpa).isEqualTo(2.34);
    }

    @Test
    @DisplayName("GROUP BY + COUNT 应返回每组计数")
    void testGroupByCount() throws DBException {
        List<String> rows = selectRows("SELECT t.age, count(*) FROM t GROUP BY t.age");
        assertThat(rows).containsExactly("18,2", "19,2", "20,1", "21,1");
    }

    @Test
    @DisplayName("GROUP BY + MAX 应返回每组最大值")
    void testGroupByMax() throws DBException {
        List<String> rows = selectRows("SELECT t.age, max(t.gpa) FROM t GROUP BY t.age");
        assertThat(rows).containsExactly("18,3.86", "19,3.65", "20,3.25", "21,3.2");
    }

    @Test
    @DisplayName("ORDER BY DESC 应降序排列")
    void testOrderByDesc() throws DBException {
        List<Long> ids = selectLongColumn("SELECT t.id FROM t ORDER BY t.id DESC");
        assertThat(ids).containsExactly(6L, 5L, 4L, 3L, 2L, 1L);
    }

    @Test
    @DisplayName("GROUP BY + ORDER BY 应分组后有序输出")
    void testGroupByWithOrderBy() throws DBException {
        List<String> rows = selectRows(
                "SELECT t.age, max(t.gpa) FROM t GROUP BY t.age ORDER BY t.age");
        assertThat(rows).containsExactly("18,3.86", "19,3.65", "20,3.25", "21,3.2");
    }

    @Test
    @DisplayName("EXPLAIN 聚合查询应包含 AggregateOperator")
    void testExplainAggregatePlan() throws DBException {
        LogicalOperator plan = LogicalPlanner.resolveAndPlan(dbManager,
                "SELECT t.age, max(t.gpa) FROM t GROUP BY t.age ORDER BY t.age");
        List<String> lines = PlanPrinter.formatPlan(plan);

        assertThat(lines).anyMatch(line -> line.contains("AggregateOperator"));
        assertThat(lines).anyMatch(line -> line.contains("SortOperator"));
        assertThat(lines).anyMatch(line -> line.contains("groupBy="));
    }

    private void seedTables() throws DBException {
        executeStatement(dbManager, "CREATE TABLE t (id int, name char, age int, gpa float)");
        executeStatement(dbManager, "INSERT INTO t (id, name, age, gpa) VALUES (1, 'a', 18, 3.6)");
        executeStatement(dbManager, "INSERT INTO t (id, name, age, gpa) VALUES (2, 'b', 19, 3.65)");
        executeStatement(dbManager, "INSERT INTO t (id, name, age, gpa) VALUES (3, 'abb', 18, 3.86)");
        executeStatement(dbManager, "INSERT INTO t (id, name, age, gpa) VALUES (4, 'abc', 19, 2.34)");
        executeStatement(dbManager, "INSERT INTO t (id, name, age, gpa) VALUES (5, 'ef', 20, 3.25)");
        executeStatement(dbManager, "INSERT INTO t (id, name, age, gpa) VALUES (6, 'bbc', 21, 3.2)");
    }

    private Long selectSingleLong(String sql) throws DBException {
        Tuple tuple = selectFirstTuple(sql);
        return (Long) tuple.getValues()[0].value;
    }

    private Double selectSingleDouble(String sql) throws DBException {
        Tuple tuple = selectFirstTuple(sql);
        return (Double) tuple.getValues()[0].value;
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

    private List<String> selectRows(String sql) throws DBException {
        LogicalOperator logicalOperator = LogicalPlanner.resolveAndPlan(dbManager, sql);
        PhysicalOperator physicalOperator = PhysicalPlanner.generateOperator(dbManager, logicalOperator);
        List<String> rows = new ArrayList<>();
        physicalOperator.Begin();
        while (physicalOperator.hasNext()) {
            physicalOperator.Next();
            Tuple tuple = physicalOperator.Current();
            Value[] values = tuple.getValues();
            rows.add(formatValue(values[0]) + "," + formatValue(values[1]));
        }
        physicalOperator.Close();
        return rows;
    }

    private Tuple selectFirstTuple(String sql) throws DBException {
        LogicalOperator logicalOperator = LogicalPlanner.resolveAndPlan(dbManager, sql);
        PhysicalOperator physicalOperator = PhysicalPlanner.generateOperator(dbManager, logicalOperator);
        physicalOperator.Begin();
        assertThat(physicalOperator.hasNext()).isTrue();
        physicalOperator.Next();
        Tuple tuple = physicalOperator.Current();
        physicalOperator.Close();
        return tuple;
    }

    private String formatValue(Value value) {
        if (value.type == ValueType.INTEGER) {
            return Long.toString((Long) value.value);
        }
        if (value.type == ValueType.FLOAT) {
            return Double.toString((Double) value.value);
        }
        return value.value.toString();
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

    private void executeStatement(DBManager manager, String sql) throws DBException {
        LogicalOperator logicalOperator = LogicalPlanner.resolveAndPlan(manager, sql);
        if (logicalOperator == null) {
            return;
        }
        PhysicalOperator physicalOperator = PhysicalPlanner.generateOperator(manager, logicalOperator);
        physicalOperator.Begin();
        while (physicalOperator.hasNext()) {
            physicalOperator.Next();
            physicalOperator.Current();
        }
        physicalOperator.Close();
        manager.getBufferPool().FlushAllPages("");
    }
}
