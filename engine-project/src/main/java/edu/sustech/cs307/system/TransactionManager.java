package edu.sustech.cs307.system;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.Deque;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;

/**
 * 事务管理器（Task 4）——基于<b>文件系统快照</b>实现简化事务语义。
 *
 * <p><b>设计思路（答辩要点）：</b>本引擎未实现 WAL/undo log，而是采用
 * "整库目录拷贝" 的方式：BEGIN 时对 DB 根目录做快照；COMMIT 丢弃快照并持久化；
 * ROLLBACK 用快照覆盖当前 DB 目录，实现原子回滚。</p>
 *
 * <p><b>核心 API 语义：</b></p>
 * <ul>
 *   <li><b>BEGIN ({@link #begin})</b>：创建 transactionSnapshot，清空 savepoints，标记 inTransaction。
 *       若已在事务中则抛 TransactionAlreadyActive。</li>
 *   <li><b>COMMIT ({@link #commit})</b>：调用 dbManager.persistRuntimeState() 刷缓冲池+元数据，
 *       然后 cleanupTransaction 删除所有快照目录。</li>
 *   <li><b>ROLLBACK ({@link #rollback})</b>：restoreFromSnapshot(transactionSnapshot) 恢复 BEGIN 时状态，
 *       再 cleanupTransaction。</li>
 *   <li><b>SAVEPOINT ({@link #savepoint})</b>：在事务内再拍一次快照，压入 savepoints 栈。</li>
 *   <li><b>ROLLBACK TO SAVEPOINT ({@link #rollbackToSavepoint})</b>：弹出栈顶直到找到目标名，
 *       删除中间快照，恢复到目标快照；目标 savepoint 保留在栈顶。</li>
 *   <li><b>RELEASE SAVEPOINT ({@link #releaseSavepoint})</b>：找到目标 savepoint 并删除其快照目录，
 *       不影响当前 DB 状态。</li>
 * </ul>
 *
 * <p><b>快照内容：</b>DB 根目录下所有文件（data 页、meta JSON、index 等），
 * 存于系统临时目录 {@code cs307-txn-*}。</p>
 *
 * @see DBManager#restoreFromSnapshot
 * @see DBManager#persistRuntimeState
 */
public class TransactionManager {

    /** 单个 savepoint 条目：名称 + 对应快照目录路径。 */
    private record SavepointEntry(String name, Path snapshot) {
    }

    /** 数据库门面，用于 persist / restore 整库状态。 */
    private final DBManager dbManager;
    /** BEGIN 时创建的事务级快照目录；COMMIT/ROLLBACK 后删除。 */
    private Path transactionSnapshot;
    /** savepoint 栈（后进先出），栈顶为最近创建的 savepoint。 */
    private final Deque<SavepointEntry> savepoints = new ArrayDeque<>();
    /** 是否处于活跃事务中。 */
    private boolean inTransaction;

    public TransactionManager(DBManager dbManager) {
        this.dbManager = dbManager;
    }

    /**
     * 开启新事务：对当前 DB 状态拍快照作为回滚点。
     *
     * @throws DBException 已有活跃事务，或快照创建 I/O 失败
     */
    public void begin() throws DBException {
        if (inTransaction) {
            throw new DBException(ExceptionTypes.TransactionAlreadyActive());
        }
        transactionSnapshot = createSnapshot();
        savepoints.clear();
        inTransaction = true;
    }

    /**
     * 提交事务：持久化当前状态（刷盘），丢弃 BEGIN 快照及所有 savepoint 快照。
     */
    public void commit() throws DBException {
        if (!inTransaction) {
            return;
        }
        dbManager.persistRuntimeState();
        cleanupTransaction();
    }

    /**
     * 回滚整个事务：恢复到 BEGIN 时的 transactionSnapshot，丢弃所有中间修改。
     */
    public void rollback() throws DBException {
        if (!inTransaction) {
            return;
        }
        dbManager.restoreFromSnapshot(transactionSnapshot);
        cleanupTransaction();
    }

    /**
     * 在事务内创建命名 savepoint（再拍一次快照）。
     *
     * @param savepointName savepoint 名称，供 ROLLBACK TO / RELEASE 使用
     */
    public void savepoint(String savepointName) throws DBException {
        if (!inTransaction) {
            throw new DBException(ExceptionTypes.TransactionRequired());
        }
        savepoints.push(new SavepointEntry(savepointName, createSnapshot()));
    }

