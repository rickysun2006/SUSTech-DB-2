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
 * 答辩演示脚本批量执行器：按顺序跑 demo/presentation.sql 中的全部 SQL。
 * 
 * 和 DBEntry 的区别：
 * 
 *   DBEntry：交互式 REPL，用户逐条输入 SQL。
 *   DemoRunner：非交互，从文件读入多条语句，适合彩排和冒烟测试。
 * 
 * 
 * 怎么用：
 * 
 *   mvn -q compile exec:java -Dexec.mainClass=edu.sustech.cs307.DemoRunner
 *   demo/run_demo.sh   # 脚本通常带 --fresh 清空 CS307-DB 后重跑
 * 
 * 
 * 默认会先 #resetDatabase 清空数据库目录，避免旧数据导致 TABLE_ALREADY_EXIST 等错误。
 */
public class DemoRunner {
    public static final String DB_NAME = DBEntry.DB_NAME;
    public static final Path DEFENSE_SEED_FILE = Path.of("demo/defense_seed.sql");

    /**
     * 入口：可选参数 --no-fresh 保留现有库；--db path 指定库目录；--quiet 少打日志；
     * 否则第一个非 -- 参数为 SQL 文件路径。
     */
    public static void main(String[] args) throws Exception {
        Logger.getConfiguration().formatPattern("{date: HH:mm:ss.SSS} {level}: {message}").activate();
        Path sqlFile = Path.of("demo/presentation.sql");
        Path dbRoot = Path.of(DB_NAME);
        boolean fresh = true;
        boolean quiet = false;
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if ("--no-fresh".equals(arg)) {
                fresh = false;
            } else if ("--quiet".equals(arg)) {
                quiet = true;
            } else if ("--db".equals(arg) && i + 1 < args.length) {
                dbRoot = Path.of(args[++i]);
            } else if (!arg.startsWith("--")) {
                sqlFile = Path.of(arg);
            }
        }

        if (fresh) {
            resetDatabase(dbRoot);
        }

        int count = runScript(dbRoot, sqlFile, !quiet);
        if (quiet) {
            Logger.info("Defense seed loaded ({} statements).", count);
        } else {
            Logger.info("");
            Logger.info("Demo script finished successfully ({} statements).", count);
        }
    }

    /** 清空并灌入答辩固定种子数据（35 行 t + 3 行 dept，无 UPDATE/事务副作用）。 */
    public static void bootstrapDefenseDatabase(Path dbRoot) throws Exception {
        resetDatabase(dbRoot);
        runScript(dbRoot, DEFENSE_SEED_FILE, false);
    }

    public static edu.sustech.cs307.system.DBManager createDbManager(Path dbRoot) throws DBException {
        Map<String, Integer> diskManagerMeta = new HashMap<>(DiskManager.read_disk_manager_meta());
        DiskManager diskManager = new DiskManager(dbRoot.toString(), diskManagerMeta);
        BufferPool bufferPool = new BufferPool(DBEntry.POOL_SIZE, diskManager);
        var recordManager = new edu.sustech.cs307.system.RecordManager(diskManager, bufferPool);
        MetaManager metaManager = new MetaManager(dbRoot.resolve("meta").toString());
        return new edu.sustech.cs307.system.DBManager(diskManager, bufferPool, recordManager, metaManager);
    }

    public static int runScript(Path dbRoot, Path sqlFile, boolean verbose) throws Exception {
        var dbManager = createDbManager(dbRoot);
        if (verbose) {
            Logger.info("Running demo script: {}", sqlFile.toAbsolutePath());
        }
        List<String> statements = loadStatements(sqlFile);
        int index = 1;
        for (String sql : statements) {
            if (verbose) {
                Logger.info("");
                Logger.info(">>> [{}] {}", index++, sql);
            }
            executeStatement(dbManager, sql);
        }
        dbManager.closeDBManager();
        return statements.size();
    }

    /**
     * 单条 SQL 的执行路径与 DBEntry 一致：LogicalPlanner → PhysicalPlanner → 逐行执行 → FlushAllPages。
     * DDL 在 LogicalPlanner 内执行完毕，operator 为 null 时直接 return。
     */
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

    /**
     * 从 SQL 文件加载语句列表：按行读，跳过空行和 -- 注释，以分号结尾切分语句。
     */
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

    /** 递归删除 dbRoot 下所有文件/目录后重建空目录，实现"全新库" */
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
