package su.divan2000.veila.client.simulation;

import java.util.concurrent.atomic.AtomicLongArray;

public final class FogLightStreamer {

    public static final int SECTION_SIZE = 16;
    public static final int SECTIONS_PER_CHUNK_Y = FogLightVolume.SIZE_Y / SECTION_SIZE;

    static final int TOTAL_SECTIONS =
            FogLightVolume.CHUNKS_X * FogLightVolume.CHUNKS_Z * SECTIONS_PER_CHUNK_Y;

    private static final int TOTAL_WORDS = (TOTAL_SECTIONS + 63) / 64;

    private static final AtomicLongArray pendingBlockMask = new AtomicLongArray(TOTAL_WORDS);
    private static final AtomicLongArray pendingSkyMask = new AtomicLongArray(TOTAL_WORDS);
    private static final AtomicLongArray readyBlockMask = new AtomicLongArray(TOTAL_WORDS);
    private static final AtomicLongArray readySkyMask = new AtomicLongArray(TOTAL_WORDS);
    private static final AtomicLongArray initialBlockMask = new AtomicLongArray(TOTAL_WORDS);
    private static final AtomicLongArray initialSkyMask = new AtomicLongArray(TOTAL_WORDS);
    private static final Object sharedStateLock = new Object();

    // Flat массивы для мировых координат
    private static final int[] preparedBlockWorldX = new int[TOTAL_SECTIONS];
    private static final int[] preparedBlockWorldY = new int[TOTAL_SECTIONS];
    private static final int[] preparedBlockWorldZ = new int[TOTAL_SECTIONS];

    private static final int[] preparedSkyWorldX = new int[TOTAL_SECTIONS];
    private static final int[] preparedSkyWorldY = new int[TOTAL_SECTIONS];
    private static final int[] preparedSkyWorldZ = new int[TOTAL_SECTIONS];

    // Более равномерное распределение: меньше initial за раз, больше incremental
    private static final int MAX_INITIAL_SECTIONS_PER_TICK = 16;
    private static final int MAX_PENDING_SECTIONS_PER_TICK = 16;
    private static final int MAX_READY_BLOCK_SECTIONS_PER_TICK = 8;
    private static final int MAX_READY_SKY_SECTIONS_PER_TICK = 8;
    private static volatile int burstFrames = 0;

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

    private FogLightStreamer() {
    }

    public static void init() {
        FogLightProvider.init();
    }

    // ======================== Утилиты ========================

    private static int floorMod(int x, int y) {
        int r = x % y;
        return r < 0 ? r + y : r;
    }

