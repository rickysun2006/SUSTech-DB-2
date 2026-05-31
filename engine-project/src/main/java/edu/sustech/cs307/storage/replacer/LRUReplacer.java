package edu.sustech.cs307.storage.replacer;

import java.util.HashSet;
import java.util.LinkedList;
import java.util.Set;

/**
 * LRU（Least Recently Used，最近最少使用）页替换器——Task 1 默认策略。
 *
 * <p><b>数据结构：</b></p>
 * <ul>
 *   <li>{@link #pinnedFrames}：当前被 pin 的 frame_id 集合（不可淘汰）。</li>
 *   <li>{@link #unpinnedFrames}：已 unpin、可被替换的 frame_id 集合。</li>
 *   <li>{@link #LRUList}：unpinned 帧的双向链表，<b>表头 = 最久未使用</b>，Victim 从表头取。</li>
 * </ul>
 *
 * <p><b>与 BufferPool 的配合流程：</b></p>
 * <ol>
 *   <li>FetchPage 命中缓存：pin_count++；若从 0→1，调用 Pin → 移出 LRU 链表。</li>
 *   <li>FetchPage 未命中：find_victim_page → Victim 取 LRU 表头 → 若 dirty 先 Flush → 读新页 → Pin。</li>
 *   <li>unpin_page：pin_count--；若降为 0，调用 Unpin → 加入 LRU 链表尾部（最近使用）。</li>
 * </ol>
 */
public class LRUReplacer implements PageReplacer {

    /** 缓冲池总帧数上限，防止 replacer 跟踪超过 pool 容量的帧。 */
    private final int maxSize;
    /** 当前处于 pinned 状态的 frame_id。 */
    private final Set<Integer> pinnedFrames = new HashSet<>();
    /** 当前处于 unpinned、可被 LRU 淘汰的 frame_id。 */
    private final Set<Integer> unpinnedFrames = new HashSet<>();
    /** LRU 顺序：removeFirst = 选 Victim；addLast = 刚 unpin 的帧放到最近使用端。 */
    private final LinkedList<Integer> LRUList = new LinkedList<>();

    public LRUReplacer(int numPages) {
        this.maxSize = numPages;
    }

    /**
     * 选出 LRU 表头（最久未访问）的 frame 作为牺牲页。
     *
     * @return 牺牲帧 id；若无 unpinned 帧则返回 -1
     */
    public int Victim() {
        if (LRUList.isEmpty()) {
            return -1;
        }
        // 链表头部 = 最久未使用，O(1) 取出
        int victimId = LRUList.removeFirst();
        unpinnedFrames.remove(victimId);
        return victimId;
    }

    /**
     * 帧被 FetchPage/NewPage 固定：从 unpinned 集合和 LRU 链表中移除，加入 pinned 集合。
     */
    public void Pin(int frameId) {
        if (pinnedFrames.contains(frameId)) {
            return;
        }
        // 若此前已 unpin，需从 LRU 链表中摘除
        if (unpinnedFrames.contains(frameId)) {
            unpinnedFrames.remove(frameId);
            LRUList.remove(Integer.valueOf(frameId));
            pinnedFrames.add(frameId);
            return;
        }

        if (size() >= maxSize) {
            throw new RuntimeException("REPLACER IS FULL");
        }

        pinnedFrames.add(frameId);
    }

    /**
     * 帧 pin_count 降为 0：从 pinned 移到 unpinned，并追加到 LRU 链表尾部（标记为最近可用）。
     */
    public void Unpin(int frameId) {
        if (unpinnedFrames.contains(frameId)) {
            throw new RuntimeException("UNPIN PAGE NOT FOUND");
        }
        if (pinnedFrames.contains(frameId)) {
            pinnedFrames.remove(frameId);
            unpinnedFrames.add(frameId);
            LRUList.addLast(frameId); // 尾部 = 最近 unpin，最后被淘汰
            return;
        }
        throw new RuntimeException("UNPIN PAGE NOT FOUND");
    }

    public int size() {
        return pinnedFrames.size() + unpinnedFrames.size();
    }

    /** 快照恢复时由 BufferPool.clearAllPages 调用，重置 LRU 状态。 */
    @Override
    public void reset() {
        pinnedFrames.clear();
        unpinnedFrames.clear();
        LRUList.clear();
    }
}
