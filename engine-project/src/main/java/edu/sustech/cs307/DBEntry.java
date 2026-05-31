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
import edu.sustech.cs307.system.DBManager;
import edu.sustech.cs307.system.RecordManager;
import edu.sustech.cs307.system.TransactionManager;
import edu.sustech.cs307.tuple.Tuple;

import org.apache.commons.lang3.StringUtils;
import org.jline.reader.LineReader;
import org.jline.reader.LineReaderBuilder;
import org.jline.terminal.TerminalBuilder;
import org.pmw.tinylog.Logger;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * CS307 数据库引擎的交互式命令行入口（CLI）。
 * <p>
 * 【答辩要点 — 整体执行链路】
 * 用户输入一条 SQL 后，本类负责串联整条流水线：
 * <ol>
 *   <li><b>LogicalPlanner.resolveAndPlan</b>：解析 SQL，生成<b>逻辑算子树</b>（描述"做什么"，不涉及具体算法）。</li>
 *   <li><b>PhysicalPlanner.generateOperator</b>：把逻辑树递归翻译成<b>物理算子树</b>（描述"怎么做"，如 SeqScan / NestedLoopJoin）。</li>
 *   <li><b>Volcano 迭代器模型</b>：对物理根算子调用 Begin → 循环 (hasNext → Next → Current) → Close，
 *       由上层"拉取"下层元组，最终在本类格式化成表格输出。</li>
 *   <li><b>BufferPool.FlushAllPages</b>：每条 SQL 执行完后刷脏页，保证数据持久化到 CS307-DB/ 目录。</li>
 * </ol>
 * <p>
 * 【答辩要点 — 启动时初始化的子系统】
 * DiskManager（磁盘页读写）→ BufferPool（页缓存 + LRU 置换，Task 1）→
 * RecordManager（表数据文件）→ MetaManager（表/索引元数据 JSON）→ DBManager（统一门面，含 TransactionManager，Task 4）。
 */
public class DBEntry {
    /** 数据库目录名，所有表数据与元数据存放在 {@code CS307-DB/} 下 */
    public static final String DB_NAME = "CS307-DB";

    /**
     * 缓冲池可容纳的<b>帧（frame）数量</b>。
     * 每帧对应内存中一个 4KB 页缓存槽位。
     * 256 × 512 = 131072 帧，约 512MB（注释中的估算基于每页 4KB）。
     */
    public static final int POOL_SIZE = 256 * 512;

    /** 打印 CLI 帮助信息 */
    public static void printHelp() {
        Logger.info("Type 'exit' to exit the program.");
        Logger.info("Type 'help' to see this message again.");
    }

