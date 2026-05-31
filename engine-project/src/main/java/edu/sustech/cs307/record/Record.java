package edu.sustech.cs307.record;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

/**
 * 记录（Record）——表一行数据的内存表示，底层为定长 {@link ByteBuf}。
 *
 * <p>record_size 由表 schema 决定；各列通过 {@link #GetColumnValue} / {@link #SetColumnValue}
 * 按 offset/len 切片访问。Serialize/Deserialize 用于拷贝或与网络层交互。</p>
 *
 * <p>从磁盘读取时通常由 {@link RecordFileHandle#GetRecord} 从 slot 的 ByteBuf 构造，
 * 不额外分配大缓冲区（slice 视图）。</p>
 *
 * @see RecordFileHandle
 */
public class Record {
    /** 记录字节数据（定长或带 capacity 的缓冲区）。 */
    ByteBuf data;
    /** 有效数据长度（通常等于 record_size）。 */
    int size;

    public Record(ByteBuf data, int size) {
        this.data = data;
        this.size = size;
    }

    /** 空记录。 */
    public Record() {
        this.data = null;
        this.size = 0;
    }

    /** 深拷贝构造。 */
    public Record(Record record) {
        this.data = Unpooled.buffer(record.data.capacity()).writeBytes(record.data);
        this.size = record.size;
    }

    /** 分配 size 字节的空缓冲区。 */
    public Record(int size) {
        this.data = Unpooled.buffer(size);
        this.size = size;
    }

    /** 从 ByteBuf 拷贝构造（GetRecord 路径：拷贝 slot 内容）。 */
    public Record(ByteBuf data) {
        this.data = data.copy();
        this.size = data.capacity();
    }

    public void SetData(ByteBuf data) {
        this.data = data.copy();
    }

    public void Deserialize(ByteBuf data) {
        this.data = data.copy();
        this.size = data.capacity();
    }

    public ByteBuf Serialize() {
        return this.data.copy();
    }

    /**
     * 按列偏移与长度切片读取（零拷贝 slice，共享底层数组）。
     *
     * @param offset 列在 record 内的起始字节
     * @param len    列宽
     */
    public ByteBuf GetColumnValue(int offset, int len) {
        return this.data.slice(offset, len);
    }

    /** 在指定 offset 处写入列字节（UPDATE 单列时使用）。 */
    public void SetColumnValue(int offset, byte[] columnValue) {
        this.data.writerIndex(offset).writeBytes(columnValue);
        this.data.resetWriterIndex();
    }

    public ByteBuf getReadOnlyData() {
        return this.data.asReadOnly();
    }
}
