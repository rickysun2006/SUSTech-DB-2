package system;

import edu.sustech.cs307.DemoRunner;
import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.logicalOperator.LogicalOperator;
import edu.sustech.cs307.optimizer.LogicalPlanner;
import edu.sustech.cs307.optimizer.PhysicalPlanner;
import edu.sustech.cs307.physicalOperator.PhysicalOperator;
import edu.sustech.cs307.system.DBManager;
import edu.sustech.cs307.tuple.Tuple;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class DefenseSeedTest {

    @TempDir
    Path tempDir;

    @Test
    void defenseSeedProducesFixedBaseline() throws Exception {
        Path dbRoot = tempDir.resolve("defense-db");
        DemoRunner.bootstrapDefenseDatabase(dbRoot);

        DBManager dbManager = DemoRunner.createDbManager(dbRoot);
        assertThat(scalarLong(dbManager, "SELECT count(*) FROM t WHERE t.age >= 18 AND t.gpa >= 3.0")).isEqualTo(31L);
        assertThat(scalarLong(dbManager, "SELECT max(t.age) FROM t")).isEqualTo(21L);
        dbManager.closeDBManager();
    }

    private static Long scalarLong(DBManager dbManager, String sql) throws DBException {
        LogicalOperator plan = LogicalPlanner.resolveAndPlan(dbManager, sql);
        PhysicalOperator op = PhysicalPlanner.generateOperator(dbManager, plan);
        op.Begin();
        op.Next();
        Tuple tuple = op.Current();
        op.Close();
        return (Long) tuple.getValues()[0].value;
    }
}
