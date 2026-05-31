package edu.sustech.cs307.storage;


import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

/**
 * 内存页（Page）——缓冲池中缓存的基本单位，对应磁盘上的一个固定大小数据块。
 *
 * <p><b>答辩要点：</b></p>
 * <ul>
 *   <li>每个 Page 在内存中持有一份 {@link #data} 字节缓冲区，大小固定为 {@link #DEFAULT_PAGE_SIZE}（4KB）。</li>
 *   <li>{@link #position} 标识该帧当前映射的磁盘位置（文件名 + 字节偏移），由 {@link PagePosition} 表示。</li>
 *   <li>{@link #pin_count} 引用计数：FetchPage 时 +1，unpin 时 -1；为 0 时该帧才可被 LRU 替换算法选中。</li>
 *   <li>{@link #dirty} 脏页标志：内存内容已被修改但尚未写回磁盘；替换或 Flush 前需先落盘。</li>
 * </ul>
 *
 * <p>页内布局（由上层 Record 模块解释）：前 8 字节为页头，其后为 bitmap 与 slot 区。</p>
 *
 * @see BufferPool
 * @see DiskManager
 */
public class Page {
    /** 默认页大小：4096 字节（4KB），与磁盘 I/O 单位一致。 */
    public final static int DEFAULT_PAGE_SIZE = 4 * 1024;

    /** 通用页头预留大小（本项目中 Record 页头也占 8 字节）。 */
    public final static int PAGE_HEADER_SIZE = 8;

    /** 页数据区：Netty ByteBuf，容量等于 DEFAULT_PAGE_SIZE。 */
    public ByteBuf data;
    /** 当前帧所映射的磁盘位置；未使用时 filename 为 "null"。 */
    public PagePosition position = new PagePosition("null", 0);
    /** 脏页标志：true 表示内存内容与磁盘不一致，淘汰或显式 Flush 前必须写回。 */
    public boolean dirty;
    /** 固定（pin）计数：>0 表示有活跃引用，不可被替换；=0 时可进入 LRU 可淘汰集合。 */
    public int pin_count = 0;

    /**
     * 由页内字节偏移推算逻辑页号（page_id = offset / PAGE_SIZE）。
     * Record 层用此 ID 作为 RID 的 pageNum 分量。
     */
    public int getPageID() {
        return position.offset / DEFAULT_PAGE_SIZE;
    }

    /** 分配一块 4KB 的零初始化内存缓冲区。 */
    public Page() {
        data = Unpooled.buffer(DEFAULT_PAGE_SIZE);
    }
}
