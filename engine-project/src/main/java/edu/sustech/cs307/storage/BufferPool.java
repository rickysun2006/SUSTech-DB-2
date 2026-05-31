package edu.sustech.cs307.storage;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.Map;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.storage.replacer.LRUReplacer;
import edu.sustech.cs307.storage.replacer.PageReplacer;

/**
 * 缓冲池（Buffer Pool）——数据库引擎的内存页缓存层（Task 1 核心模块）。
 *
 * <p><b>整体架构：</b></p>
 * <pre>
 *   pageMap: PagePosition → frame_id   （页表，逻辑页 → 物理帧）
 *   pages:   ArrayList&lt;Page&gt;           （固定大小的帧数组）
 *   freeList: 尚未映射任何页的空闲帧 id
 *   replacer: LRU/Clock 替换器，管理 unpinned 帧的淘汰顺序
 *   diskManager: 负责 ReadPage / FlushPage 落盘
 * </pre>
 *
 * <p><b>Pin / Unpin 语义（答辩必考）：</b></p>
 * <ul>
 *   <li><b>Pin</b>：FetchPage 或 NewPage 成功后 pin_count++；当 pin_count 从 0 变为 1 时，
 *       调用 replacer.Pin，该帧不再参与 LRU 淘汰。</li>
 *   <li><b>Unpin</b>：上层用完页后调用 unpin_page，pin_count--；降为 0 时 replacer.Unpin，
 *       帧进入可淘汰集合。调用者通过 is_dirty 参数告知是否修改过页内容。</li>
 *   <li><b>Dirty Page</b>：dirty=true 表示内存页与磁盘不一致；find_victim_page 或 update_page
 *       覆写帧前必须先 FlushPage 写回，否则数据丢失。</li>
 * </ul>
 *
 * <p><b>FetchPage 完整流程：</b></p>
 * <ol>
 *   <li>查 pageMap：若命中 → pin_count++ → 必要时 Pin → 返回 Page（无需磁盘 I/O）。</li>
 *   <li>未命中 → find_victim_page：优先 freeList；否则 replacer.Victim() 选牺牲帧。</li>
 *   <li>牺牲帧若 dirty → diskManager.FlushPage 写回旧页。</li>
 *   <li>update_page：更新 pageMap、清零 data、重置 dirty/pin_count。</li>
 *   <li>diskManager.ReadPage 从磁盘读入新页 → pin_count++ → Pin → 返回 Page。</li>
 * </ol>
 *
 * @see PageReplacer
 * @see DiskManager
 */
public class BufferPool {
    /** 缓冲池可容纳的最大帧数（= 内存中最多缓存多少页）。 */
    private final int poolSize;
    /** 帧数组：下标即 frame_id，每个元素是一块 4KB 的 Page 对象。 */
    private final ArrayList<Page> pages;

    /** 页表：磁盘逻辑地址 PagePosition → 缓冲池 frame_id。 */
    private final HashMap<PagePosition, Integer> pageMap;
    /** 尚未绑定任何磁盘页的空闲 frame_id 队列（优先分配，无需淘汰）。 */
    private final LinkedList<Integer> freeList;
    /** 磁盘 I/O 入口，负责 ReadPage / FlushPage。 */
    private final DiskManager diskManager;
    /** LRU 或 Clock 替换策略，管理 unpinned 帧。 */
    private final PageReplacer replacer;

    /**
     * 构造缓冲池，默认使用 {@link LRUReplacer}。
     *
     * @param pool_size   帧数量（缓冲池容量）
     * @param diskManager 磁盘管理器
     */
    public BufferPool(int pool_size, DiskManager diskManager) {
        this(pool_size, diskManager,new LRUReplacer(pool_size));
    }

    /**
     * 构造缓冲池，可指定自定义替换策略（如 DBManager 注入 ClockReplacer）。
     */
    public BufferPool(int pool_size, DiskManager diskManager, PageReplacer replacer) {
        this.poolSize = pool_size;
        this.replacer = replacer;
        // 初始化 freeList：所有 frame_id 0..pool_size-1 均空闲
        this.freeList = new LinkedList<>();
        for (int i = 0; i < pool_size; i++) {
            freeList.add(i);
        }
        this.pageMap = new HashMap<>();
        // 预分配固定数量的 Page 对象，避免运行时频繁 new
        this.pages = new ArrayList<>();
        for (int i = 0; i < pool_size; i++) {
            Page page = new Page();
            pages.add(page);
        }
        this.diskManager = diskManager;
    }

