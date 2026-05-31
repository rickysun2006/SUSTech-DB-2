package edu.sustech.cs307.storage;

/**
 * 页在磁盘上的逻辑地址，作为缓冲池 {@link BufferPool} 中 page table 的键（Key）。
 *
 * <p><b>文件布局对应关系：</b></p>
 * <ul>
 *   <li>{@link #filename}：相对数据库根目录的文件路径，例如 {@code "student/data"} 表示表 student 的数据文件。</li>
 *   <li>{@link #offset}：该页在文件内的字节偏移，必须为 {@link Page#DEFAULT_PAGE_SIZE} 的整数倍；
 *       第 n 页的 offset = n × 4096。</li>
 * </ul>
 *
 * <p>实现 {@link #equals} 与 {@link #hashCode}，以便在 HashMap 中 O(1) 查找帧映射。</p>
 */
public class PagePosition {
    /** 数据文件相对路径（含表目录），如 "tablename/data"。 */
    public String filename;
    /** 页在文件中的起始字节偏移（page_id × 4096）。 */
    public int offset;

    public PagePosition(String filename, int offset){
        this.filename = filename;
        this.offset = offset;
    }

    /** 组合 hash：高 16 位 filename，低 16 位与 offset 异或，用于 HashMap 分桶。 */
    @Override
    public int hashCode() {
        return (filename.hashCode() << 16) ^ offset;
    }

    /** 同一文件且同一偏移才视为同一页。 */
    @Override
    public boolean equals(Object obj) {
        if (obj instanceof PagePosition other) {
            return filename.equals(other.filename) && offset == other.offset;
        }
        return false;
    }
}
