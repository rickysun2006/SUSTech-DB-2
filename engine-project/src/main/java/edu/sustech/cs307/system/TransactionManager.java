package edu.sustech.cs307.system;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.Deque;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;

public class TransactionManager {

    private record SavepointEntry(String name, Path snapshot) {
    }

    private final DBManager dbManager;
    private Path transactionSnapshot;
    private final Deque<SavepointEntry> savepoints = new ArrayDeque<>();
    private boolean inTransaction;

    public TransactionManager(DBManager dbManager) {
        this.dbManager = dbManager;
    }

    public void begin() throws DBException {
        if (inTransaction) {
            throw new DBException(ExceptionTypes.TransactionAlreadyActive());
        }
        transactionSnapshot = createSnapshot();
        savepoints.clear();
        inTransaction = true;
    }

    public void commit() throws DBException {
        if (!inTransaction) {
            return;
        }
        dbManager.persistRuntimeState();
        cleanupTransaction();
    }

    public void rollback() throws DBException {
        if (!inTransaction) {
            return;
        }
        dbManager.restoreFromSnapshot(transactionSnapshot);
        cleanupTransaction();
    }

    public void savepoint(String savepointName) throws DBException {
        if (!inTransaction) {
            throw new DBException(ExceptionTypes.TransactionRequired());
        }
        savepoints.push(new SavepointEntry(savepointName, createSnapshot()));
    }

    public void rollbackToSavepoint(String savepointName) throws DBException {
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
            deleteSnapshotDirectory(entry.snapshot());
        }

        if (target == null) {
            while (!popped.isEmpty()) {
                savepoints.push(popped.pop());
            }
            throw new DBException(ExceptionTypes.SavepointDoesNotExist(savepointName));
        }

        dbManager.restoreFromSnapshot(target.snapshot());
        savepoints.push(target);
    }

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
        while (!popped.isEmpty()) {
            savepoints.push(popped.pop());
        }
    }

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

    private Path getDbRoot() {
        return Path.of(dbManager.getDiskManager().getCurrentDir());
    }

    private void deleteSnapshotDirectory(Path snapshotDir) {
        if (snapshotDir == null) {
            return;
        }
        try (var paths = Files.walk(snapshotDir)) {
            for (Path path : paths.sorted((a, b) -> b.compareTo(a)).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (IOException ignored) {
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
