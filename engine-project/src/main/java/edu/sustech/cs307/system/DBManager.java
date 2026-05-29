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

public class DBManager {
    private final MetaManager metaManager;
    /* --- --- --- */
    private final DiskManager diskManager;
    private final BufferPool bufferPool;
    private final RecordManager recordManager;
    private TransactionManager transactionManager;
    private final IntFunction<PageReplacer> replacerFactory;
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

    /**
     * Displays a formatted table listing all available tables in the database.
     * The output is presented in a bordered ASCII table format with centered table
     * names.
     * Each table name is displayed in a separate row within the ASCII borders.
     */
    public void showTables() {
        Logger.info("Tables");
        Logger.info("---------------------------");
        for (String tableName : metaManager.getTableNames()) {
            Logger.info(tableName);
        }
        Logger.info("---------------------------");
    }

    public void descTable(String table_name) {
        try {
            TableMeta tableMeta = metaManager.getTable(table_name);
            Logger.info("| Field | Type |");
            Logger.info("-----------------");
            for (ColumnMeta col : tableMeta.columns_list) {
                String typeStr = col.type.toString().toLowerCase(); // Assuming ValueType enum name matches mostly
                if (typeStr.equals("integer")) typeStr = "int";
                Logger.info(String.format("| %-5s | %-4s |", col.name, typeStr));
            }
            Logger.info("-----------------");
        } catch (DBException e) {
            Logger.error("Error: " + e.getMessage());
        }
    }

    /**
     * Creates a new table in the database with specified name and column metadata.
     * This method sets up both the table metadata and the physical storage
     * structure.
     *
     * @param table_name The name of the table to be created
     * @param columns    List of column metadata defining the table structure
     * @throws DBException If there is an error during table creation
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
     * Drops a table from the database by removing its metadata and associated
     * files.
     *
     * @param table_name The name of the table to be dropped
     * @throws DBException If the table directory does not exist or encounters IO
     *                     errors during deletion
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

    /**
     * Recursively deletes a directory and all its contents.
     * If the given file is a directory, it first deletes all its entries
     * recursively.
     * Finally deletes the file/directory itself.
     *
     * @param file The file or directory to be deleted
     * @throws IOException If deletion of any file or directory fails
     */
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

    /**
     * Checks if a table exists in the database.
     *
     * @param table the name of the table to check
     * @return true if the table exists, false otherwise
     */
    public boolean isTableExists(String table) {
        return metaManager.getTableNames().contains(table);
    }

    /**
     * Closes the database manager and performs cleanup operations.
     * This method flushes all pages in the buffer pool, dumps disk manager
     * metadata,
     * and saves meta manager state to JSON format.
     *
     * @throws DBException if an error occurs during the closing process
     */
    public void closeDBManager() throws DBException {
        this.bufferPool.FlushAllPages(null);
        DiskManager.dump_disk_manager_meta(this.diskManager);
        this.metaManager.saveToJson();
    }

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

    private void updateRecordSize(String tableName, int recordSize) throws DBException {
        try {
            RecordFileHandle fileHandle = recordManager.OpenFile(tableName);
            fileHandle.getFileHeader().setRecordSize(recordSize);
            recordManager.CloseFile(fileHandle);
        } catch (DBException ignored) {
            // Table data file may not exist yet.
        }
    }

    public void persistRuntimeState() throws DBException {
        this.bufferPool.FlushAllPages("");
        DiskManager.dump_disk_manager_meta(this.diskManager);
        this.metaManager.saveToJson();
    }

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
