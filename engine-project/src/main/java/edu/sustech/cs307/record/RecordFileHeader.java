package edu.sustech.cs307.record;

import io.netty.buffer.ByteBuf;

/**
 * 记录文件头（RecordFileHeader）——存储在 data 文件的 <b>Page 0</b> 起始 20 字节。
 *
 * <p><b>二进制布局（小端 int，共 20 字节）：</b></p>
 * <pre>
 *   offset 0:  record_size          每条记录定长字节数
 *   offset 4:  number_of_pages      已分配的数据页数（不含 Page 0 文件头页）
 *   offset 8:  records_per_page     每页 slot 数量（CreateFile 时按页大小公式计算）
 *   offset 12: first_free_page      有空闲 slot 的页链表头 page_id；0x7fffffff 表示无
 *   offset 16: bitmap_size          每页 bitmap 占用字节数
 * </pre>
 *
 * <p>Page 0 其余字节未使用；真正的数据从 Page 1（page_id=1, offset=4096）开始，
 * 但本实现 NewPage 时 page_id 从 AllocatePage 返回值递增，需与 getNumberOfPages 语义一致。</p>
 *
 * @see RecordManager#createFile
 * @see RecordFileHandle
 */
public class RecordFileHeader {
    /** 文件头固定长度：5 × 4 字节。 */
    public final static int SIZE = 20;
    /** 指向 Page 0 数据区前 20 字节的 ByteBuf 视图（与缓冲池中 Page 共享内存）。 */
    ByteBuf header;

    public RecordFileHeader(ByteBuf header) {
        this.header = header;
    }

    /** 单条记录的字节宽度（表所有列 len 之和）。 */
    public int getRecordSize() {
        return header.getInt(0);
    }

    public void setRecordSize(int recordSize) {
        header.setInt(0, recordSize);
    }

    /** 当前表 data 文件中已分配的数据页总数。 */
    public int getNumberOfPages() {
        return header.getInt(4);
    }

    public void setNumberOfPages(int numberOfPages) {
        header.setInt(4, numberOfPages);
    }

    /** 每页可容纳的最大 slot 数（由页大小与 record_size 推导）。 */
    public int getNumberOfRecordsPrePage() {
        return header.getInt(8);
    }

    public void setNumberOfRecordsPrePage(int numberOfRecordsPrePage) {
        header.setInt(8, numberOfRecordsPrePage);
    }

    /**
     * 空闲 slot 链表的头 page_id。
     * 值为 {@link RecordPageHeader#NO_NEXT_FREE_PAGE} 时表示需要分配新页。
     */
    public int getFirstFreePage() {
        return header.getInt(12);
    }

    public void setFirstFreePage(int firstFreePage) {
        header.setInt(12, firstFreePage);
    }

    /** 每页 bitmap 区域的字节数 = ceil(slots_per_page / 8)。 */
    public int getBitMapSize() {
        return header.getInt(16);
    }

    public void setBitMapSize(int bitMapSize) {
        header.setInt(16, bitMapSize);
    }
}