    private static int sectionToLocalIndex(int sectionX, int sectionY, int sectionZ) {
        int relativeX = sectionX - currentOriginChunkX;
        int relativeZ = sectionZ - currentOriginChunkZ;

        if (relativeX < 0 || relativeX >= FogLightVolume.CHUNKS_X ||
                relativeZ < 0 || relativeZ >= FogLightVolume.CHUNKS_Z) {
            return -1;
        }

        int localSectionY = sectionY - (FogWorldVolume.MIN_Y >> 4);
        if (localSectionY < 0 || localSectionY >= SECTIONS_PER_CHUNK_Y) {
            return -1;
        }

        int physicalX = floorMod(relativeX + currentRingChunkOffsetX, FogLightVolume.CHUNKS_X);
        int physicalZ = floorMod(relativeZ + currentRingChunkOffsetZ, FogLightVolume.CHUNKS_Z);

        return (localSectionY * FogLightVolume.CHUNKS_Z * FogLightVolume.CHUNKS_X)
                + (physicalZ * FogLightVolume.CHUNKS_X)
                + physicalX;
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

    /**
     * Простой последовательный скан — работает быстрее на практике
     * благодаря branch prediction и JIT-оптимизациям.
     */
    private static int nextSetBit(AtomicLongArray mask, int startIndex) {
        for (int i = startIndex; i < TOTAL_SECTIONS; i++) {
            int wordIndex = i >> 6;
            long bitMask = 1L << (i & 63);
            if ((mask.get(wordIndex) & bitMask) != 0) {
                return i;
            }
        }
        return -1;
    }

    // ======================== События обновления ========================

    public static void onBlockLightUpdated(long sectionPos) {
        int sectionX = net.minecraft.util.math.ChunkSectionPos.unpackX(sectionPos);
        int sectionY = net.minecraft.util.math.ChunkSectionPos.unpackY(sectionPos);
        int sectionZ = net.minecraft.util.math.ChunkSectionPos.unpackZ(sectionPos);

        int index = sectionToLocalIndex(sectionX, sectionY, sectionZ);
        if (index >= 0) {
            clearBit(readyBlockMask, index);
            setBit(pendingBlockMask, index);
        }
    }

    public static void onSkyLightUpdated(long sectionPos) {
        int sectionX = net.minecraft.util.math.ChunkSectionPos.unpackX(sectionPos);
        int sectionY = net.minecraft.util.math.ChunkSectionPos.unpackY(sectionPos);
        int sectionZ = net.minecraft.util.math.ChunkSectionPos.unpackZ(sectionPos);

        int index = sectionToLocalIndex(sectionX, sectionY, sectionZ);
        if (index >= 0) {
            clearBit(readySkyMask, index);
            setBit(pendingSkyMask, index);
        }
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

            if (dx == 0 && dz == 0) return;

            if (Math.abs(dx) >= FogLightVolume.CHUNKS_X || Math.abs(dz) >= FogLightVolume.CHUNKS_Z) {
                markAllPending();
                return;
            }

            regionCount = 0;

            if (dx > 0) {
                int worldX = newOriginChunkX + FogLightVolume.CHUNKS_X - dx;
                collectRegions(worldX, newOriginChunkZ, dx, FogLightVolume.CHUNKS_Z);
                addInitialLoadForRange(worldX, newOriginChunkZ, dx, FogLightVolume.CHUNKS_Z);
            }
            if (dx < 0) {
                collectRegions(newOriginChunkX, newOriginChunkZ, -dx, FogLightVolume.CHUNKS_Z);
                addInitialLoadForRange(newOriginChunkX, newOriginChunkZ, -dx, FogLightVolume.CHUNKS_Z);
            }
            if (dz > 0) {
                int worldZ = newOriginChunkZ + FogLightVolume.CHUNKS_Z - dz;
                collectRegions(newOriginChunkX, worldZ, FogLightVolume.CHUNKS_X, dz);
                addInitialLoadForRange(newOriginChunkX, worldZ, FogLightVolume.CHUNKS_X, dz);
            }
            if (dz < 0) {
                collectRegions(newOriginChunkX, newOriginChunkZ, FogLightVolume.CHUNKS_X, -dz);
                addInitialLoadForRange(newOriginChunkX, newOriginChunkZ, FogLightVolume.CHUNKS_X, -dz);
            }

            if (regionCount > 0) {
                FogLightVolume.clearRegions(regionPhysX, regionPhysZ, regionWidth, regionDepth, regionCount);
            }
        }
    }

    private static void addInitialLoadForRange(int worldX, int worldZ, int countX, int countZ) {
        int minY = FogWorldVolume.MIN_Y >> 4;
        for (int i = 0; i < countX; i++) {
            int wx = worldX + i;
            for (int j = 0; j < countZ; j++) {
                int wz = worldZ + j;
                for (int sectionY = 0; sectionY < SECTIONS_PER_CHUNK_Y; sectionY++) {
                    int index = sectionToLocalIndex(wx, sectionY + minY, wz);
                    if (index >= 0) {
                        setBit(initialBlockMask, index);
                        setBit(initialSkyMask, index);
                    }
                }
            }
        }
    }

    private static void markAllPending() {
        regionCount = 1;
        regionPhysX[0] = 0;
        regionPhysZ[0] = 0;
        regionWidth[0] = FogLightVolume.CHUNKS_X;
        regionDepth[0] = FogLightVolume.CHUNKS_Z;

        FogLightVolume.clearRegions(regionPhysX, regionPhysZ, regionWidth, regionDepth, regionCount);

        for (int i = 0; i < TOTAL_WORDS; i++) {
            pendingBlockMask.set(i, 0L);
            pendingSkyMask.set(i, 0L);
            readyBlockMask.set(i, 0L);
            readySkyMask.set(i, 0L);
            initialBlockMask.set(i, -1L);
            initialSkyMask.set(i, -1L);
        }

        int extraBits = TOTAL_SECTIONS & 63;
        if (extraBits != 0) {
            long mask = (1L << extraBits) - 1;
            initialBlockMask.set(TOTAL_WORDS - 1, mask);
            initialSkyMask.set(TOTAL_WORDS - 1, mask);
        }
    }

