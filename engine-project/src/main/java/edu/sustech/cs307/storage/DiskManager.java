package edu.sustech.cs307.storage;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.sustech.cs307.DBEntry;
import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import org.pmw.tinylog.Logger;

/**
 * 磁盘管理器——负责数据库文件在磁盘上的物理读写与空间分配。
 *
 * <p><b>文件布局（答辩要点）：</b></p>
 * <pre>
 *   {DB_ROOT}/                          ← currentDir，数据库根目录
 *     disk_manager_meta.json            ← 各文件的逻辑页数（page count）
 *     {table_name}/
 *       data                            ← 表数据文件，按 4KB 页顺序存储
 *         [Page 0: offset=0]
 *         [Page 1: offset=4096]
 *         [Page 2: offset=8192]
 *         ...
 * </pre>
 *
 * <p><b>页寻址：</b>逻辑 page_id n 对应文件内字节偏移 {@code n × Page.DEFAULT_PAGE_SIZE}。
 * {@link #filePages} 维护每个文件的当前页数，AllocatePage 时返回新 page_id 并递增计数。</p>
 *
 * <p><b>与 BufferPool 的分工：</b>DiskManager 只做裸 I/O；BufferPool 负责缓存、pin/unpin 与淘汰。
 * ReadPage 将磁盘 4KB 读入 Page.data；FlushPage 将 Page.data 写回指定 offset。</p>
 *
 * @see BufferPool
 * @see PagePosition
 */
public class DiskManager {
    /** 数据库根目录绝对/相对路径。 */
    private final String currentDir;
    /**
     * 文件 → 逻辑页数 的映射。
     * 例如 "student/data" → 5 表示该文件已有 5 页（offset 0~16384）。
     * 持久化到 disk_manager_meta.json。
     */
    public Map<String, Integer> filePages;

    /** 元数据文件名，记录各 data 文件的 page count。 */
    private static final String DISK_MANAGER_META = "disk_manager_meta.json";

    /**
     * 启动时从 JSON 加载 filePages 映射（静态工厂，供 DB 初始化使用）。
     */
    public static Map<String, Integer> read_disk_manager_meta() throws DBException {
        Path path = Path.of(String.format("%s/%s", DBEntry.DB_NAME, DISK_MANAGER_META));
        File META_FILE = new File(path.toString());
        if (!META_FILE.exists()) {
            Logger.info("File does not exist, creating a new one...");
            return Map.of();
        }
        try (Reader reader = new FileReader(META_FILE)) {
            TypeReference<Map<String, Integer>> typeRef = new TypeReference<>() {
            };
            ObjectMapper objectMapper = new ObjectMapper();
            Map<String, Integer> loadedTables = objectMapper.readValue(reader, typeRef);
            if (loadedTables != null) {
                return new HashMap<String, Integer>(loadedTables);
            } else {
                throw new DBException(ExceptionTypes.UnableLoadMetadata("Failed to load metadata"));
            }
        } catch (Exception e) {
            throw new DBException(ExceptionTypes.UnableLoadMetadata(e.getMessage()));
        }
    }

    /**
     * 将 filePages 映射持久化到 disk_manager_meta.json（closeDB / commit 时调用）。
     */
    public static void dump_disk_manager_meta(DiskManager disk_manager) throws DBException {
        Map<String, Integer> filePages = disk_manager.filePages;
        Path path = Path.of(disk_manager.currentDir, DISK_MANAGER_META);
        File META_FILE = new File(path.toString());
        try (Writer writer = new FileWriter(META_FILE)) {
            ObjectMapper objectMapper = new ObjectMapper();
            objectMapper.writeValue(writer, filePages);
        } catch (Exception e) {
            throw new DBException(ExceptionTypes.UnableLoadMetadata(e.getMessage()));
        }
    }

    /**
     * 快照恢复后重新从磁盘读取 filePages 元数据，与恢复后的 data 文件保持一致。
     */
    public void reloadFilePagesFromDisk() throws DBException {
        Path path = Path.of(currentDir, DISK_MANAGER_META);
        File metaFile = new File(path.toString());
        if (!metaFile.exists()) {
            filePages = new HashMap<>();
            return;
        }
        try (Reader reader = new FileReader(metaFile)) {
            TypeReference<Map<String, Integer>> typeRef = new TypeReference<>() {
            };
            ObjectMapper objectMapper = new ObjectMapper();
            Map<String, Integer> loadedTables = objectMapper.readValue(reader, typeRef);
            filePages = loadedTables == null ? new HashMap<>() : new HashMap<>(loadedTables);
        } catch (Exception e) {
            throw new DBException(ExceptionTypes.UnableLoadMetadata(e.getMessage()));
        }
    }

    public DiskManager(String path, Map<String, Integer> filePages) {
        this.currentDir = path;
        this.filePages = filePages;
    }

    public String getCurrentDir() {
        return currentDir;
    }

