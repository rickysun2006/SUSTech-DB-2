package edu.sustech.cs307.system;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.function.IntFunction;

import org.pmw.tinylog.Logger;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.meta.ColumnMeta;
import edu.sustech.cs307.meta.MetaManager;
import edu.sustech.cs307.meta.TableMeta;
import edu.sustech.cs307.record.RecordFileHandle;
import edu.sustech.cs307.storage.BufferPool;
import edu.sustech.cs307.storage.DiskManager;
import edu.sustech.cs307.storage.replacer.ClockReplacer;
import edu.sustech.cs307.storage.replacer.PageReplacer;
import edu.sustech.cs307.value.Value;
import edu.sustech.cs307.value.ValueType;

/**
 * 数据库管理器（DBManager）——整个引擎的<b>门面（Facade）</b>，统一协调各子系统。
 *
 * <p><b>子系统组成（答辩架构图）：</b></p>
 * <pre>
 *                    DBManager
 *                        │
 *     ┌──────────────────┼──────────────────┐
 *     │                  │                  │
 * MetaManager      DiskManager         BufferPool
 * (表/列/索引元数据)  (磁盘 I/O)      (页缓存+LRU/Clock)
 *     │                  │                  │
 *     └──────── RecordManager ──────────────┘
 *              (表 data 文件+记录)
 *                        │
 *              TransactionManager (Task 4 快照事务)
 *                        │
 *                 IndexManager (B+ 树索引)
 * </pre>
 *
 * <p><b>典型调用链：</b></p>
 * <ul>
 *   <li>createTable → MetaManager.createTable + RecordManager.CreateFile</li>
 *   <li>INSERT → RecordFileHandle.InsertRecord + IndexManager.onInsert</li>
 *   <li>BEGIN/COMMIT → TransactionManager → persistRuntimeState / restoreFromSnapshot</li>
 *   <li>closeDBManager → FlushAllPages + dump_disk_manager_meta + saveToJson</li>
 * </ul>
 *
 * @see TransactionManager
 * @see RecordManager
 * @see BufferPool
 * @see DiskManager
 */
public class DBManager {
    /** 表结构、列、索引等逻辑元数据。 */
    private final MetaManager metaManager;
    /** 磁盘文件读写与页分配。 */
    private final DiskManager diskManager;
    /** 内存页缓存（pin/unpin、LRU 淘汰）。 */
    private final BufferPool bufferPool;
    /** 表 data 文件的记录级操作。 */
    private final RecordManager recordManager;
    /** 基于快照的事务控制（Task 4）。 */
    private TransactionManager transactionManager;
    /** 替换策略工厂，默认 ClockReplacer。 */
    private final IntFunction<PageReplacer> replacerFactory;
    /** B+ 树索引管理与维护。 */
    private final IndexManager indexManager;

    public DBManager(DiskManager diskManager, BufferPool bufferPool, RecordManager recordManager,
                     MetaManager metaManager) {
        this(diskManager, bufferPool, recordManager, metaManager, null, ClockReplacer::new);
    }

    public DBManager(DiskManager diskManager, BufferPool bufferPool, RecordManager recordManager,
                     MetaManager metaManager, TransactionManager transactionManager,
                     IntFunction<PageReplacer> replacerFactory) {
        this.diskManager = diskManager;
        this.bufferPool = bufferPool;
        this.recordManager = recordManager;
        this.metaManager = metaManager;
        this.replacerFactory = replacerFactory;
        this.transactionManager = transactionManager == null ? new TransactionManager(this) : transactionManager;
        this.indexManager = new IndexManager(this);
        try {
            this.indexManager.loadIndexes();
        } catch (DBException e) {
            throw new RuntimeException("Failed to load indexes: " + e.getMessage(), e);
        }
    }

    public IndexManager getIndexManager() {
        return indexManager;
    }

    public TransactionManager getTransactionManager() {
        return transactionManager;
    }

    public void setTransactionManager(TransactionManager transactionManager) {
        this.transactionManager = transactionManager;
    }

    public BufferPool getBufferPool() {
        return bufferPool;
    }

    public RecordManager getRecordManager() {
        return recordManager;
    }

    public DiskManager getDiskManager() {
        return diskManager;
    }

    public MetaManager getMetaManager() {
        return metaManager;
    }

    public boolean isDirExists(String dir) {
        File file = new File(dir);
        return file.exists() && file.isDirectory();
    }

    /** 在日志中列出所有表名。 */
    public void showTables() {
        Logger.info("Tables");
        Logger.info("---------------------------");
        for (String tableName : metaManager.getTableNames()) {
            Logger.info(tableName);
        }
        Logger.info("---------------------------");
    }

