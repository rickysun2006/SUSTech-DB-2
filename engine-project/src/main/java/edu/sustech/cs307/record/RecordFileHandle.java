package edu.sustech.cs307.record;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.storage.BufferPool;
import edu.sustech.cs307.storage.DiskManager;
import edu.sustech.cs307.storage.Page;
import edu.sustech.cs307.storage.PagePosition;
import io.netty.buffer.ByteBuf;

/**
 * 记录文件句柄——对单张表 tablename/data 文件的操作入口。
 *
 * 单页内存布局（答辩必考）：
 * 
 *   ┌──────────────────────────────────────────── 4096 B ────┐
 *   │ RecordPageHeader (8B): next_free_page | num_records   │
 *   ├────────────────────────────────────────────────────────┤
 *   │ BitMap (bitMapSize B): 每位对应一个 slot，1=占用 0=空闲 │
 *   ├────────────────────────────────────────────────────────┤
 *   │ Slot 0 │ Slot 1 │ ... │ Slot (N-1)                     │
 *   │ 每条 record_size 字节，定长存储                         │
 *   └────────────────────────────────────────────────────────┘
 * 
 *
 * 空闲页管理：fileHeader.firstFreePage 指向链表头；每页 pageHdr.nextFreePageNo
 * 链接下一个有空闲 slot 的页。Insert 时优先在该链上找位；无空闲页则 CreateNewPageHandle。
 *
 * 与 BufferPool 约定：FetchPageHandle 会 Pin 页；操作完成后必须 unpin_page(..., is_dirty)。
 * * 相关：RecordFileHeader（* @see RecordPageHandle）
 * 相关：BitMap（* @see RID）
 */
public class RecordFileHandle {
    DiskManager diskManager;
    BufferPool bufferPool;
    /** data 文件相对路径，如 "student/data"。 */
    String filename;
    /** 指向 Page 0 中 RecordFileHeader 的视图（OpenFile 时从缓冲池 Page 0 解析）。 */
    RecordFileHeader fileHeader;

    public RecordFileHandle(DiskManager diskManager, BufferPool bufferPool, String filename, RecordFileHeader header)
            throws DBException {
        this.diskManager = diskManager;
        this.bufferPool = bufferPool;
        this.filename = filename;
        this.fileHeader = header;
    }

    public RecordFileHeader getFileHeader() {
        return fileHeader;
    }

    public String getFilename() {
        return filename;
    }

    /**
     * 判断 RID 对应 slot 是否在位图中标记为占用。
     */
    public boolean IsRecord(RID rid) throws DBException {
        RecordPageHandle page_handle = FetchPageHandle(rid.pageNum);
        return BitMap.isSet(page_handle.bitmap, rid.slotNum);
    }

    /**
     * 按 RID 读取一条记录。
     *
     * FetchPageHandle → getSlot → 包装为 Record → unpin（只读，is_dirty=false）。
     */
    public Record GetRecord(RID rid) throws DBException {
        RecordPageHandle handle = FetchPageHandle(rid.pageNum);
        Record record = new Record(handle.getSlot(rid.slotNum));
        bufferPool.unpin_page(handle.page.position, false);
        return record;
    }

    /**
     * 插入一条定长记录，返回新分配的 RID。
     *
     * 流程：
     * 
     *   create_page_handle：取 firstFreePage 或新建页
     *   BitMap.firstBit(false, ...) 找第一个空闲 slot
     *   写入 slot 数据，BitMap.set 标记占用，num_records++
     *   若页满，更新 fileHeader.firstFreePage 为下一空闲页
     *   unpin_page(..., true) 标记脏页
     * 
     */
    public RID InsertRecord(ByteBuf buf) throws DBException {
        RecordPageHandle pageHandle = create_page_handle();
        // 找第一个 bit=0 的空闲 slot
        int slotNum = BitMap.firstBit(false, pageHandle.bitmap, fileHeader.getNumberOfRecordsPrePage());
        if (slotNum == fileHeader.getNumberOfRecordsPrePage()) {
            throw new RuntimeException("THE FILE IS DAMAGED, PLEASE DELETE THE DIR AND RUN IT AGAIN");
        }

        ByteBuf slot = pageHandle.getSlot(slotNum).clear();
        slot.writeBytes(buf, 0, fileHeader.getRecordSize());
        BitMap.set(pageHandle.bitmap, slotNum);
        pageHandle.pageHdr.setNumberOfRecords(pageHandle.pageHdr.getNumberOfRecords() + 1);

        // 本页 slot 已满：从空闲链表中移除，firstFreePage 指向下一页
        if (pageHandle.pageHdr.getNumberOfRecords() == fileHeader.getNumberOfRecordsPrePage()) {
            fileHeader.setFirstFreePage(pageHandle.pageHdr.getNextFreePageNo());
        }

        bufferPool.unpin_page(pageHandle.page.position, true);

        return new RID(pageHandle.page.getPageID(), slotNum);
    }

