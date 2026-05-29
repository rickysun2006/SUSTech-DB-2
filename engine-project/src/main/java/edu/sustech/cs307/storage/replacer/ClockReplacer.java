package edu.sustech.cs307.storage.replacer;

public class ClockReplacer implements PageReplacer {
    private final int capacity;
    private final int[] ids;
    private final byte[] status; // 0 = empty, 1 = pinned, 2 = unpinned
    private final boolean[] refBits;
    private int clockHand;
    private int currentSize;

    public ClockReplacer(int numPages) {
        this.capacity = numPages;
        this.ids = new int[numPages];
        this.status = new byte[numPages];
        this.refBits = new boolean[numPages];
        this.clockHand = 0;
        this.currentSize = 0;
    }

    @Override
    public int Victim() {
        if (currentSize == 0) {
            return -1;
        }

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

        while (true) {
            if (status[clockHand] == 2) {
                if (refBits[clockHand]) {
                    refBits[clockHand] = false;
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