    /** 打印指定表的列名与类型（DESC TABLE）。 */
    public void descTable(String table_name) {
        try {
            TableMeta tableMeta = metaManager.getTable(table_name);
            Logger.info("| Field | Type |");
            Logger.info("-----------------");
            for (ColumnMeta col : tableMeta.columns_list) {
                String typeStr = col.type.toString().toLowerCase();
                if (typeStr.equals("integer")) typeStr = "int";
                Logger.info(String.format("| %-5s | %-4s |", col.name, typeStr));
            }
            Logger.info("-----------------");
        } catch (DBException e) {
            Logger.error("Error: " + e.getMessage());
        }
    }

    /**
     * 创建新表：同时建立逻辑元数据与物理 storage。
     *
     * <p>流程：MetaManager.createTable → 创建表目录 → 计算 record_size（各列 len 之和）
     * → RecordManager.CreateFile 初始化 data 文件。</p>
     */
    public void createTable(String table_name, ArrayList<ColumnMeta> columns) throws DBException {
        TableMeta tableMeta = new TableMeta(
                table_name, columns);
        metaManager.createTable(tableMeta);
        String table_folder = String.format("%s/%s", diskManager.getCurrentDir(), table_name);
        File file_folder = new File(table_folder);
        if (!file_folder.exists()) {
            file_folder.mkdirs();
        }
        int record_size = 0;
        for (var col : columns) {
            record_size += col.len;
        }
        String data_file = String.format("%s/%s", table_name, "data");
        recordManager.CreateFile(data_file, record_size);
    }

    /**
     * 删除表：drop 索引 → drop 元数据 → 清缓冲池缓存 → 递归删表目录。
     */
    public void dropTable(String table_name) throws DBException {
        indexManager.dropIndexesForTable(table_name);
        metaManager.dropTable(table_name);
        String data_file = String.format("%s/%s", table_name, "data");
        bufferPool.DeleteAllPages(data_file);
        
        String table_folder = String.format("%s/%s", diskManager.getCurrentDir(), table_name);
        File file_folder = new File(table_folder);
        if (file_folder.exists()) {
            deleteDirectory(file_folder);
        }
        Logger.info("Successfully dropped table: {}", table_name);
    }

    /** 递归删除目录及其全部内容。 */
    private void deleteDirectory(File file) throws DBException {
        if (file.isDirectory()) {
            File[] entries = file.listFiles();
            if (entries != null) {
                for (File entry : entries) {
                    deleteDirectory(entry);
                }
            }
        }
        if (!file.delete()) {
            throw new DBException(ExceptionTypes.BadIOError("File deletion failed: " + file.getAbsolutePath()));
        }
    }

    public boolean isTableExists(String table) {
        return metaManager.getTableNames().contains(table);
    }

    /**
     * 关闭数据库：刷全部脏页 → 持久化 disk_manager_meta → 保存 meta JSON。
     */
    public void closeDBManager() throws DBException {
        this.bufferPool.FlushAllPages(null);
        DiskManager.dump_disk_manager_meta(this.diskManager);
        this.metaManager.saveToJson();
    }

    // ---- 事务 API（委托 TransactionManager）----

    public void beginTransaction() throws DBException {
        transactionManager.begin();
    }

    public void commitTransaction() throws DBException {
        transactionManager.commit();
    }

    public void rollbackTransaction() throws DBException {
        transactionManager.rollback();
    }

    public void createSavepoint(String savepointName) throws DBException {
        transactionManager.savepoint(savepointName);
    }

    public void rollbackToSavepoint(String savepointName) throws DBException {
        transactionManager.rollbackToSavepoint(savepointName);
    }

    public void releaseSavepoint(String savepointName) throws DBException {
        transactionManager.releaseSavepoint(savepointName);
    }

    /**
     * 从快照目录恢复整库状态（ROLLBACK / ROLLBACK TO SAVEPOINT 的核心）。
     *
     * <p><b>恢复步骤：</b></p>
     * <ol>
     *   <li>bufferPool.clearAllPages() — 丢弃所有内存缓存</li>
     *   <li>清空 DB 根目录内容</li>
     *   <li>将 snapshotDir 复制回 DB 根目录</li>
     *   <li>reload filePages 元数据、meta JSON、重建内存索引</li>
     * </ol>
     */
    public void restoreFromSnapshot(Path snapshotDir) throws DBException {
        bufferPool.clearAllPages();
        Path dbRoot = Path.of(diskManager.getCurrentDir());
        deleteDirectoryContents(dbRoot);
        try {
            copyDirectoryContents(snapshotDir, dbRoot);
        } catch (IOException e) {
            throw new DBException(ExceptionTypes.BadIOError(e.getMessage()));
        }
        diskManager.reloadFilePagesFromDisk();
        metaManager.reloadFromJson();
        indexManager.loadIndexes();
    }

