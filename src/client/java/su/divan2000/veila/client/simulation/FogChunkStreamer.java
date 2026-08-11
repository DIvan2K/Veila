package su.divan2000.veila.client.simulation;

import net.minecraft.block.BlockState;

import java.util.concurrent.atomic.AtomicLongArray;

public final class FogChunkStreamer {

    private static final int TOTAL_CHUNKS =
            FogWorldVolume.CHUNKS_X * FogWorldVolume.CHUNKS_Z;

    private static final int TOTAL_WORDS = (TOTAL_CHUNKS + 63) / 64;

    private static final int CHUNK_DATA_SIZE =
            FogWorldVolume.CHUNK_SIZE *
                    FogWorldVolume.SIZE_Y *
                    FogWorldVolume.CHUNK_SIZE;

    private static final int MAX_CHUNKS_PER_TICK = 4;
    private static final int MAX_READY_CHUNK_UPLOADS_PER_TICK = 4;
    private static volatile int burstFrames = 0;

    // Битовые маски вместо массивов статусов
    private static final AtomicLongArray pendingMask = new AtomicLongArray(TOTAL_WORDS);
    private static final AtomicLongArray readyMask = new AtomicLongArray(TOTAL_WORDS);
    private static final Object sharedStateLock = new Object();

    // Pre-allocated массивы данных
    private static final byte[][] preparedData = new byte[TOTAL_CHUNKS][CHUNK_DATA_SIZE];
    private static final int[] preparedWorldChunkX = new int[TOTAL_CHUNKS];
    private static final int[] preparedWorldChunkZ = new int[TOTAL_CHUNKS];

    // Ring buffer для block change events (без аллокаций)
    private static final int EVENT_BUFFER_SIZE = 256;
    private static final int[] eventChunkX = new int[EVENT_BUFFER_SIZE];
    private static final int[] eventChunkZ = new int[EVENT_BUFFER_SIZE];
    private static final int[] eventBlockX = new int[EVENT_BUFFER_SIZE];
    private static final int[] eventBlockY = new int[EVENT_BUFFER_SIZE];
    private static final int[] eventBlockZ = new int[EVENT_BUFFER_SIZE];
    private static final BlockState[] eventState = new BlockState[EVENT_BUFFER_SIZE];
    private static volatile int eventWriteIndex = 0;
    private static volatile int eventReadIndex = 0;

    private static volatile int currentOriginChunkX;
    private static volatile int currentOriginChunkZ;
    private static volatile int currentRingChunkOffsetX;
    private static volatile int currentRingChunkOffsetZ;

    private static boolean firstUpdate = true;

    private static final int MAX_REGIONS = 16;
    private static final int[] regionPhysX = new int[MAX_REGIONS];
    private static final int[] regionPhysZ = new int[MAX_REGIONS];
    private static final int[] regionWidth = new int[MAX_REGIONS];
    private static final int[] regionDepth = new int[MAX_REGIONS];
    private static int regionCount = 0;

    // Pre-allocated temp массивы
    private static final int[] tempXStarts = new int[2];
    private static final int[] tempXCounts = new int[2];
    private static final int[] tempZStarts = new int[2];
    private static final int[] tempZCounts = new int[2];

    private FogChunkStreamer() {
    }

    // ======================== Утилиты ========================

    private static int floorMod(int x, int y) {
        int r = x % y;
        return r < 0 ? r + y : r;
    }

    private static void setBit(AtomicLongArray mask, int index) {
        int wordIndex = index >> 6;
        long bitMask = 1L << (index & 63);
        while (true) {
            long current = mask.get(wordIndex);
            if ((current & bitMask) != 0) return;
            if (mask.compareAndSet(wordIndex, current, current | bitMask)) return;
        }
    }

    private static void clearBit(AtomicLongArray mask, int index) {
        int wordIndex = index >> 6;
        long bitMask = 1L << (index & 63);
        while (true) {
            long current = mask.get(wordIndex);
            if ((current & bitMask) == 0) return;
            if (mask.compareAndSet(wordIndex, current, current & ~bitMask)) return;
        }
    }