    private static void collectRegions(int worldX, int worldZ, int countX, int countZ) {
        int xSegCount = splitIntoSegments(worldX, countX, FogLightVolume.CHUNKS_X, tempXStarts, tempXCounts);
        int zSegCount = splitIntoSegments(worldZ, countZ, FogLightVolume.CHUNKS_Z, tempZStarts, tempZCounts);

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

    // ======================== Подготовка и загрузка ========================

    /**
     * Более равномерное распределение нагрузки:
     * обрабатываем и initial, и pending параллельно, чтобы избежать пиков.
     */
    public static void prepareAllSections() {
        synchronized (sharedStateLock) {
            int processedBlock = 0;
            int processedSky = 0;

            // Чередование: немного initial block, немного pending block,
            //             немного initial sky, немного pending sky
            int index = 0;
            int initialLimit = MAX_INITIAL_SECTIONS_PER_TICK + (burstFrames > 0 ? MAX_INITIAL_SECTIONS_PER_TICK : 0);
            while (processedBlock < initialLimit) {
                index = nextSetBit(initialBlockMask, index);
                if (index < 0) break;
                if (prepareBlockLight(index)) {
                    clearBit(initialBlockMask, index);
                    processedBlock++;
                }
                index++;
            }

            index = 0;
            int pendingLimit = MAX_INITIAL_SECTIONS_PER_TICK + MAX_PENDING_SECTIONS_PER_TICK + (burstFrames > 0 ? MAX_PENDING_SECTIONS_PER_TICK : 0);
            while (processedBlock < pendingLimit) {
                index = nextSetBit(pendingBlockMask, index);
                if (index < 0) break;
                if (prepareBlockLight(index)) {
                    clearBit(pendingBlockMask, index);
                    processedBlock++;
                }
                index++;
            }

            index = 0;
            int initialSkyLimit = MAX_INITIAL_SECTIONS_PER_TICK + (burstFrames > 0 ? MAX_INITIAL_SECTIONS_PER_TICK : 0);
            while (processedSky < initialSkyLimit) {
                index = nextSetBit(initialSkyMask, index);
                if (index < 0) break;
                if (prepareSkyLight(index)) {
                    clearBit(initialSkyMask, index);
                    processedSky++;
                }
                index++;
            }

            index = 0;
            int pendingSkyLimit = MAX_INITIAL_SECTIONS_PER_TICK + MAX_PENDING_SECTIONS_PER_TICK + (burstFrames > 0 ? MAX_PENDING_SECTIONS_PER_TICK : 0);
            while (processedSky < pendingSkyLimit) {
                index = nextSetBit(pendingSkyMask, index);
                if (index < 0) break;
                if (prepareSkyLight(index)) {
                    clearBit(pendingSkyMask, index);
                    processedSky++;
                }
                index++;
            }
            if (burstFrames > 0) burstFrames--;
        }
    }

    public static void uploadReadySections() {
        synchronized (sharedStateLock) {
            int processedBlock = 0;
            int processedSky = 0;
            int index = 0;
            FogLightVolume.beginUpload(FogLightVolume.getBlockLightTexture());
            int blockLimit = MAX_READY_BLOCK_SECTIONS_PER_TICK + (burstFrames > 0 ? MAX_READY_BLOCK_SECTIONS_PER_TICK : 0);
            while (processedBlock < blockLimit) {
                index = nextSetBit(readyBlockMask, index);
                if (index < 0) break;
                if (uploadBlockLight(index)) {
                    processedBlock++;
                }
                index++;
            }
            FogLightVolume.endUpload();

            index = 0;
            FogLightVolume.beginUpload(FogLightVolume.getSkyLightTexture());
            int skyLimit = MAX_READY_SKY_SECTIONS_PER_TICK + (burstFrames > 0 ? MAX_READY_SKY_SECTIONS_PER_TICK : 0);
            while (processedSky < skyLimit) {
                index = nextSetBit(readySkyMask, index);
                if (index < 0) break;
                if (uploadSkyLight(index)) {
                    processedSky++;
                }
                index++;
            }
            FogLightVolume.endUpload();
            if (burstFrames > 0) burstFrames--;
        }
    }

    public static void setBurst(int frames) {
        burstFrames = Math.max(burstFrames, frames);
    }

    private static boolean prepareBlockLight(int index) {
        int physicalX = index % FogLightVolume.CHUNKS_X;
        int physicalZ = (index / FogLightVolume.CHUNKS_X) % FogLightVolume.CHUNKS_Z;
        int localSectionY = index / (FogLightVolume.CHUNKS_X * FogLightVolume.CHUNKS_Z);

        int sectionX = currentOriginChunkX + floorMod(physicalX - currentRingChunkOffsetX, FogLightVolume.CHUNKS_X);
        int sectionZ = currentOriginChunkZ + floorMod(physicalZ - currentRingChunkOffsetZ, FogLightVolume.CHUNKS_Z);
        int sectionY = localSectionY + (FogWorldVolume.MIN_Y >> 4);

        if (!FogLightProvider.fillBlockLightIntoArray(sectionX, sectionY, sectionZ, index)) {
            return false;
        }

        preparedBlockWorldX[index] = sectionX;
        preparedBlockWorldY[index] = sectionY;
        preparedBlockWorldZ[index] = sectionZ;

        setBit(readyBlockMask, index);
        return true;
    }

    private static boolean prepareSkyLight(int index) {
        int physicalX = index % FogLightVolume.CHUNKS_X;
        int physicalZ = (index / FogLightVolume.CHUNKS_X) % FogLightVolume.CHUNKS_Z;
        int localSectionY = index / (FogLightVolume.CHUNKS_X * FogLightVolume.CHUNKS_Z);

        int sectionX = currentOriginChunkX + floorMod(physicalX - currentRingChunkOffsetX, FogLightVolume.CHUNKS_X);
        int sectionZ = currentOriginChunkZ + floorMod(physicalZ - currentRingChunkOffsetZ, FogLightVolume.CHUNKS_Z);
        int sectionY = localSectionY + (FogWorldVolume.MIN_Y >> 4);

        if (!FogLightProvider.fillSkyLightIntoArray(sectionX, sectionY, sectionZ, index)) {
            return false;
        }

        preparedSkyWorldX[index] = sectionX;
        preparedSkyWorldY[index] = sectionY;
        preparedSkyWorldZ[index] = sectionZ;

        setBit(readySkyMask, index);
        return true;
    }

    private static boolean uploadBlockLight(int index) {
        int physicalX = index % FogLightVolume.CHUNKS_X;
        int physicalZ = (index / FogLightVolume.CHUNKS_X) % FogLightVolume.CHUNKS_Z;
        int localSectionY = index / (FogLightVolume.CHUNKS_X * FogLightVolume.CHUNKS_Z);

        int currentWorldX = currentOriginChunkX + floorMod(physicalX - currentRingChunkOffsetX, FogLightVolume.CHUNKS_X);
        int currentWorldZ = currentOriginChunkZ + floorMod(physicalZ - currentRingChunkOffsetZ, FogLightVolume.CHUNKS_Z);
        int currentWorldY = localSectionY + (FogWorldVolume.MIN_Y >> 4);

        if (preparedBlockWorldX[index] != currentWorldX ||
                preparedBlockWorldY[index] != currentWorldY ||
                preparedBlockWorldZ[index] != currentWorldZ) {
            clearBit(readyBlockMask, index);
            setBit(pendingBlockMask, index);
            return false;
        }

        FogLightVolume.uploadBlockLightSectionNoBind(physicalX, localSectionY, physicalZ,
                FogLightProvider.getBlockLightData(index));
        clearBit(readyBlockMask, index);
        return true;
    }

    private static boolean uploadSkyLight(int index) {
        int physicalX = index % FogLightVolume.CHUNKS_X;
        int physicalZ = (index / FogLightVolume.CHUNKS_X) % FogLightVolume.CHUNKS_Z;
        int localSectionY = index / (FogLightVolume.CHUNKS_X * FogLightVolume.CHUNKS_Z);

        int currentWorldX = currentOriginChunkX + floorMod(physicalX - currentRingChunkOffsetX, FogLightVolume.CHUNKS_X);
        int currentWorldZ = currentOriginChunkZ + floorMod(physicalZ - currentRingChunkOffsetZ, FogLightVolume.CHUNKS_Z);
        int currentWorldY = localSectionY + (FogWorldVolume.MIN_Y >> 4);

        if (preparedSkyWorldX[index] != currentWorldX ||
                preparedSkyWorldY[index] != currentWorldY ||
                preparedSkyWorldZ[index] != currentWorldZ) {
            clearBit(readySkyMask, index);
            setBit(pendingSkyMask, index);
            return false;
        }

        FogLightVolume.uploadSkyLightSectionNoBind(physicalX, localSectionY, physicalZ,
                FogLightProvider.getSkyLightData(index));
        clearBit(readySkyMask, index);
        return true;
    }
}