    public void createIndex(String indexName, String tableName, String columnName) throws DBException {
        indexManager.createIndex(indexName, tableName, columnName);
    }

    public void dropIndex(String indexName) throws DBException {
        indexManager.dropIndex(indexName);
    }

    public void showIndex(String indexName) throws DBException {
        indexManager.printIndex(indexName);
    }

    public void addColumn(String tableName, String columnName, ValueType type) throws DBException {
        TableMeta tableMeta = metaManager.getTable(tableName);
        int offset = 0;
        for (ColumnMeta column : tableMeta.columns_list) {
            offset += column.len;
        }
        int len = columnLength(type);
        ColumnMeta columnMeta = new ColumnMeta(tableName, columnName, type, len, offset);
        metaManager.addColumnInTable(tableName, columnMeta);
        updateRecordSize(tableName, offset + len);
    }

    public void dropColumn(String tableName, String columnName) throws DBException {
        TableMeta tableMeta = metaManager.getTable(tableName);
        indexManager.dropIndexesOnColumn(tableName, columnName);
        metaManager.dropColumnInTable(tableName, columnName);
        int recordSize = 0;
        for (ColumnMeta column : tableMeta.columns_list) {
            recordSize += column.len;
        }
        if (recordSize > 0) {
            updateRecordSize(tableName, recordSize);
        }
    }

    private int columnLength(ValueType type) throws DBException {
        return switch (type) {
            case INTEGER -> Value.INT_SIZE;
            case FLOAT -> Value.FLOAT_SIZE;
            case CHAR -> Value.CHAR_SIZE;
            case UNKNOWN -> throw new DBException(ExceptionTypes.UnsupportedValueType(type));
        };
    }

    /** 更新 data 文件头中的 record_size（ALTER TABLE 增删列后）。 */
    private void updateRecordSize(String tableName, int recordSize) throws DBException {
        try {
            RecordFileHandle fileHandle = recordManager.OpenFile(tableName);
            fileHandle.getFileHeader().setRecordSize(recordSize);
            recordManager.CloseFile(fileHandle);
        } catch (DBException ignored) {
            // 表 data 文件可能尚未创建
        }
    }

    /**
     * 持久化运行时状态——COMMIT 前与创建快照前调用。
     *
     * <p>刷缓冲池全部页 + dump disk_manager_meta + 保存 meta JSON，
     * 保证快照/提交时磁盘与内存元数据一致。</p>
     */
    public void persistRuntimeState() throws DBException {
        this.bufferPool.FlushAllPages("");
        DiskManager.dump_disk_manager_meta(this.diskManager);
        this.metaManager.saveToJson();
    }

    /** 删除目录下所有直接子项（保留根目录本身）。 */
    private void deleteDirectoryContents(Path root) throws DBException {
        if (!Files.exists(root)) {
            return;
        }
        try (var paths = Files.list(root)) {
            for (Path path : paths.toList()) {
                deletePathRecursively(path);
            }
        } catch (IOException e) {
            throw new DBException(ExceptionTypes.BadIOError(e.getMessage()));
        }
    }

    private void deletePathRecursively(Path path) throws DBException {
        try {
            if (Files.isDirectory(path)) {
                try (var children = Files.list(path)) {
                    for (Path child : children.toList()) {
                        deletePathRecursively(child);
                    }
                }
            }
            Files.deleteIfExists(path);
        } catch (IOException e) {
            throw new DBException(ExceptionTypes.BadIOError(e.getMessage()));
        }
    }

    /** 递归复制目录树（快照创建/恢复共用逻辑）。 */
    private void copyDirectoryContents(Path sourceRoot, Path targetRoot) throws IOException {
        if (!Files.exists(sourceRoot)) {
            Files.createDirectories(targetRoot);
            return;
        }
        Files.createDirectories(targetRoot);
        try (var paths = Files.walk(sourceRoot)) {
            for (Path source : paths.toList()) {
                Path relative = sourceRoot.relativize(source);
                Path target = targetRoot.resolve(relative);
                if (Files.isDirectory(source)) {
                    Files.createDirectories(target);
                } else {
                    Files.createDirectories(target.getParent());
                    Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
                }
            }
        }
    }
}
