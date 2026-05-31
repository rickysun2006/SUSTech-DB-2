package edu.sustech.cs307.record;

import io.netty.buffer.ByteBuf;

/**
 * 记录页头（RecordPageHeader）——每个<b>数据页</b>最前 8 字节。
 *
 * <p><b>布局：</b></p>
 * <pre>
 *   offset 0: next_free_page (int)  空闲页链表的下一页 page_id
 *   offset 4: num_records (int)     本页当前已占用 slot 数
 * </pre>
 *
 * <p>{@link #NO_NEXT_FREE_PAGE} = 0x7fffffff 表示链表末尾或无后继。</p>
 *
 * @see RecordPageHandle
 */
public class RecordPageHeader {
    /** 页头占用字节数。 */
    static public int SIZE = 8;
    /** 表示"无下一空闲页"的哨兵值。 */
    static public final int NO_NEXT_FREE_PAGE = 0x7fffffff;

    /** 页内前 8 字节的 ByteBuf 切片视图。 */
    public ByteBuf data;

    public int getNextFreePageNo() {
        return data.getInt(0);
    }

    public void setNextFreePageNo(int pageNo) {
        data.setInt(0, pageNo);
    }

    public int getNumberOfRecords() {
        return data.getInt(4);
    }

    public void setNumberOfRecords(int num) {
        data.setInt(4, num);
    }

    public RecordPageHeader(ByteBuf data) {
        this.data = data;
    }
}
