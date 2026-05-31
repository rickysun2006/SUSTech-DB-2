package edu.sustech.cs307.record;

import edu.sustech.cs307.storage.Page;
import io.netty.buffer.ByteBuf;

/**
 * 记录页句柄——将 BufferPool 中的一页 Page 解析为「页头 + bitmap + slots」三段视图。
 *
 * <p><b>页内切片划分（基于 fileHdr 中的 bitmap_size 与 record_size）：</b></p>
 * <pre>
 *   page.data[0 .. 7]                    → pageHdr
 *   page.data[8 .. 8+bitmap_size-1]      → bitmap
 *   page.data[8+bitmap_size .. 4095]     → slots（N × record_size）
 * </pre>
 *
 * <p>所有 slice 与底层 Page.data 共享内存，修改 slot 即直接修改缓冲池中的页（需 unpin 时标 dirty）。</p>
 *
 * @see RecordFileHandle#FetchPageHandle
 */
public class RecordPageHandle {
    /** 所属表的文件头（提供 record_size、bitmap_size、slots_per_page）。 */
    public final RecordFileHeader fileHdr;
    /** 缓冲池中的原始页对象。 */
    public final Page page;
    /** 本页页头视图。 */
    public final RecordPageHeader pageHdr;
    /** slot 占用 bitmap：1=已用，0=空闲。 */
    public final ByteBuf bitmap;
    /** 全部 slot 的连续存储区。 */
    public final ByteBuf slots;

    /**
     * 从 Page 的 data 按固定布局切出 pageHdr、bitmap、slots 三个区域。
     * 不拷贝数据，仅创建 ByteBuf slice 视图。
     */
    public RecordPageHandle(RecordFileHeader fileHdr, Page page) {
        this.fileHdr = fileHdr;
        this.page = page;
        this.pageHdr = new RecordPageHeader(page.data.slice(0, RecordPageHeader.SIZE));
        this.bitmap = page.data.slice(RecordPageHeader.SIZE, fileHdr.getBitMapSize());
        this.slots = page.data.slice(RecordPageHeader.SIZE + fileHdr.getBitMapSize(),
                Page.DEFAULT_PAGE_SIZE - (RecordPageHeader.SIZE + fileHdr.getBitMapSize()));
    }

    /**
     * 获取第 slotNo 条记录的 ByteBuf 视图（定长 record_size 字节）。
     *
     * @param slotNo 槽编号，0 .. records_per_page-1
     */
    public ByteBuf getSlot(int slotNo) {
        return slots.slice(slotNo * fileHdr.getRecordSize(), fileHdr.getRecordSize());
    }
}
