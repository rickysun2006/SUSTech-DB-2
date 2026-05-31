package edu.sustech.cs307.system;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.record.RecordFileHandle;
import edu.sustech.cs307.record.RecordFileHeader;
import edu.sustech.cs307.record.RecordPageHeader;
import edu.sustech.cs307.storage.BufferPool;
import edu.sustech.cs307.storage.DiskManager;
import edu.sustech.cs307.storage.Page;
import edu.sustech.cs307.storage.PagePosition;

/**
 * 记录管理器——表级数据文件的创建、打开、关闭（Record 存储层入口）。
 *
 * <p><b>表数据文件布局（答辩要点）：</b></p>
 * <pre>
 *   {table_name}/data  （相对 DB 根目录）
 *
 *   Page 0（文件头页，offset=0）:
 *     [RecordFileHeader 20B]  record_size, num_pages, slots_per_page, first_free_page, bitmap_size
 *     [剩余字节未使用或零填充]
 *
 *   Page 1..N（数据页）:
 *     [RecordPageHeader 8B]   next_free_page, num_records
 *     [BitMap]                每 slot 1 bit，标记占用/空闲
 *     [Slot 0][Slot 1]...     定长 record_size 字节的记录槽
 * </pre>
 *
 * <p><b>与下层协作：</b></p>
 * <ul>
 *   <li>{@link DiskManager}：CreateFile / ReadPage / FlushPage / DeleteFile</li>
 *   <li>{@link BufferPool}：OpenFile 时 FetchPage 缓存 Page 0；CloseFile 时 FlushAllPages</li>
 *   <li>{@link RecordFileHandle}：打开后提供 Insert/Get/Delete/Update 等记录级操作</li>
 * </ul>
 *
 * @see RecordFileHandle
 * @see RecordFileHeader
 */
public class RecordManager {
    private final DiskManager diskManager;
    private final BufferPool bufferPool;
    /** 单条记录最大字节数（须能放入一页 slot 区）。 */
    private static final int MAX_RECORD_SIZE = 4000;

    public RecordManager(DiskManager diskManager, BufferPool bufferPool) {
        this.diskManager = diskManager;
        this.bufferPool = bufferPool;
    }

    /**
     * 创建表 data 文件并初始化 Page 0 的文件头。
     *
     * <p><b>初始化步骤：</b></p>
     * <ol>
     *   <li>校验 record_size 合法</li>
     *   <li>DiskManager.CreateFile 创建空文件并登记 filePages</li>
     *   <li>读 Page 0，写入 RecordFileHeader（record_size、slots_per_page、bitmap_size 等）</li>
     *   <li>标记 dirty 并 FlushPage 落盘</li>
     * </ol>
     *
     * <p>slots_per_page 公式：{@code 8×(4096-页头-bitmap)/ (1+record_size×8)}，
     * 即一页能容纳多少定长 slot（含 bitmap 开销）。</p>
     */
    public void CreateFile(String filename, int record_size) throws DBException {
        if (record_size <= 0 || record_size > MAX_RECORD_SIZE) {
            throw new DBException(ExceptionTypes.InvalidTableWidth(record_size));
        }
        diskManager.CreateFile(filename);
        Page page = new Page();
        diskManager.ReadPage(page, filename, 0, Page.DEFAULT_PAGE_SIZE);
        RecordFileHeader recordFileHeader = new RecordFileHeader(page.data);
        recordFileHeader.setRecordSize(record_size);
        recordFileHeader.setNumberOfPages(0); // 数据页计数，Page 0 为文件头不计入
        recordFileHeader.setFirstFreePage(RecordPageHeader.NO_NEXT_FREE_PAGE);
        recordFileHeader.setNumberOfRecordsPrePage(
                (8 * (Page.DEFAULT_PAGE_SIZE - RecordPageHeader.SIZE) / (1 + record_size * 8)));
        recordFileHeader.setBitMapSize((recordFileHeader.getNumberOfRecordsPrePage() + 7) / 8);
        page.dirty = true;
        diskManager.FlushPage(page);
    }

    /** 删除 data 文件（元数据由 MetaManager 单独处理）。 */
    public void DeleteFile(String filename) throws DBException {
        diskManager.DeleteFile(filename);
    }

    /**
     * 打开表 data 文件，返回 {@link RecordFileHandle}。
     *
     * <p>通过 BufferPool.FetchPage 加载 Page 0，解析 RecordFileHeader 作为 fileHeader；
     * 后续记录操作经 handle 间接使用 bufferPool。</p>
     *
     * @param table_name 表名（内部拼接为 "tablename/data"）
     */
    public RecordFileHandle OpenFile(String table_name) throws DBException {
        String data_file = String.format("%s/%s", table_name, "data");
        Page page = bufferPool.FetchPage(new PagePosition(data_file, 0));
        RecordFileHeader recordFileHeader = new RecordFileHeader(page.data);
        return new RecordFileHandle(diskManager, bufferPool, data_file, recordFileHeader);
    }

    /**
     * 关闭文件：将该 data 文件在缓冲池中所有脏页刷回磁盘。
     * 注意：OpenFile 后 Fetch 的 Page 0 需由调用方 unpin（handle 内部操作会 unpin 数据页）。
     */
    public void CloseFile(RecordFileHandle recordFileHandle) throws DBException {
        bufferPool.FlushAllPages(recordFileHandle.getFilename());
    }
}
