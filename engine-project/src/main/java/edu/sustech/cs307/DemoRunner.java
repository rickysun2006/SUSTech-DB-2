package edu.sustech.cs307;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.logicalOperator.LogicalOperator;
import edu.sustech.cs307.meta.ColumnMeta;
import edu.sustech.cs307.meta.MetaManager;
import edu.sustech.cs307.optimizer.LogicalPlanner;
import edu.sustech.cs307.optimizer.PhysicalPlanner;
import edu.sustech.cs307.physicalOperator.PhysicalOperator;
import edu.sustech.cs307.storage.BufferPool;
import edu.sustech.cs307.storage.DiskManager;
import edu.sustech.cs307.tuple.Tuple;
import org.apache.commons.lang3.StringUtils;
import org.pmw.tinylog.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Batch runner for {@code demo/presentation.sql}. Useful for rehearsal and smoke testing before presentation.
 *
 * Usage:
 *   mvn -q compile exec:java -Dexec.mainClass=edu.sustech.cs307.DemoRunner
 */
public class DemoRunner {
    public static final String DB_NAME = DBEntry.DB_NAME;

    public static void main(String[] args) throws Exception {
        Logger.getConfiguration().formatPattern("{date: HH:mm:ss.SSS} {level}: {message}").activate();
        Path sqlFile = Path.of("demo/presentation.sql");
        Path dbRoot = Path.of(DB_NAME);
        boolean fresh = true;
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if ("--no-fresh".equals(arg)) {
                fresh = false;
            } else if ("--db".equals(arg) && i + 1 < args.length) {
                dbRoot = Path.of(args[++i]);
            } else if (!arg.startsWith("--")) {
                sqlFile = Path.of(arg);
            }
        }

        if (fresh) {
            resetDatabase(dbRoot);
        }

        Map<String, Integer> diskManagerMeta = new HashMap<>(DiskManager.read_disk_manager_meta());
        DiskManager diskManager = new DiskManager(dbRoot.toString(), diskManagerMeta);
        BufferPool bufferPool = new BufferPool(DBEntry.POOL_SIZE, diskManager);
        var recordManager = new edu.sustech.cs307.system.RecordManager(diskManager, bufferPool);
        MetaManager metaManager = new MetaManager(dbRoot.resolve("meta").toString());
        var dbManager = new edu.sustech.cs307.system.DBManager(diskManager, bufferPool, recordManager, metaManager);

        Logger.info("Running demo script: {}", sqlFile.toAbsolutePath());
        List<String> statements = loadStatements(sqlFile);
        int index = 1;
        for (String sql : statements) {
            Logger.info("");
            Logger.info(">>> [{}] {}", index++, sql);
            executeStatement(dbManager, sql);
        }
        dbManager.closeDBManager();
        Logger.info("");
        Logger.info("Demo script finished successfully ({} statements).", statements.size());
    }

    static void executeStatement(edu.sustech.cs307.system.DBManager dbManager, String sql) throws DBException {
        LogicalOperator operator = LogicalPlanner.resolveAndPlan(dbManager, sql);
        if (operator == null) {
            return;
        }
        PhysicalOperator physicalOperator = PhysicalPlanner.generateOperator(dbManager, operator);
        Logger.info(getStartEndLine(physicalOperator.outputSchema().size(), true));
        Logger.info(getHeaderString(physicalOperator.outputSchema()));
        Logger.info(getSperator(physicalOperator.outputSchema().size()));
        physicalOperator.Begin();
        while (physicalOperator.hasNext()) {
            physicalOperator.Next();
            Tuple tuple = physicalOperator.Current();
            Logger.info(getRecordString(tuple));
            Logger.info(getSperator(physicalOperator.outputSchema().size()));
        }
        physicalOperator.Close();
        dbManager.getBufferPool().FlushAllPages("");
    }

    public static List<String> loadStatements(Path sqlFile) throws IOException {
        String content = Files.readString(sqlFile);
        List<String> statements = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String line : content.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("--")) {
                continue;
            }
            current.append(line).append(' ');
            if (trimmed.endsWith(";")) {
                String sql = current.toString().trim();
                if (sql.endsWith(";")) {
                    sql = sql.substring(0, sql.length() - 1).trim();
                }
                if (!sql.isEmpty()) {
                    statements.add(sql);
                }
                current.setLength(0);
            }
        }
        if (!current.isEmpty()) {
            String sql = current.toString().trim();
            if (!sql.isEmpty()) {
                statements.add(sql);
            }
        }
        return statements;
    }

    public static void resetDatabase(Path dbRoot) throws IOException {
        if (!Files.exists(dbRoot)) {
            Files.createDirectories(dbRoot);
            return;
        }
        try (Stream<Path> paths = Files.walk(dbRoot)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            });
        }
        Files.createDirectories(dbRoot);
    }

    private static String getHeaderString(ArrayList<ColumnMeta> columnMetas) {
        StringBuilder header = new StringBuilder("|");
        for (var entry : columnMetas) {
            String tabcol = String.format("%s.%s", entry.tableName, entry.name);
            String centeredText = StringUtils.center(tabcol, 15, ' ');
            header.append(centeredText).append("|");
        }
        return header.toString();
    }

    private static String getRecordString(Tuple tuple) throws DBException {
        StringBuilder tupleString = new StringBuilder("|");
        for (var entry : tuple.getValues()) {
            String centeredText = StringUtils.center(String.format("%s", entry), 15, ' ');
            tupleString.append(centeredText).append("|");
        }
        return tupleString.toString();
    }

    private static String getSperator(int width) {
        StringBuilder line = new StringBuilder("+");
        for (int i = 0; i < width; i++) {
            line.append("───────────────");
            line.append("+");
        }
        return line.toString();
    }

    private static String getStartEndLine(int width, boolean header) {
        StringBuilder endLine = header ? new StringBuilder("┌") : new StringBuilder("└");
        for (int i = 0; i < width; i++) {
            endLine.append("───────────────");
            endLine.append(header ? "┐" : "┘");
        }
        return endLine.toString();
    }
}
