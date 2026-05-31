package edu.sustech.cs307.record;

import io.netty.buffer.ByteBuf;

/**
 * 页内 slot 位图（BitMap）工具类——用位标记每个 slot 的占用状态。
 *
 * <p><b>编码规则（答辩要点）：</b></p>
 * <ul>
 *   <li>每 8 个 slot 占 1 字节（{@link #BITMAP_WIDTH}=8）。</li>
 *   <li>pos 所在字节 bucket = pos/8；位 mask = 0x80 &gt;&gt;&gt; (pos%8)（<b>高位对应低 slot 号</b>）。</li>
 *   <li>set = OR mask；reset = AND ~mask；isSet 检测对应 bit。</li>
 * </ul>
 *
 * <p>Insert 时用 {@link #firstBit}(false, ...) 找第一个空闲 slot；
 * Delete 时用 {@link #reset} 释放 slot。</p>
 *
 * @see RecordFileHandle#InsertRecord
 */
public class BitMap {
    /** 每个字节表示 8 个 slot。 */
    private static final int BITMAP_WIDTH = 8;
    /** 字节内最高位 mask（pos%8==0 时使用）。 */
    private static final int BITMAP_HIGHEST_BIT = 0x80;

    /** 将整个 bitmap 区域清零（新页初始化：全部 slot 空闲）。 */
    public static void init(ByteBuf bm) {
        bm.setZero(0, bm.capacity());
    }

    /** 将 pos 号 slot 标记为占用（对应 bit 置 1）。 */
    public static void set(ByteBuf bm, int pos) {
        int bucket = getBucket(pos);
        byte bit = getBit(pos);
        bm.setByte(bucket, (byte) (bm.getByte(bucket) | bit));
    }

    /** 将 pos 号 slot 标记为空闲（对应 bit 置 0）。 */
    public static void reset(ByteBuf bm, int pos) {
        int bucket = getBucket(pos);
        byte bit = getBit(pos);
        bm.setByte(bucket, (byte) (bm.getByte(bucket) & ~bit));
    }

    /** 判断 pos 号 slot 是否已占用。 */
    public static boolean isSet(ByteBuf bm, int pos) {
        int bucket = getBucket(pos);
        byte bit = getBit(pos);
        return (bm.getByte(bucket) & bit) != 0;
    }

    /**
     * 从 curr+1 起扫描，找下一个 bit 值等于 {@code bit} 的 slot 索引。
     *
     * @return 找到则返回索引；否则返回 maxN
     */
    public static int nextBit(boolean bit, ByteBuf bm, int maxN, int curr) {
        for (int i = curr + 1; i < maxN; i++) {
            if (isSet(bm, i) == bit) {
                return i;
            }
        }
        return maxN;
    }

    /**
     * 找第一个 bit 值等于 {@code bit} 的 slot。
     * Insert 时传 bit=false 即找第一个空闲 slot。
     */
    public static int firstBit(boolean bit, ByteBuf bm, int maxN) {
        return nextBit(bit, bm, maxN, -1);
    }

    /** slot 索引 → 字节下标。 */
    private static int getBucket(int pos) {
        return pos / BITMAP_WIDTH;
    }

    /** slot 索引 → 字节内的位 mask（MSB 对应 slot 0,8,16...）。 */
    private static byte getBit(int pos) {
        return (byte) (BITMAP_HIGHEST_BIT >>> (pos % BITMAP_WIDTH));
    }
}