    /**
     * 程序主入口：初始化存储与子系统，然后进入 REPL 循环读取 SQL。
     * <p>
     * 【答辩可讲】DDL（CREATE TABLE 等）在 LogicalPlanner 里直接执行 Executor 并返回 null，
     * 因此不会走到 PhysicalPlanner；只有 DML/SELECT 才会生成物理算子并迭代输出。
     */
    public static void main(String[] args) throws DBException {
        Logger.getConfiguration().formatPattern("{date: HH:mm:ss.SSS} {level}: {message}").activate();

        Logger.info("Hello, This is CS307-DB!");
        Logger.info("Initializing...");
        DBManager dbManager = null;
        try {
            // 从磁盘读取 DiskManager 元信息（各文件的页数等），再构造各子系统
            Map<String, Integer> disk_manager_meta = new HashMap<>(DiskManager.read_disk_manager_meta());
            DiskManager diskManager = new DiskManager(DB_NAME, disk_manager_meta);
            BufferPool bufferPool = new BufferPool(POOL_SIZE, diskManager);
            RecordManager recordManager = new RecordManager(diskManager, bufferPool);
            MetaManager metaManager = new MetaManager(DB_NAME + "/meta");
            dbManager = new DBManager(diskManager, bufferPool, recordManager, metaManager);
        } catch (DBException e) {
            Logger.error(e.getMessage());
            Logger.error("An error occurred during initializing. Exiting....");
            return;
        }

        String sql = "";
        boolean running = true;
        try {
            while (running) {
                // ---------- 读取用户输入 ----------
                try {
                    LineReader scanner = LineReaderBuilder.builder()
                            .terminal(
                                    TerminalBuilder
                                            .builder()
                                            .dumb(true)
                                            .build()
                            )
                            .build();
                    Logger.info("CS307-DB> ");
                    sql = scanner.readLine();
                    if (sql.equalsIgnoreCase("exit")) {
                        running = false;
                        continue;
                    } else if (sql.equalsIgnoreCase("help")) {
                        printHelp();
                        continue;
                    }
                } catch (Exception e) {
                    Logger.error(e.getMessage());
                    Logger.error("An error occurred. Exiting....");
                }

                // ---------- SQL 编译与执行 ----------
                try {
                    // 第一步：SQL → 逻辑算子树（或 DDL 直接执行完毕返回 null）
                    LogicalOperator operator = LogicalPlanner.resolveAndPlan(dbManager, sql);
                    if (operator == null) {
                        continue;
                    }

                    // 第二步：逻辑树 → 物理算子树
                    PhysicalOperator physicalOperator = PhysicalPlanner.generateOperator(dbManager, operator);
                    if (physicalOperator == null) {
                        // 某些逻辑算子无物理实现时，直接打印逻辑计划
                        Logger.info(operator);
                        continue;
                    }

                    // 第三步：打印表头，然后 Volcano 迭代输出每一行
                    Logger.info(getStartEndLine(physicalOperator.outputSchema().size(), true));
                    Logger.info(getHeaderString(physicalOperator.outputSchema()));
                    Logger.info(getSperator(physicalOperator.outputSchema().size()));
                    physicalOperator.Begin();
                    while (physicalOperator.hasNext()) {
                        physicalOperator.Next();   // 推进到下一行（内部会拉取子算子）
                        Tuple tuple = physicalOperator.Current();  // 读取当前行的列值
                        Logger.info(getRecordString(tuple));
                        Logger.info(getSperator(physicalOperator.outputSchema().size()));
                    }
                    physicalOperator.Close();

                    // 每条语句执行后刷盘，确保脏页写回 CS307-DB/
                    dbManager.getBufferPool().FlushAllPages("");
                } catch (DBException e) {
                    Logger.error(e.getMessage());
                    Logger.error("An error occurred. Please try again.");
                    Logger.error(Arrays.toString(e.getStackTrace()));
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
            // 异常退出前仍尝试持久化
            dbManager.getBufferPool().FlushAllPages("");
            Logger.error("Some error occurred. Exiting after persistdata...");
        }
    }

    /** 根据 outputSchema 生成表头行，格式：|  table.col  | ... | */
    private static String getHeaderString(ArrayList<ColumnMeta> columnMetas) {
        StringBuilder header = new StringBuilder("|");
        for (var entry : columnMetas) {
            String tabcol = String.format("%s.%s", entry.tableName, entry.name);
            String centeredText = StringUtils.center(tabcol, 15, ' ');
            header.append(centeredText).append("|");
        }
        return header.toString();
    }

    /** 把 Tuple 中各列的字符串表示格式化为表格行 */
    private static String getRecordString(Tuple tuple) throws DBException {
        StringBuilder tuple_string = new StringBuilder("|");
        for (var entry : tuple.getValues()) {
            String tabCol = String.format("%s", entry);
            String centeredText = StringUtils.center(tabCol, 15, ' ');
            tuple_string.append(centeredText).append("|");
        }
        return tuple_string.toString();
    }

    /** 生成分隔线 +---+---+ */
    private static String getSperator(int width) {
        StringBuilder line = new StringBuilder("+");
        for (int i = 0; i < width; i++) {
            line.append("───────────────");
            line.append("+");
        }
        return line.toString();
    }

    /** 生成表格顶边 ┌───┐ 或底边 └───┘ */
    private static String getStartEndLine(int width, boolean header) {
        StringBuilder end_line;
        if (header) {
            end_line = new StringBuilder("┌");
        } else {
            end_line = new StringBuilder("└");
        }
        for (int i = 0; i < width; i++) {
            end_line.append("───────────────");
            if (header) {
                end_line.append("┐");
            } else {
                end_line.append("┘");
            }
        }
        return end_line.toString();
    }
}
