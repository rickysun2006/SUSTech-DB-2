package edu.sustech.cs307.storage.replacer;

/**
 * 页替换策略接口——当缓冲池无空闲帧时，由 {@link edu.sustech.cs307.storage.BufferPool}
 * 调用以选出可被覆写的 frame_id。
 *
 * <p><b>与 pin/unpin 的协作（Task 1 核心）：</b></p>
 * <ul>
 *   <li>帧被 FetchPage / NewPage 首次固定时调用 {@link #Pin}，从"可淘汰"集合移除。</li>
 *   <li>unpin 使 pin_count 降为 0 时调用 {@link #Unpin}，帧重新进入"可淘汰"集合。</li>
 *   <li>{@link #Victim} 仅从 unpinned 帧中选取牺牲者；若全部 pinned 则返回 -1。</li>
 * </ul>
 *
 * @see LRUReplacer
 * @see edu.sustech.cs307.storage.replacer.ClockReplacer
 */
public interface PageReplacer {
    /** 选出一个 unpinned 的 frame_id 作为牺牲页；无可淘汰帧时返回 -1。 */
    int Victim();

    /** 将 frame_id 标记为 pinned（正在使用，不可淘汰）。 */
    void Pin(int frameId);

    /** 将 frame_id 标记为 unpinned（可参与 LRU/Clock 淘汰）。 */
    void Unpin(int frameId);

    /** 当前被 replacer 跟踪的帧数量。 */
    int size();

    /** 清空所有状态（缓冲池 clearAllPages 时调用，用于快照恢复后重置）。 */
    void reset();
}