    public int getPoolSize() {
        return poolSize;
    }

    /**
     * 静态工具：将页标记为脏页（内存已修改，淘汰前需写回磁盘）。
     * 上层 Record 层在修改 slot 后应通过 unpin_page(..., true) 或此方法标记。
     */
    public static void MarkPageDirty(Page page) {
        page.dirty = true;
    }

    /**
     * 从缓冲池获取指定磁盘位置的页——Task 1 最核心的接口。
     *
     * <p><b>缓存命中路径：</b>pageMap 已有映射 → pin_count++ → 若 0→1 则 Pin → 直接返回。</p>
     * <p><b>缓存未命中路径：</b>find_victim_page → update_page 绑定新位置 → ReadPage 读盘 → Pin。</p>
     *
     * @param position 目标页的逻辑地址（filename + offset）
     * @return 缓冲池中的 Page 对象；若全部帧被 pin 且 freeList 空则返回 null
     */
    public Page FetchPage(PagePosition position) throws DBException {
        // ---- 路径 A：缓存命中 ----
        if (pageMap.containsKey(position)) {
            Integer frame_id = pageMap.get(position);
            Page page = pages.get(frame_id);
            page.pin_count++;
            // 首次 pin（从 0→1）：通知 replacer 该帧不可淘汰
            if (page.pin_count == 1) {
                replacer.Pin(frame_id);
            }
            return page;
        } else {
            // ---- 路径 B：缓存未命中，需要分配/淘汰帧 ----
            int frame_id = find_victim_page();
            if (frame_id == -1) {
                return null; // 所有帧均被 pin，无法服务
            }
            Page page = pages.get(frame_id);
            // 将帧绑定到新 PagePosition（旧页若 dirty 会先 Flush）
            update_page(page, position, frame_id);
            // 从磁盘读入 4KB 数据到 page.data
            diskManager.ReadPage(page, position.filename, position.offset, Page.DEFAULT_PAGE_SIZE);
            page.pin_count++;
            if (page.pin_count == 1) {
                replacer.Pin(frame_id);
            }
            return page;
        }
    }

    /**
     * 解除对页的固定（Unpin）——与 FetchPage 配对使用。
     *
     * <p>pin_count 减 1；降为 0 时帧进入 LRU 可淘汰集合。
     * is_dirty 用按位或（|=）合并，避免覆盖之前的脏标记。</p>
     *
     * @param position 目标页位置
     * @param is_dirty 本次访问是否修改了页内容
     * @return pin_count 原本 &gt; 0 则 true；页不在池中或已 unpin 则 false
     */
    public boolean unpin_page(PagePosition position, boolean is_dirty) {
        Integer frame_id = pageMap.get(position);
        if (frame_id != null) {
            Page page = pages.get(frame_id);
            if (page.pin_count == 0) {
                return false; // 重复 unpin，非法
            }
            page.pin_count--;
            // pin_count 归零：帧可被 LRU/Clock 选中淘汰
            if (page.pin_count == 0) {
                replacer.Unpin(frame_id);
            }
            // 按位或：任一次写操作都使页变脏
            page.dirty |= is_dirty;
            return true;
        } else {
            return false;
        }
    }

    /**
     * 将指定页强制写回磁盘（不考虑 pin 状态），并清除 dirty 标志。
     *
     * @param position 目标页位置
     * @return 页在缓冲池中则 true，否则 false
     */
    public boolean FlushPage(PagePosition position) throws DBException {
        Integer frame_id = pageMap.get(position);
        if (frame_id != null) {
            Page page = pages.get(frame_id);
            diskManager.FlushPage(page);
            page.dirty = false;
            return true;
        } else {
            return false;
        }
    }

    /**
     * 在磁盘上分配新页并载入缓冲池（用于 Record 层扩展表文件）。
     *
     * <p>流程：find_victim_page → DiskManager.AllocatePage 扩展文件 → update_page →
     * FlushPage 初始化空页 → Pin 返回。</p>
     */
    public Page NewPage(String filename) throws DBException {
        int frame_id = find_victim_page();
        if (frame_id == -1) {
            return null;
        }
        // AllocatePage 返回新页的 page_id（逻辑页号），乘以 4096 得 offset
        int new_page_offset = diskManager.AllocatePage(filename) * Page.DEFAULT_PAGE_SIZE;
        Page page = pages.get(frame_id);

        PagePosition position = new PagePosition(filename, new_page_offset);
        update_page(page, position, frame_id);

        // 将清零后的空页写入磁盘，完成新页初始化
        diskManager.FlushPage(page);
        page.pin_count++;

        if (page.pin_count == 1) {
            replacer.Pin(frame_id);
        }
        return page;
    }

