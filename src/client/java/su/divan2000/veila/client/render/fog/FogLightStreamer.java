package su.divan2000.veila.client.render.fog;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLongArray;

public final class FogLightStreamer {

    public static final int SECTION_SIZE = 16;
    public static final int SECTIONS_PER_CHUNK_Y = FogLightVolume.SIZE_Y / SECTION_SIZE;

    private static final int TOTAL_SECTIONS =
            FogLightVolume.CHUNKS_X * FogLightVolume.CHUNKS_Z * SECTIONS_PER_CHUNK_Y;

    private static final AtomicLongArray pendingBlockMask =
            new AtomicLongArray((TOTAL_SECTIONS + 63) / 64);
    private static final AtomicLongArray pendingSkyMask =
            new AtomicLongArray((TOTAL_SECTIONS + 63) / 64);

    private static final AtomicLongArray readyBlockMask =
            new AtomicLongArray((TOTAL_SECTIONS + 63) / 64);
    private static final AtomicLongArray readySkyMask =
            new AtomicLongArray((TOTAL_SECTIONS + 63) / 64);

    private static final AtomicLongArray initialBlockMask =
            new AtomicLongArray((TOTAL_SECTIONS + 63) / 64);
    private static final AtomicLongArray initialSkyMask =
            new AtomicLongArray((TOTAL_SECTIONS + 63) / 64);

    // Храним данные вместе с мировыми координатами секции
    private static final ConcurrentHashMap<Integer, PreparedSection> preparedBlockData = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Integer, PreparedSection> preparedSkyData = new ConcurrentHashMap<>();

    private static final int MAX_SECTIONS_PER_FRAME = 64;
    private static final int MAX_INITIAL_SECTIONS_PER_TICK = 96;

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

    private static class PreparedSection {
        final byte[] data;
        final int worldSectionX;
        final int worldSectionY;
        final int worldSectionZ;

        PreparedSection(byte[] data, int worldSectionX, int worldSectionY, int worldSectionZ) {
            this.data = data;
            this.worldSectionX = worldSectionX;
            this.worldSectionY = worldSectionY;
            this.worldSectionZ = worldSectionZ;
        }
    }

    private FogLightStreamer() {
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

        int physicalX = Math.floorMod(relativeX + currentRingChunkOffsetX, FogLightVolume.CHUNKS_X);
        int physicalZ = Math.floorMod(relativeZ + currentRingChunkOffsetZ, FogLightVolume.CHUNKS_Z);

        return (localSectionY * FogLightVolume.CHUNKS_Z * FogLightVolume.CHUNKS_X)
                + (physicalZ * FogLightVolume.CHUNKS_X)
                + physicalX;
    }

    private static boolean setBit(AtomicLongArray mask, int index) {
        int wordIndex = index >> 6;
        long bitMask = 1L << (index & 63);

        while (true) {
            long current = mask.get(wordIndex);
            if ((current & bitMask) != 0) return false;
            if (mask.compareAndSet(wordIndex, current, current | bitMask)) return true;
        }
    }

    private static boolean clearBit(AtomicLongArray mask, int index) {
        int wordIndex = index >> 6;
        long bitMask = 1L << (index & 63);

        while (true) {
            long current = mask.get(wordIndex);
            if ((current & bitMask) == 0) return false;
            if (mask.compareAndSet(wordIndex, current, current & ~bitMask)) return true;
        }
    }

    private static int nextSetBit(AtomicLongArray mask, int startIndex) {
        for (int i = startIndex; i < TOTAL_SECTIONS; i++) {
            int wordIndex = i >> 6;
            long bitMask = 1L << (i & 63);
            if ((mask.get(wordIndex) & bitMask) != 0) return i;
        }
        return -1;
    }

    public static void onBlockLightUpdated(long sectionPos) {
        int sectionX = net.minecraft.util.math.ChunkSectionPos.unpackX(sectionPos);
        int sectionY = net.minecraft.util.math.ChunkSectionPos.unpackY(sectionPos);
        int sectionZ = net.minecraft.util.math.ChunkSectionPos.unpackZ(sectionPos);

        int index = sectionToLocalIndex(sectionX, sectionY, sectionZ);
        if (index >= 0) {
            preparedBlockData.remove(index);
            setBit(pendingBlockMask, index);
        }
    }

    public static void onSkyLightUpdated(long sectionPos) {
        int sectionX = net.minecraft.util.math.ChunkSectionPos.unpackX(sectionPos);
        int sectionY = net.minecraft.util.math.ChunkSectionPos.unpackY(sectionPos);
        int sectionZ = net.minecraft.util.math.ChunkSectionPos.unpackZ(sectionPos);

        int index = sectionToLocalIndex(sectionX, sectionY, sectionZ);
        if (index >= 0) {
            preparedSkyData.remove(index);
            setBit(pendingSkyMask, index);
        }
    }

