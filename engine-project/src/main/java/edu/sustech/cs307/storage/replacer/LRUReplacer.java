package edu.sustech.cs307.storage.replacer;

import java.util.HashSet;
import java.util.LinkedList;
import java.util.Set;

public class LRUReplacer implements PageReplacer {

    private final int maxSize;
    private final Set<Integer> pinnedFrames = new HashSet<>();
    private final Set<Integer> unpinnedFrames = new HashSet<>();
    private final LinkedList<Integer> LRUList = new LinkedList<>();

    public LRUReplacer(int numPages) {
        this.maxSize = numPages;
    }

    public int Victim() {
        if (LRUList.isEmpty()) {
            return -1;
        }
        int victimId = LRUList.removeFirst();
        unpinnedFrames.remove(victimId);
        return victimId;
    }

    public void Pin(int frameId) {
        if (pinnedFrames.contains(frameId)) {
            return;
        }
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

    public void Unpin(int frameId) {
        if (unpinnedFrames.contains(frameId)) {
            throw new RuntimeException("UNPIN PAGE NOT FOUND");
        }
        if (pinnedFrames.contains(frameId)) {
            pinnedFrames.remove(frameId);
            unpinnedFrames.add(frameId);
            LRUList.addLast(frameId);
            return;
        }
        throw new RuntimeException("UNPIN PAGE NOT FOUND");
    }

    public int size() {
        return pinnedFrames.size() + unpinnedFrames.size();
    }

    @Override
    public void reset() {
        pinnedFrames.clear();
        unpinnedFrames.clear();
        LRUList.clear();
    }
}