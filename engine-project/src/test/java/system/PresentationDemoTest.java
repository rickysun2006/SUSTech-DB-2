package system;

import edu.sustech.cs307.DemoRunner;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class PresentationDemoTest {

    @Test
    void presentationSqlContainsAtLeastThirtyRows() throws Exception {
        Path sqlFile = Path.of("demo/presentation.sql");
        List<String> statements = DemoRunner.loadStatements(sqlFile);

        String bulkInsert = statements.stream()
                .filter(sql -> sql.toUpperCase().contains("INSERT INTO T"))
                .findFirst()
                .orElseThrow();
        long valueTuples = bulkInsert.chars().filter(ch -> ch == '(').count();
        assertThat(valueTuples).isGreaterThanOrEqualTo(30);
    }

    @Test
    void demoRunnerExecutesPresentationScript() {
        assertThatCode(() -> DemoRunner.main(new String[] {
                "demo/presentation.sql",
                "--db", "target/demo-db"
        })).doesNotThrowAnyException();
    }
}
