package su.divan2000.veila.client.render.fog;

import java.util.concurrent.atomic.AtomicLongArray;

public final class FogLightStreamer {

    public static final int SECTION_SIZE = 16;
    public static final int SECTIONS_PER_CHUNK_Y = FogLightVolume.SIZE_Y / SECTION_SIZE;

    // Общее количество секций в окне: 16 чанков × 16 чанков × 24 секции = 6144
    private static final int TOTAL_SECTIONS =
            FogLightVolume.CHUNKS_X * FogLightVolume.CHUNKS_Z * SECTIONS_PER_CHUNK_Y;

    // Битовая маска: 6144 бита = 96 long = 768 байт
    private static final AtomicLongArray pendingSectionsMask =
            new AtomicLongArray((TOTAL_SECTIONS + 63) / 64);

    private static final AtomicLongArray readySectionsMask =
            new AtomicLongArray((TOTAL_SECTIONS + 63) / 64);

    private static final AtomicLongArray initialLoadMask =
            new AtomicLongArray((TOTAL_SECTIONS + 63) / 64);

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

    private FogLightStreamer() {
    }

    /**
     * Конвертирует мировые координаты секции в локальный индекс в маске.
     * Возвращает -1 если секция вне текущего окна.
     */
    private static int sectionToLocalIndex(int sectionX, int sectionY, int sectionZ) {
        int chunkX = sectionX;
        int chunkZ = sectionZ;

        int relativeX = chunkX - currentOriginChunkX;
        int relativeZ = chunkZ - currentOriginChunkZ;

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

    /**
     * Устанавливает бит в маске атомарно.
     */
    private static boolean setBit(AtomicLongArray mask, int index) {
        int wordIndex = index >> 6;
        long bitMask = 1L << (index & 63);

        while (true) {
            long current = mask.get(wordIndex);
            if ((current & bitMask) != 0) {
                return false; // Бит уже установлен
            }
            if (mask.compareAndSet(wordIndex, current, current | bitMask)) {
                return true;
            }
            // CAS не удался - повторяем
        }
    }

    /**
     * Снимает бит из маски атомарно.
     */
    private static boolean clearBit(AtomicLongArray mask, int index) {
        int wordIndex = index >> 6;
        long bitMask = 1L << (index & 63);

        while (true) {
            long current = mask.get(wordIndex);
            if ((current & bitMask) == 0) {
                return false; // Бит уже снят
            }
            if (mask.compareAndSet(wordIndex, current, current & ~bitMask)) {
                return true;
            }
        }
    }

    /**
     * Проверяет и снимает бит (для итерации).
     * Возвращает индекс если бит был установлен.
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

    public static void onSectionUpdated(long sectionPos) {
        int sectionX = net.minecraft.util.math.ChunkSectionPos.unpackX(sectionPos);
        int sectionY = net.minecraft.util.math.ChunkSectionPos.unpackY(sectionPos);
        int sectionZ = net.minecraft.util.math.ChunkSectionPos.unpackZ(sectionPos);

        int index = sectionToLocalIndex(sectionX, sectionY, sectionZ);
        if (index >= 0) {
            setBit(pendingSectionsMask, index);
        }
    }

    public static void update(
            int oldOriginChunkX,
            int oldOriginChunkZ,
            int newOriginChunkX,
            int newOriginChunkZ,
            int ringChunkOffsetX,
            int ringChunkOffsetZ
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

        if (dx == 0 && dz == 0) {
            return;
        }

        if (Math.abs(dx) >= FogLightVolume.CHUNKS_X ||
                Math.abs(dz) >= FogLightVolume.CHUNKS_Z) {
            markAllPending();
            return;
        }

        regionCount = 0;

        if (dx > 0) {
            int worldX = newOriginChunkX + FogLightVolume.CHUNKS_X - dx;
            int worldZ = newOriginChunkZ;
            collectRegions(worldX, worldZ, dx, FogLightVolume.CHUNKS_Z);
            addInitialLoadForRange(worldX, worldZ, dx, FogLightVolume.CHUNKS_Z);
        }

        if (dx < 0) {
            int worldX = newOriginChunkX;
            int worldZ = newOriginChunkZ;
            collectRegions(worldX, worldZ, -dx, FogLightVolume.CHUNKS_Z);
            addInitialLoadForRange(worldX, worldZ, -dx, FogLightVolume.CHUNKS_Z);
        }

        if (dz > 0) {
            int worldX = newOriginChunkX;
            int worldZ = newOriginChunkZ + FogLightVolume.CHUNKS_Z - dz;
            collectRegions(worldX, worldZ, FogLightVolume.CHUNKS_X, dz);
            addInitialLoadForRange(worldX, worldZ, FogLightVolume.CHUNKS_X, dz);
        }

        if (dz < 0) {
            int worldX = newOriginChunkX;
            int worldZ = newOriginChunkZ;
            collectRegions(worldX, worldZ, FogLightVolume.CHUNKS_X, -dz);
            addInitialLoadForRange(worldX, worldZ, FogLightVolume.CHUNKS_X, -dz);
        }

        if (regionCount > 0) {
            FogLightVolume.clearRegions(regionPhysX, regionPhysZ, regionWidth, regionDepth, regionCount);
        }
    }

    private static void addInitialLoadForRange(int worldX, int worldZ, int countX, int countZ) {
        for (int i = 0; i < countX; i++) {
            for (int j = 0; j < countZ; j++) {
                int chunkX = worldX + i;
                int chunkZ = worldZ + j;

                for (int sectionY = 0; sectionY < SECTIONS_PER_CHUNK_Y; sectionY++) {
                    int sectionPos = sectionToLocalIndex(
                            chunkX,
                            sectionY + (FogWorldVolume.MIN_Y >> 4),
                            chunkZ
                    );
                    if (sectionPos >= 0) {
                        setBit(initialLoadMask, sectionPos);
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

        // Устанавливаем все биты в initialLoadMask
        for (int i = 0; i < pendingSectionsMask.length(); i++) {
            initialLoadMask.set(i, -1L); // Все биты = 1
        }
        // Очищаем лишние биты в последнем слове
        int totalWords = (TOTAL_SECTIONS + 63) / 64;
        int extraBits = TOTAL_SECTIONS & 63;
        if (extraBits != 0) {
            initialLoadMask.set(totalWords - 1, (1L << extraBits) - 1);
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

    private static int splitIntoSegments(
            int start, int count, int dim,
            int[] outStarts, int[] outCounts
    ) {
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

    /**
     * Подготавливает все секции для загрузки (client thread).
     * Обрабатывает и initialLoadMask, и pendingSectionsMask.
     * Вызывается из FogSystem.tick().
     */
    public static void prepareAllSections() {
        int processed = 0;

        // Обрабатываем initial load
        int index = 0;
        while (processed < MAX_INITIAL_SECTIONS_PER_TICK) {
            index = nextSetBit(initialLoadMask, index);
            if (index < 0) break;

            if (prepareSectionByIndex(index)) {
                clearBit(initialLoadMask, index);
                processed++;
            }
            index++;
        }

        // Обрабатываем инкрементальные обновления
        index = 0;
        while (processed < MAX_INITIAL_SECTIONS_PER_TICK + MAX_SECTIONS_PER_FRAME) {
            index = nextSetBit(pendingSectionsMask, index);
            if (index < 0) break;

            if (prepareSectionByIndex(index)) {
                clearBit(pendingSectionsMask, index);
                processed++;
            }
            index++;
        }
    }

    /**
     * Загружает готовые секции в текстуру (render thread).
     * Только OpenGL вызовы, без чтения из LightingProvider.
     * Вызывается из FogSystem.beginRender().
     */
    public static void uploadReadySections() {
        int processed = 0;
        int index = 0;

        while (processed < MAX_SECTIONS_PER_FRAME + MAX_INITIAL_SECTIONS_PER_TICK) {
            index = nextSetBit(readySectionsMask, index);
            if (index < 0) break;

            if (uploadSectionByIndex(index)) {
                clearBit(readySectionsMask, index);
                processed++;
            }
            index++;
        }
    }

    /**
     * Читает данные секции из LightingProvider и помечает как готовую к загрузке.
     * Вызывается из prepareAllSections() в client thread.
     */
    private static boolean prepareSectionByIndex(int index) {
        int sectionX = currentOriginChunkX + (index % FogLightVolume.CHUNKS_X);
        int sectionZ = currentOriginChunkZ + ((index / FogLightVolume.CHUNKS_X) % FogLightVolume.CHUNKS_Z);
        int sectionY = (index / (FogLightVolume.CHUNKS_X * FogLightVolume.CHUNKS_Z)) + (FogWorldVolume.MIN_Y >> 4);

        byte[] sectionData = FogLightProvider.fillSectionIntoArray(sectionX, sectionY, sectionZ);
        if (sectionData == null) {
            return false;  // Секция не готова, пробуем позже
        }

        // Помечаем как готовую к загрузке в render thread
        setBit(readySectionsMask, index);
        return true;
    }

    /**
     * Загружает готовую секцию в текстуру через OpenGL.
     * Вызывается из uploadReadySections() в render thread.
     */
    private static boolean uploadSectionByIndex(int index) {
        int physicalX = index % FogLightVolume.CHUNKS_X;
        int physicalZ = (index / FogLightVolume.CHUNKS_X) % FogLightVolume.CHUNKS_Z;
        int localSectionY = index / (FogLightVolume.CHUNKS_X * FogLightVolume.CHUNKS_Z);

        int sectionX = currentOriginChunkX + Math.floorMod(physicalX - currentRingChunkOffsetX, FogLightVolume.CHUNKS_X);
        int sectionZ = currentOriginChunkZ + Math.floorMod(physicalZ - currentRingChunkOffsetZ, FogLightVolume.CHUNKS_Z);
        int sectionY = localSectionY + (FogWorldVolume.MIN_Y >> 4);

        // Читаем данные повторно (они должны быть доступны быстро, так как уже в кэше)
        byte[] sectionData = FogLightProvider.fillSectionIntoArray(sectionX, sectionY, sectionZ);
        if (sectionData == null) {
            return false;
        }

        FogLightVolume.uploadSection(physicalX, localSectionY, physicalZ, sectionData);
        return true;
    }
}