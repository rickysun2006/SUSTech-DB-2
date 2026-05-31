package edu.sustech.cs307.storage.replacer;

/**
 * Clock（二次机会）页替换器——DBManager 默认注入的替代策略。
 *
 * <p><b>算法思想：</b>维护一个环形队列，时钟指针 {@link #clockHand} 扫描 unpinned 帧；
 * 若 ref bit 为 1 则清零并给"第二次机会"，为 0 则选中为 Victim。</p>
 *
 * <p><b>状态编码（{@link #status}）：</b></p>
 * <ul>
 *   <li>0 = 空槽</li>
 *   <li>1 = pinned（使用中）</li>
 *   <li>2 = unpinned（可淘汰，Unpin 时 ref bit 置 true）</li>
 * </ul>
 *
 * @see PageReplacer
 * @see edu.sustech.cs307.system.DBManager
 */
public class ClockReplacer implements PageReplacer {
    /** 环形数组容量，等于缓冲池帧数。 */
    private final int capacity;
    /** 槽位对应的 frame_id。 */
    private final int[] ids;
    /** 槽位状态：0=空, 1=pinned, 2=unpinned。 */
    private final byte[] status;
    /** 引用位：unpin 时置 true，Clock 扫描时若仍为 true 则清零并跳过（二次机会）。 */
    private final boolean[] refBits;
    /** 时钟指针，Victim 扫描起点。 */
    private int clockHand;
    /** 当前已占用的槽位数。 */
    private int currentSize;

    public ClockReplacer(int numPages) {
        this.capacity = numPages;
        this.ids = new int[numPages];
        this.status = new byte[numPages];
        this.refBits = new boolean[numPages];
        this.clockHand = 0;
        this.currentSize = 0;
    }

    /**
     * 顺时针扫描环形队列，选出 ref bit 为 0 的 unpinned 帧。
     *
     * @return 牺牲帧 id；全部 pinned 或 replacer 为空时返回 -1
     */
    @Override
    public int Victim() {
        if (currentSize == 0) {
            return -1;
        }

        // 快速检测：若没有任何 unpinned 槽，直接失败
        boolean allPinned = true;
        for (int i = 0; i < capacity; i++) {
            if (status[i] == 2) {
                allPinned = false;
                break;
            }
        }
        if (allPinned) {
            return -1;
        }

        // Clock 扫描：ref=1 则清零继续；ref=0 则淘汰
        while (true) {
            if (status[clockHand] == 2) {
                if (refBits[clockHand]) {
                    refBits[clockHand] = false; // 给第二次机会
                } else {
                    int victim = ids[clockHand];
                    status[clockHand] = 0;
                    currentSize--;
                    clockHand = (clockHand + 1) % capacity;
                    return victim;
                }
            }
            clockHand = (clockHand + 1) % capacity;
        }
    }

    /** 将 frame 标记为 pinned；若尚未在 replacer 中则分配新槽位。 */
    @Override
    public void Pin(int frameId) {
        for (int i = 0; i < capacity; i++) {
            if (status[i] != 0 && ids[i] == frameId) {
                status[i] = 1;
                return;
            }
        }

        if (currentSize >= capacity) {
            throw new RuntimeException("REPLACER IS FULL");
        }

        for (int i = 0; i < capacity; i++) {
            if (status[i] == 0) {
                ids[i] = frameId;
                status[i] = 1;
                refBits[i] = false;
                currentSize++;
                return;
            }
        }
    }

    /** pin_count 降为 0：状态改为 unpinned，ref bit 置 true（表示刚被访问过）。 */
    @Override
    public void Unpin(int frameId) {
        for (int i = 0; i < capacity; i++) {
            if (status[i] != 0 && ids[i] == frameId) {
                if (status[i] == 2) {
                    throw new RuntimeException("UNPIN PAGE NOT FOUND");
                }
                status[i] = 2;
                refBits[i] = true;
                return;
            }
        }
        throw new RuntimeException("UNPIN PAGE NOT FOUND");
    }

    @Override
    public int size() {
        return currentSize;
    }

    @Override
    public void reset() {
        for (int i = 0; i < capacity; i++) {
            ids[i] = 0;
            status[i] = 0;
            refBits[i] = false;
        }
        clockHand = 0;
        currentSize = 0;
    }
}
