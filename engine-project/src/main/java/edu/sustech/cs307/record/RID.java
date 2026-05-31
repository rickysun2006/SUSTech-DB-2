package edu.sustech.cs307.record;

/**
 * 记录标识符（Record ID，RID）——逻辑元组在物理存储中的唯一地址。
 *
 * <p><b>组成（答辩要点）：</b></p>
 * <ul>
 *   <li>{@link #pageNum}：逻辑页号，对应 data 文件中 offset = pageNum × 4096</li>
 *   <li>{@link #slotNum}：页内 slot 编号，0 .. records_per_page-1</li>
 * </ul>
 *
 * <p>B+ 树索引的 value 即为 RID，IndexScan 通过 RID 调用 RecordFileHandle.GetRecord 取行。</p>
 *
 * @see RecordFileHandle#GetRecord
 * @see RecordFileHandle#InsertRecord
 */
public class RID {
    /** 页号（page_id）。 */
    public int pageNum;
    /** 页内槽位号。 */
    public int slotNum;

    public RID(int page_no, int slot_no) {
        this.pageNum = page_no;
        this.slotNum = slot_no;
    }

    public RID(RID rid) {
        this.pageNum = rid.pageNum;
        this.slotNum = rid.slotNum;
    }
}