    public static void update(
            int oldOriginChunkX, int oldOriginChunkZ,
            int newOriginChunkX, int newOriginChunkZ,
            int ringChunkOffsetX, int ringChunkOffsetZ
    ) {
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

    private static void addInitialLoadForRange(int worldX, int worldZ, int countX, int countZ) {
        for (int i = 0; i < countX; i++) {
            for (int j = 0; j < countZ; j++) {
                for (int sectionY = 0; sectionY < SECTIONS_PER_CHUNK_Y; sectionY++) {
                    int index = sectionToLocalIndex(worldX + i, sectionY + (FogWorldVolume.MIN_Y >> 4), worldZ + j);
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

        preparedBlockData.clear();
        preparedSkyData.clear();

        for (int i = 0; i < pendingBlockMask.length(); i++) {
            initialBlockMask.set(i, -1L);
            initialSkyMask.set(i, -1L);
        }
        int totalWords = (TOTAL_SECTIONS + 63) / 64;
        int extraBits = TOTAL_SECTIONS & 63;
        if (extraBits != 0) {
            long mask = (1L << extraBits) - 1;
            initialBlockMask.set(totalWords - 1, mask);
            initialSkyMask.set(totalWords - 1, mask);
        }
    }

    private static void collectRegions(int worldX, int worldZ, int countX, int countZ) {
        int[] xStarts = new int[2];
        int[] xCounts = new int[2];
        int xSegCount = splitIntoSegments(worldX, countX, FogLightVolume.CHUNKS_X, xStarts, xCounts);

        int[] zStarts = new int[2];
        int[] zCounts = new int[2];
        int zSegCount = splitIntoSegments(worldZ, countZ, FogLightVolume.CHUNKS_Z, zStarts, zCounts);

        for (int i = 0; i < xSegCount; i++) {
            for (int j = 0; j < zSegCount; j++) {
                if (regionCount >= MAX_REGIONS) return;
                regionPhysX[regionCount] = xStarts[i];
                regionPhysZ[regionCount] = zStarts[j];
                regionWidth[regionCount] = xCounts[i];
                regionDepth[regionCount] = zCounts[j];
                regionCount++;
            }
        }
    }

    private static int splitIntoSegments(int start, int count, int dim, int[] outStarts, int[] outCounts) {
        if (count == 0) return 0;
        int first = Math.floorMod(start, dim);
        int last = Math.floorMod(start + count - 1, dim);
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

    public static void prepareAllSections() {
        int processed = 0;

        // Initial load - block light
        int index = 0;
        while (processed < MAX_INITIAL_SECTIONS_PER_TICK) {
            index = nextSetBit(initialBlockMask, index);
            if (index < 0) break;
            if (prepareBlockLight(index)) {
                clearBit(initialBlockMask, index);
                processed++;
            }
            index++;
        }

        // Initial load - sky light
        index = 0;
        while (processed < MAX_INITIAL_SECTIONS_PER_TICK * 2) {
            index = nextSetBit(initialSkyMask, index);
            if (index < 0) break;
            if (prepareSkyLight(index)) {
                clearBit(initialSkyMask, index);
                processed++;
            }
            index++;
        }

        // Incremental - block light
        index = 0;
        while (processed < MAX_INITIAL_SECTIONS_PER_TICK * 2 + MAX_SECTIONS_PER_FRAME) {
            index = nextSetBit(pendingBlockMask, index);
            if (index < 0) break;
            if (prepareBlockLight(index)) {
                clearBit(pendingBlockMask, index);
                processed++;
            }
            index++;
        }

        // Incremental - sky light
        index = 0;
        while (processed < MAX_INITIAL_SECTIONS_PER_TICK * 2 + MAX_SECTIONS_PER_FRAME * 2) {
            index = nextSetBit(pendingSkyMask, index);
            if (index < 0) break;
            if (prepareSkyLight(index)) {
                clearBit(pendingSkyMask, index);
                processed++;
            }
            index++;
        }
    }

    public static void uploadReadySections() {
        int processed = 0;
        int index = 0;

        while (processed < MAX_SECTIONS_PER_FRAME + MAX_INITIAL_SECTIONS_PER_TICK) {
            index = nextSetBit(readyBlockMask, index);
            if (index < 0) break;
            if (uploadBlockLight(index)) {
                clearBit(readyBlockMask, index);
                processed++;
            }
            index++;
        }

        index = 0;
        while (processed < (MAX_SECTIONS_PER_FRAME + MAX_INITIAL_SECTIONS_PER_TICK) * 2) {
            index = nextSetBit(readySkyMask, index);
            if (index < 0) break;
            if (uploadSkyLight(index)) {
                clearBit(readySkyMask, index);
                processed++;
            }
            index++;
        }
    }

    private static boolean prepareBlockLight(int index) {
        // Извлекаем физические координаты
        int physicalX = index % FogLightVolume.CHUNKS_X;
        int physicalZ = (index / FogLightVolume.CHUNKS_X) % FogLightVolume.CHUNKS_Z;
        int localSectionY = index / (FogLightVolume.CHUNKS_X * FogLightVolume.CHUNKS_Z);

        // Конвертируем в мировые координаты
        int sectionX = currentOriginChunkX + Math.floorMod(physicalX - currentRingChunkOffsetX, FogLightVolume.CHUNKS_X);
        int sectionZ = currentOriginChunkZ + Math.floorMod(physicalZ - currentRingChunkOffsetZ, FogLightVolume.CHUNKS_Z);
        int sectionY = localSectionY + (FogWorldVolume.MIN_Y >> 4);

        byte[] data = FogLightProvider.fillBlockLightIntoArray(sectionX, sectionY, sectionZ);
        if (data == null) return false;

        // Сохраняем данные вместе с мировыми координатами
        preparedBlockData.put(index, new PreparedSection(data, sectionX, sectionY, sectionZ));
        setBit(readyBlockMask, index);
        return true;
    }

    private static boolean prepareSkyLight(int index) {
        int physicalX = index % FogLightVolume.CHUNKS_X;
        int physicalZ = (index / FogLightVolume.CHUNKS_X) % FogLightVolume.CHUNKS_Z;
        int localSectionY = index / (FogLightVolume.CHUNKS_X * FogLightVolume.CHUNKS_Z);

        int sectionX = currentOriginChunkX + Math.floorMod(physicalX - currentRingChunkOffsetX, FogLightVolume.CHUNKS_X);
        int sectionZ = currentOriginChunkZ + Math.floorMod(physicalZ - currentRingChunkOffsetZ, FogLightVolume.CHUNKS_Z);
        int sectionY = localSectionY + (FogWorldVolume.MIN_Y >> 4);

        byte[] data = FogLightProvider.fillSkyLightIntoArray(sectionX, sectionY, sectionZ);
        if (data == null) return false;

        preparedSkyData.put(index, new PreparedSection(data, sectionX, sectionY, sectionZ));
        setBit(readySkyMask, index);
        return true;
    }

    private static boolean uploadBlockLight(int index) {
        int physicalX = index % FogLightVolume.CHUNKS_X;
        int physicalZ = (index / FogLightVolume.CHUNKS_X) % FogLightVolume.CHUNKS_Z;
        int localSectionY = index / (FogLightVolume.CHUNKS_X * FogLightVolume.CHUNKS_Z);

        PreparedSection prepared = preparedBlockData.remove(index);
        if (prepared == null) {
            setBit(pendingBlockMask, index);
            return false;
        }

        // Вычисляем текущие мировые координаты для этой физической позиции
        int currentWorldX = currentOriginChunkX + Math.floorMod(physicalX - currentRingChunkOffsetX, FogLightVolume.CHUNKS_X);
        int currentWorldZ = currentOriginChunkZ + Math.floorMod(physicalZ - currentRingChunkOffsetZ, FogLightVolume.CHUNKS_Z);
        int currentWorldY = localSectionY + (FogWorldVolume.MIN_Y >> 4);

        // Проверяем, что мировые координаты не изменились
        if (prepared.worldSectionX != currentWorldX ||
                prepared.worldSectionY != currentWorldY ||
                prepared.worldSectionZ != currentWorldZ) {
            // Координаты изменились — отбрасываем данные и помечаем как pending
            setBit(pendingBlockMask, index);
            return false;
        }

        FogLightVolume.uploadBlockLightSection(physicalX, localSectionY, physicalZ, prepared.data);
        return true;
    }

    private static boolean uploadSkyLight(int index) {
        int physicalX = index % FogLightVolume.CHUNKS_X;
        int physicalZ = (index / FogLightVolume.CHUNKS_X) % FogLightVolume.CHUNKS_Z;
        int localSectionY = index / (FogLightVolume.CHUNKS_X * FogLightVolume.CHUNKS_Z);

        PreparedSection prepared = preparedSkyData.remove(index);
        if (prepared == null) {
            setBit(pendingSkyMask, index);
            return false;
        }

        int currentWorldX = currentOriginChunkX + Math.floorMod(physicalX - currentRingChunkOffsetX, FogLightVolume.CHUNKS_X);
        int currentWorldZ = currentOriginChunkZ + Math.floorMod(physicalZ - currentRingChunkOffsetZ, FogLightVolume.CHUNKS_Z);
        int currentWorldY = localSectionY + (FogWorldVolume.MIN_Y >> 4);

        if (prepared.worldSectionX != currentWorldX ||
                prepared.worldSectionY != currentWorldY ||
                prepared.worldSectionZ != currentWorldZ) {
            setBit(pendingSkyMask, index);
            return false;
        }

        FogLightVolume.uploadSkyLightSection(physicalX, localSectionY, physicalZ, prepared.data);
        return true;
    }
}