    private static int nextSetBit(AtomicLongArray mask, int startIndex) {
        for (int i = startIndex; i < TOTAL_CHUNKS; i++) {
            int wordIndex = i >> 6;
            long bitMask = 1L << (i & 63);
            if ((mask.get(wordIndex) & bitMask) != 0) {
                return i;
            }
        }
        return -1;
    }

    // ======================== События ========================

    public static void onBlockChanged(
            int chunkX, int chunkZ,
            int blockX, int blockY, int blockZ,
            BlockState newState
    ) {
        int nextWrite = (eventWriteIndex + 1) % EVENT_BUFFER_SIZE;
        if (nextWrite == eventReadIndex) {
            // Буфер переполнен — пропускаем событие (или можно расширить буфер)
            return;
        }

        eventChunkX[eventWriteIndex] = chunkX;
        eventChunkZ[eventWriteIndex] = chunkZ;
        eventBlockX[eventWriteIndex] = blockX;
        eventBlockY[eventWriteIndex] = blockY;
        eventBlockZ[eventWriteIndex] = blockZ;
        eventState[eventWriteIndex] = newState;
        eventWriteIndex = nextWrite;
    }

    // ======================== Окно ========================

    public static void update(
            int oldOriginChunkX, int oldOriginChunkZ,
            int newOriginChunkX, int newOriginChunkZ,
            int ringChunkOffsetX, int ringChunkOffsetZ
    ) {
        synchronized (sharedStateLock) {
            currentOriginChunkX = newOriginChunkX;
            currentOriginChunkZ = newOriginChunkZ;
            currentRingChunkOffsetX = ringChunkOffsetX;
            currentRingChunkOffsetZ = ringChunkOffsetZ;

            if (firstUpdate) {
                markAllPending();
                firstUpdate = false;
                return;
            }

            int dx = newOriginChunkX - oldOriginChunkX;
            int dz = newOriginChunkZ - oldOriginChunkZ;

            if (dx == 0 && dz == 0) {
                return;
            }

            if (Math.abs(dx) >= FogWorldVolume.CHUNKS_X ||
                    Math.abs(dz) >= FogWorldVolume.CHUNKS_Z) {
                markAllPending();
                return;
            }

            regionCount = 0;

            if (dx > 0) {
                int worldX = newOriginChunkX + FogWorldVolume.CHUNKS_X - dx;
                int worldZ = newOriginChunkZ;
                collectRegions(worldX, worldZ, dx, FogWorldVolume.CHUNKS_Z);
                markPendingRange(worldX, worldZ, dx, FogWorldVolume.CHUNKS_Z);
            }

            if (dx < 0) {
                int worldX = newOriginChunkX;
                int worldZ = newOriginChunkZ;
                collectRegions(worldX, worldZ, -dx, FogWorldVolume.CHUNKS_Z);
                markPendingRange(worldX, worldZ, -dx, FogWorldVolume.CHUNKS_Z);
            }

            if (dz > 0) {
                int worldX = newOriginChunkX;
                int worldZ = newOriginChunkZ + FogWorldVolume.CHUNKS_Z - dz;
                collectRegions(worldX, worldZ, FogWorldVolume.CHUNKS_X, dz);
                markPendingRange(worldX, worldZ, FogWorldVolume.CHUNKS_X, dz);
            }

            if (dz < 0) {
                int worldX = newOriginChunkX;
                int worldZ = newOriginChunkZ;
                collectRegions(worldX, worldZ, FogWorldVolume.CHUNKS_X, -dz);
                markPendingRange(worldX, worldZ, FogWorldVolume.CHUNKS_X, -dz);
            }

            if (regionCount > 0) {
                FogWorldVolume.clearRegions(regionPhysX, regionPhysZ, regionWidth, regionDepth, regionCount);
                FogDensityTextures.clearRegions(regionPhysX, regionPhysZ, regionWidth, regionDepth, regionCount);
            }

            uploadReadyData();
        }
    }