    /**
     * 从缓冲池移除指定页（页必须 unpinned 且非 pinned）。
     * 若 dirty 则先 Flush；随后从 pageMap 删除并回收 frame_id 到 freeList。
     */
    public boolean DeletePage(PagePosition position) throws DBException {
        Integer frame_id = pageMap.get(position);
        if (frame_id != null) {
            Page page = pages.get(frame_id);
            if (page.pin_count > 0) {
                return false; // 仍被 pin，不能删除
            }
            if (page.dirty) {
                diskManager.FlushPage(page);
                page.dirty = false;
            }
            pages.remove(frame_id);
            pageMap.remove(position);
            freeList.add(frame_id);
            return true;
        } else {
            return false;
        }

    }

    /**
     * 批量刷盘：filename 为 null 或空串时刷新池中所有页；否则只刷指定文件。
     */
    public void FlushAllPages(String filename) throws DBException {
        boolean flushAll = filename == null || filename.equals("");
        for (Map.Entry<PagePosition, Integer> entry : this.pageMap.entrySet()) {
            PagePosition position = entry.getKey();
            Integer frame_id = entry.getValue();
            if (position.filename == null) {
                continue;
            }
            if (flushAll || position.filename.equals(filename)) {
                Page page = pages.get(frame_id);
                diskManager.FlushPage(page);
                page.dirty = false;
            }
        }
    }

    /** 删除指定文件在缓冲池中的所有缓存页（drop table 时使用）。 */
    public void DeleteAllPages(String filename) throws DBException {
        ArrayList<PagePosition> positions = new ArrayList<>();
        for (Map.Entry<PagePosition, Integer> entry : this.pageMap.entrySet()) {
            if (entry.getKey().filename.equals(filename)) {
                positions.add(entry.getKey());
            }
        }
        for (PagePosition position : positions) {
            DeletePage(position);
        }
    }

    /**
     * 清空缓冲池全部缓存——事务快照恢复（Task 4）时调用。
     *
     * <p>重置 pageMap、freeList、每帧 Page 内容与 replacer，使后续 FetchPage
     * 从恢复后的磁盘状态重新加载，避免脏缓存与快照不一致。</p>
     */
    public void clearAllPages() {
        pageMap.clear();
        freeList.clear();
        for (int i = 0; i < poolSize; i++) {
            freeList.add(i);
            Page page = pages.get(i);
            Arrays.fill(page.data.array(), (byte) 0);
            page.position = new PagePosition("null", 0);
            page.pin_count = 0;
            page.dirty = false;
        }
        replacer.reset();
    }

    /**
     * 寻找可被覆写的 frame_id（牺牲页选择）。
     *
     * <p><b>优先级：</b></p>
     * <ol>
     *   <li>freeList 非空 → 直接取空闲帧（最快，无 I/O）。</li>
     *   <li>否则 replacer.Victim() 选 LRU/Clock 牺牲帧。</li>
     *   <li>牺牲帧若 dirty → 必须先 FlushPage 写回，保证数据不丢失。</li>
     * </ol>
     *
     * @return frame_id；无可淘汰帧时返回 -1
     */
    private int find_victim_page() throws DBException {
        if (!freeList.isEmpty()) {
            return freeList.removeFirst();
        } else {
            int frame_id = replacer.Victim();
            if (frame_id != -1) {
                Page page = pages.get(frame_id);
                // 脏页淘汰前写回——Buffer Pool 的核心不变式
                if (page.dirty) {
                    diskManager.FlushPage(page);
                }
            }
            return frame_id;
        }
    }

    /**
     * 将帧重新绑定到新的 PagePosition（换页/in-place 复用帧）。
     *
     * <p>若帧上旧页 dirty 则先 Flush；从 pageMap 移除旧映射；清零 data；
     * 建立新映射并重置 pin_count/dirty。</p>
     */
    private void update_page(Page page, PagePosition new_position, int frame_id) throws DBException {
        if (page.dirty) {
            diskManager.FlushPage(page);
        }
        // 从页表移除旧映射
        pageMap.remove(page.position);
        // 建立新映射
        pageMap.put(new_position, frame_id);
        Arrays.fill(page.data.array(), (byte) 0);

        page.position = new_position;
        page.pin_count = 0;
        page.dirty = false;
    }
}