    /**
     * 从磁盘读取一个 4KB 页到内存 Page 对象。
     *
     * <p><b>I/O 流程：</b></p>
     * <ol>
     *   <li>拼接路径：currentDir + "/" + filename</li>
     *   <li>skip(offset) 定位到页起始位置</li>
     *   <li>read(page.data.array()) 一次性读满 DEFAULT_PAGE_SIZE 字节</li>
     *   <li>同步更新 page.position 的 filename 与 offset</li>
     * </ol>
     *
     * @param page     目标 Page，数据写入 page.data
     * @param filename 相对路径，如 "tablename/data"
     * @param offset   页在文件内的字节偏移（page_id × 4096）
     * @param length   读取长度（通常为 DEFAULT_PAGE_SIZE）
     */
    public void ReadPage(Page page, String filename, int offset, long length) throws DBException {
        String real_path = currentDir + "/" + filename;
        try (FileInputStream fis = new FileInputStream(real_path)) {
            long seeked = fis.skip(offset);
            if (seeked < offset) {
                throw new DBException(ExceptionTypes.BadIOError(
                        String.format("Seek out of range, offset: %d, length: %d", seeked, length)));
            }
            // 整页读入：page.data 为固定 4096 字节数组
            if (fis.read(page.data.array()) != Page.DEFAULT_PAGE_SIZE) {
                // 文件末尾不足一页时静默处理（新分配页可能尚未完全写入）
            }
            page.position.offset = offset;
            page.position.filename = filename;
        } catch (IOException e) {
            throw new DBException(ExceptionTypes.BadIOError(e.getMessage()));
        }
    }

    /**
     * 将内存页写回磁盘（Flush / 脏页淘汰 / 新页初始化时使用）。
     *
     * <p>使用 RandomAccessFile + FileChannel 随机定位写入，force(true) 保证 fsync 落盘。</p>
     *
     * @param page 含 data 与 position（filename + offset）的页对象
     */
    public void FlushPage(Page page) throws DBException {
        String real_path = currentDir + "/" + page.position.filename;

        try (RandomAccessFile raf = new RandomAccessFile(real_path, "rw");
                FileChannel channel = raf.getChannel()) {
            // 定位到该页在文件中的起始偏移
            channel.position(page.position.offset);
            // 零拷贝 wrap：直接写 page.data 底层 byte[]
            ByteBuffer buffer = ByteBuffer.wrap(page.data.array());
            while (buffer.hasRemaining()) {
                channel.write(buffer);
            }
            // 强制刷盘，保证事务持久性
            channel.force(true);
        } catch (IOException e) {
            throw new DBException(ExceptionTypes.BadIOError(e.getMessage()));
        }
    }

    /** 返回指定 data 文件的字节长度（可用于边界检查）。 */
    public long GetFileSize(String filename) {
        String real_path = currentDir + "/" + filename;
        File file = new File(real_path);
        return file.length();
    }

    /**
     * 创建新的 data 文件并注册到 filePages（初始页数为 1，含文件头页 Page 0）。
     *
     * <p>RecordManager.CreateFile 会在此之后写入 Page 0 的 RecordFileHeader。</p>
     */
    public void CreateFile(String filename) throws DBException {
        String real_path = currentDir + "/" + filename;
        File file = new File(real_path);
        if (!file.exists()) {
            try {
                // 确保表目录等上级路径存在
                File parent = file.getParentFile();
                if (parent != null && !parent.exists()) {
                    parent.mkdirs();
                }
                if (!file.createNewFile()) {
                    throw new DBException(ExceptionTypes.BadIOError("File creation failed: " + real_path));
                }
                // 新文件至少有 1 页（offset 0 的文件头页）
                this.filePages.put(filename, 1);
            } catch (IOException e) {
                throw new DBException(ExceptionTypes.BadIOError(e.getMessage()));
            }
        }
    }

    /**
     * 为指定文件分配一个新逻辑页，返回新页的 page_id（从 0 起计）。
     *
     * <p>例如当前 filePages["t/data"]=3，则返回 3 并将计数更新为 4；
     * 对应磁盘 offset = 3 × 4096 = 12288。BufferPool.NewPage 负责实际扩展文件并写盘。</p>
     *
     * @return 新页的 page_id（逻辑页号）
     */
    public Integer AllocatePage(String filename) throws DBException {
        Integer offset = this.filePages.get(filename);
        if (offset == null) {
            throw new DBException(ExceptionTypes.BadIOError(String.format("File not exists, %s", filename)));
        }
        this.filePages.put(filename, offset + 1);
        return offset;
    }

    /** 删除 data 文件并从 filePages 移除登记。 */
    public void DeleteFile(String filename) throws DBException {
        String real_path = currentDir + "/" + filename;
        File file = new File(real_path);
        if (file.exists()) {
            if (!file.delete()) {
                throw new DBException(ExceptionTypes.BadIOError("File deletion failed: " + real_path));
            }
            this.filePages.remove(filename);
        }
    }
}