    private static void markPendingRange(int worldX, int worldZ, int countX, int countZ) {
        for (int i = 0; i < countX; i++) {
            int wx = worldX + i;
            for (int j = 0; j < countZ; j++) {
                int wz = worldZ + j;
                int physicalX = floorMod(wx, FogWorldVolume.CHUNKS_X);
                int physicalZ = floorMod(wz, FogWorldVolume.CHUNKS_Z);
                int physicalIndex = physicalZ * FogWorldVolume.CHUNKS_X + physicalX;
                clearBit(readyMask, physicalIndex);
                setBit(pendingMask, physicalIndex);
            }
        }
    }

    private static void markAllPending() {
        regionCount = 1;
        regionPhysX[0] = 0;
        regionPhysZ[0] = 0;
        regionWidth[0] = FogWorldVolume.CHUNKS_X;
        regionDepth[0] = FogWorldVolume.CHUNKS_Z;

        for (int i = 0; i < TOTAL_WORDS; i++) {
            pendingMask.set(i, -1L);
            readyMask.set(i, 0L);
        }

        int extraBits = TOTAL_CHUNKS & 63;
        if (extraBits != 0) {
            long mask = (1L << extraBits) - 1;
            pendingMask.set(TOTAL_WORDS - 1, mask);
        }

        FogWorldVolume.clearRegions(regionPhysX, regionPhysZ, regionWidth, regionDepth, regionCount);
        FogDensityTextures.clearRegions(regionPhysX, regionPhysZ, regionWidth, regionDepth, regionCount);
    }

    private static void collectRegions(int worldX, int worldZ, int countX, int countZ) {
        int xSegCount = splitIntoSegments(worldX, countX, FogWorldVolume.CHUNKS_X, tempXStarts, tempXCounts);
        int zSegCount = splitIntoSegments(worldZ, countZ, FogWorldVolume.CHUNKS_Z, tempZStarts, tempZCounts);

        for (int i = 0; i < xSegCount; i++) {
            for (int j = 0; j < zSegCount; j++) {
                if (regionCount >= MAX_REGIONS) return;
                regionPhysX[regionCount] = tempXStarts[i];
                regionPhysZ[regionCount] = tempZStarts[j];
                regionWidth[regionCount] = tempXCounts[i];
                regionDepth[regionCount] = tempZCounts[j];
                regionCount++;
            }
        }
    }

    private static int splitIntoSegments(int start, int count, int dim, int[] outStarts, int[] outCounts) {
        if (count == 0) return 0;
        int first = floorMod(start, dim);
        int last = floorMod(start + count - 1, dim);
        if (first <= last) {
            outStarts[0] = first;
            outCounts[0] = count;
            return 1;
        } else {
            int firstCount = dim - first;
            outStarts[0] = first;
            outCounts[0] = firstCount;
            outStarts[1] = 0;
            outCounts[1] = count - firstCount;
            return 2;
        }
    }

    // ======================== Обработка ========================

    public static void processBlockChanges() {
        int originX = currentOriginChunkX;
        int originZ = currentOriginChunkZ;
        int ringOffsetX = currentRingChunkOffsetX;
        int ringOffsetZ = currentRingChunkOffsetZ;

        while (eventReadIndex != eventWriteIndex) {
            int chunkX = eventChunkX[eventReadIndex];
            int chunkZ = eventChunkZ[eventReadIndex];
            int blockX = eventBlockX[eventReadIndex];
            int blockY = eventBlockY[eventReadIndex];
            int blockZ = eventBlockZ[eventReadIndex];
            BlockState newState = eventState[eventReadIndex];

            eventReadIndex = (eventReadIndex + 1) % EVENT_BUFFER_SIZE;

            int relativeX = chunkX - originX;
            int relativeZ = chunkZ - originZ;

            if (relativeX < 0 || relativeX >= FogWorldVolume.CHUNKS_X ||
                    relativeZ < 0 || relativeZ >= FogWorldVolume.CHUNKS_Z) {
                continue;
            }

            int physicalX = floorMod(relativeX + ringOffsetX, FogWorldVolume.CHUNKS_X);
            int physicalZ = floorMod(relativeZ + ringOffsetZ, FogWorldVolume.CHUNKS_Z);

            int localX = blockX & 15;
            int localZ = blockZ & 15;
            int yIndex = blockY - FogWorldVolume.MIN_Y;

            if (yIndex < 0 || yIndex >= FogWorldVolume.SIZE_Y) {
                continue;
            }

            byte value = FogChunkProvider.computePackedVoxelValue(newState);
            FogWorldVolume.updateSingleVoxel(physicalX, physicalZ, localX, yIndex, localZ, value);
        }
    }