    /**
     * 回滚到指定 savepoint：丢弃该 savepoint 之后创建的所有 savepoint 及其快照，
     * 将 DB 恢复到目标 savepoint 时刻的状态；目标 savepoint 仍保留在栈中。
     */
    public void rollbackToSavepoint(String savepointName) throws DBException {
        if (!inTransaction) {
            throw new DBException(ExceptionTypes.TransactionRequired());
        }

        Deque<SavepointEntry> popped = new ArrayDeque<>();
        SavepointEntry target = null;

        // 从栈顶向下查找目标 savepoint，中间的 entry 将被废弃
        while (!savepoints.isEmpty()) {
            SavepointEntry entry = savepoints.pop();
            if (entry.name().equals(savepointName)) {
                target = entry;
                break;
            }
            popped.push(entry);
            deleteSnapshotDirectory(entry.snapshot()); // 删除废弃的中间快照
        }

        if (target == null) {
            // 未找到：恢复栈状态并抛错
            while (!popped.isEmpty()) {
                savepoints.push(popped.pop());
            }
            throw new DBException(ExceptionTypes.SavepointDoesNotExist(savepointName));
        }

        dbManager.restoreFromSnapshot(target.snapshot());
        savepoints.push(target); // 目标 savepoint 仍有效，留在栈顶
    }

    /**
     * 释放 savepoint：删除其快照目录，不回滚 DB 状态。
     * 栈中该 savepoint 之上的 entry 保持不变。
     */
    public void releaseSavepoint(String savepointName) throws DBException {
        if (!inTransaction) {
            throw new DBException(ExceptionTypes.TransactionRequired());
        }

        Deque<SavepointEntry> popped = new ArrayDeque<>();
        SavepointEntry target = null;

        while (!savepoints.isEmpty()) {
            SavepointEntry entry = savepoints.pop();
            if (entry.name().equals(savepointName)) {
                target = entry;
                break;
            }
            popped.push(entry);
        }

        if (target == null) {
            while (!popped.isEmpty()) {
                savepoints.push(popped.pop());
            }
            throw new DBException(ExceptionTypes.SavepointDoesNotExist(savepointName));
        }

        deleteSnapshotDirectory(target.snapshot());
        // 将栈顶以下的 entry 按原顺序压回
        while (!popped.isEmpty()) {
            savepoints.push(popped.pop());
        }
    }

    /** 事务结束清理：删除 transactionSnapshot 及所有 savepoint 快照，重置 inTransaction。 */
    private void cleanupTransaction() {
        if (transactionSnapshot != null) {
            deleteSnapshotDirectory(transactionSnapshot);
            transactionSnapshot = null;
        }
        while (!savepoints.isEmpty()) {
            deleteSnapshotDirectory(savepoints.pop().snapshot());
        }
        inTransaction = false;
    }

    /**
     * 创建 DB 根目录的完整快照。
     *
     * <p>先 persistRuntimeState 保证缓冲池脏页落盘，再 copy 整个 DB 目录到临时文件夹。</p>
     */
    private Path createSnapshot() throws DBException {
        dbManager.persistRuntimeState();
        Path snapshotDir;
        try {
            snapshotDir = Files.createTempDirectory("cs307-txn-");
            copyDirectoryContents(getDbRoot(), snapshotDir);
        } catch (IOException e) {
            throw new DBException(ExceptionTypes.BadIOError(e.getMessage()));
        }
        return snapshotDir;
    }

    /** DB 根目录 = DiskManager.currentDir。 */
    private Path getDbRoot() {
        return Path.of(dbManager.getDiskManager().getCurrentDir());
    }

    /** 递归删除快照临时目录。 */
    private void deleteSnapshotDirectory(Path snapshotDir) {
        if (snapshotDir == null) {
            return;
        }
        try (var paths = Files.walk(snapshotDir)) {
            // 先删子文件再删父目录
            for (Path path : paths.sorted((a, b) -> b.compareTo(a)).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (IOException ignored) {
        }
    }

    /** 递归复制 sourceRoot 下所有文件/子目录到 targetRoot。 */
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