    /**
     * 删除记录：BitMap.reset 释放 slot，num_records--，unpin 脏页。
     * 注意：本实现未将释放 slot 的页重新链入 firstFreePage（简化版）。
     */
    public void DeleteRecord(RID rid) throws DBException {

        RecordPageHandle pageHandle = FetchPageHandle(rid.pageNum);
        BitMap.reset(pageHandle.bitmap, rid.slotNum);
        pageHandle.pageHdr.setNumberOfRecords(pageHandle.pageHdr.getNumberOfRecords() - 1);
        if (pageHandle.pageHdr.getNumberOfRecords() < fileHeader.getNumberOfRecordsPrePage()
                && fileHeader.getFirstFreePage() != pageHandle.page.getPageID()) {
            deletePageHandle(pageHandle);
        }
        bufferPool.unpin_page(pageHandle.page.position, true);
    }

    /** 原地更新 slot 内容（RID 不变）。 */
    public void UpdateRecord(RID rid, ByteBuf buf) throws DBException {
        RecordPageHandle pageHandle = FetchPageHandle(rid.pageNum);
        ByteBuf slot = pageHandle.getSlot(rid.slotNum);
        slot.clear();
        slot.writeBytes(buf);
        bufferPool.unpin_page(pageHandle.page.position, true);
    }

    /**
     * 按 page_id 从 BufferPool 取页并构造 RecordPageHandle。
     *
     * pageId 对应磁盘 offset = pageId × 4096；FetchPage 会 Pin 页（调用方负责 unpin）。
     */
    public RecordPageHandle FetchPageHandle(int pageId) throws DBException {
        if (pageId > fileHeader.getNumberOfPages()) {
            throw new RuntimeException(String.format("%s: pageId %d is out of range", filename, pageId));
        }
        PagePosition pagePosition = new PagePosition(filename, pageId * Page.DEFAULT_PAGE_SIZE);
        Page page = bufferPool.FetchPage(pagePosition);
        if (page == null) {
            throw new RuntimeException(String.format("%s: pageId %d is out of range", filename, pageId));
        }
        return new RecordPageHandle(fileHeader, page);
    }

    /** 显式 unpin 指定页（SeqScan 等长时间持页场景使用）。 */
    public void UnpinPageHandle(int pageId, boolean is_dirty) throws DBException {
        bufferPool.unpin_page(new PagePosition(filename, pageId), is_dirty);
    }

    /**
     * 分配磁盘新页并初始化页头、bitmap、文件头。
     *
     * BufferPool.NewPage → BitMap.init → 更新 numberOfPages 与 firstFreePage。
     */
    public RecordPageHandle CreateNewPageHandle() throws DBException {
        Page newPage = bufferPool.NewPage(filename);
        RecordPageHandle pageHandle = new RecordPageHandle(fileHeader, newPage);

        // 新页：bitmap 全 0，无后继空闲页
        BitMap.init(pageHandle.bitmap);
        pageHandle.pageHdr.setNumberOfRecords(0);
        pageHandle.pageHdr.setNextFreePageNo(RecordPageHeader.NO_NEXT_FREE_PAGE);

        fileHeader.setNumberOfPages(fileHeader.getNumberOfPages() + 1);
        fileHeader.setFirstFreePage(newPage.getPageID());

        return pageHandle;
    }

    private RecordPageHandle create_page_handle() throws DBException {
        if (fileHeader.getFirstFreePage() != RecordPageHeader.NO_NEXT_FREE_PAGE) {
            return FetchPageHandle(fileHeader.getFirstFreePage());
        }
        if (fileHeader.getNumberOfPages() == 1) {
            Integer pagesOnDisk = diskManager.filePages.get(filename);
            if (pagesOnDisk != null && pagesOnDisk == 1) {
                fileHeader.setNumberOfPages(2);
                return prepareEmptyPage(FetchPageHandle(0));
            }
            if (pagesOnDisk != null && pagesOnDisk > 1) {
                RecordPageHandle pageHandle = FetchPageHandle(1);
                if (hasFreeSlot(pageHandle)) {
                    return prepareEmptyPage(pageHandle);
                }
            }
        }
        return CreateNewPageHandle();
    }

    private boolean hasFreeSlot(RecordPageHandle pageHandle) {
        return pageHandle.pageHdr.getNumberOfRecords() < fileHeader.getNumberOfRecordsPrePage();
    }

    private RecordPageHandle prepareEmptyPage(RecordPageHandle handle) {
        if (handle.pageHdr.getNumberOfRecords() == 0) {
            BitMap.init(handle.bitmap);
            handle.pageHdr.setNumberOfRecords(0);
            handle.pageHdr.setNextFreePageNo(RecordPageHeader.NO_NEXT_FREE_PAGE);
        }
        return handle;
    }

    /**
     * 将页链入空闲链表头（本项目中预留，Delete 后回收页可用）。
     */
    private void deletePageHandle(RecordPageHandle handle) {
        handle.pageHdr.setNextFreePageNo(fileHeader.getFirstFreePage());
        fileHeader.setFirstFreePage(handle.page.getPageID());
    }
}