    public static void processPending() {
        synchronized (sharedStateLock) {
            int originX = currentOriginChunkX;
            int originZ = currentOriginChunkZ;
            int ringOffsetX = currentRingChunkOffsetX;
            int ringOffsetZ = currentRingChunkOffsetZ;

            int processedCount = 0;
            int index = 0;

            int limit = MAX_CHUNKS_PER_TICK + (burstFrames > 0 ? MAX_CHUNKS_PER_TICK : 0);

            while (processedCount < limit) {
                index = nextSetBit(pendingMask, index);
                if (index < 0) break;

                int physicalX = index % FogWorldVolume.CHUNKS_X;
                int physicalZ = index / FogWorldVolume.CHUNKS_X;

                int worldChunkX = originX + floorMod(physicalX - ringOffsetX, FogWorldVolume.CHUNKS_X);
                int worldChunkZ = originZ + floorMod(physicalZ - ringOffsetZ, FogWorldVolume.CHUNKS_Z);

                if (FogChunkProvider.fillChunkIntoArray(worldChunkX, worldChunkZ, preparedData[index])) {
                    preparedWorldChunkX[index] = worldChunkX;
                    preparedWorldChunkZ[index] = worldChunkZ;
                    setBit(readyMask, index);
                    clearBit(pendingMask, index);
                    processedCount++;
                }
                index++;
            }
            if (burstFrames > 0) burstFrames--;
        }
    }

    public static void uploadReadyData() {
        synchronized (sharedStateLock) {
            int originX = currentOriginChunkX;
            int originZ = currentOriginChunkZ;
            int ringOffsetX = currentRingChunkOffsetX;
            int ringOffsetZ = currentRingChunkOffsetZ;

            int processed = 0;
            int index = 0;

            int limit = MAX_READY_CHUNK_UPLOADS_PER_TICK + (burstFrames > 0 ? MAX_READY_CHUNK_UPLOADS_PER_TICK : 0);

            FogWorldVolume.beginUpload();
            while (processed < limit) {
                index = nextSetBit(readyMask, index);
                if (index < 0) break;

                int physicalX = index % FogWorldVolume.CHUNKS_X;
                int physicalZ = index / FogWorldVolume.CHUNKS_X;

                int currentWorldX = originX + floorMod(physicalX - ringOffsetX, FogWorldVolume.CHUNKS_X);
                int currentWorldZ = originZ + floorMod(physicalZ - ringOffsetZ, FogWorldVolume.CHUNKS_Z);

                if (preparedWorldChunkX[index] == currentWorldX &&
                        preparedWorldChunkZ[index] == currentWorldZ) {

                    FogWorldVolume.uploadChunkFromArrayNoBind(physicalX, physicalZ, preparedData[index]);
                    clearBit(readyMask, index);
                    processed++;
                } else {
                    // Координаты изменились — помечаем как pending заново
                    clearBit(readyMask, index);
                    setBit(pendingMask, index);
                }
                index++;
            }
            FogWorldVolume.endUpload();
            if (burstFrames > 0) burstFrames--;
        }
    }

    public static void setBurst(int frames) {
        burstFrames = Math.max(burstFrames, frames);
    }
}