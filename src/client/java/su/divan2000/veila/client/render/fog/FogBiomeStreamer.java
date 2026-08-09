package su.divan2000.veila.client.render.fog;

import net.minecraft.client.MinecraftClient;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.WorldChunk;

import java.util.concurrent.atomic.AtomicLongArray;

public final class FogBiomeStreamer {

    private static final int TOTAL_CHUNKS =
            FogWorldVolume.CHUNKS_X * FogWorldVolume.CHUNKS_Z;
    private static final int TOTAL_WORDS = (TOTAL_CHUNKS + 63) / 64;

    // ИЗМЕНЕНО: 4×4 пикселя на чанк × 4 канала = 64 float
    private static final int CHUNK_DATA_FLOATS =
            FogBiomeTexture.CHUNK_DATA_FLOATS;

    private static final int MAX_CHUNKS_PER_TICK = 8;
    private static volatile int burstFrames = 0;

    private static final AtomicLongArray pendingMask = new AtomicLongArray(TOTAL_WORDS);
    private static final AtomicLongArray readyMask = new AtomicLongArray(TOTAL_WORDS);
    private static final Object sharedStateLock = new Object();

    private static final float[][] preparedData = new float[TOTAL_CHUNKS][CHUNK_DATA_FLOATS];
    private static final int[] preparedWorldChunkX = new int[TOTAL_CHUNKS];
    private static final int[] preparedWorldChunkZ = new int[TOTAL_CHUNKS];

    private static volatile int currentOriginChunkX;
    private static volatile int currentOriginChunkZ;
    private static volatile int currentRingChunkOffsetX;
    private static volatile int currentRingChunkOffsetZ;

    private static boolean firstUpdate = true;

    private FogBiomeStreamer() {
    }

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
            if ((mask.get(wordIndex) & bitMask) != 0) return i;
        }
        return -1;
    }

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

            if (Math.abs(dx) >= FogWorldVolume.CHUNKS_X ||
                    Math.abs(dz) >= FogWorldVolume.CHUNKS_Z) {
                markAllPending();
                return;
            }

            if (dx > 0) markPendingRange(newOriginChunkX + FogWorldVolume.CHUNKS_X - dx,
                    newOriginChunkZ, dx, FogWorldVolume.CHUNKS_Z);
            if (dx < 0) markPendingRange(newOriginChunkX,
                    newOriginChunkZ, -dx, FogWorldVolume.CHUNKS_Z);
            if (dz > 0) markPendingRange(newOriginChunkX,
                    newOriginChunkZ + FogWorldVolume.CHUNKS_Z - dz,
                    FogWorldVolume.CHUNKS_X, dz);
            if (dz < 0) markPendingRange(newOriginChunkX,
                    newOriginChunkZ, FogWorldVolume.CHUNKS_X, -dz);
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
        for (int i = 0; i < TOTAL_WORDS; i++) {
            pendingMask.set(i, -1L);
            readyMask.set(i, 0L);
        }
        int extraBits = TOTAL_CHUNKS & 63;
        if (extraBits != 0) {
            pendingMask.set(TOTAL_WORDS - 1, (1L << extraBits) - 1);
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

                if (fillBiomesIntoArray(worldChunkX, worldChunkZ, preparedData[index])) {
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

    // ИЗМЕНЕНО: усреднение параметров биомов
    private static boolean fillBiomesIntoArray(int chunkX, int chunkZ, float[] array) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null) return false;

        WorldChunk chunk = client.world.getChunkManager()
                .getWorldChunk(chunkX, chunkZ, false);
        if (chunk == null) return false;

        int topY = client.world.getTopY() - 1;
        int baseWorldX = chunkX << 4;
        int baseWorldZ = chunkZ << 4;

        int idx = 0;
        // 4×4 пикселя на чанк (каждый покрывает 4×4 блока)
        for (int pz = 0; pz < FogBiomeTexture.PIXELS_PER_CHUNK; pz++) {
            for (int px = 0; px < FogBiomeTexture.PIXELS_PER_CHUNK; px++) {
                // Суммируем параметры всех 16 блоков в этом пикселе
                float sumEmission = 0;
                float sumTargetDensity = 0;
                float sumHumidity = 0;
                float sumTimeSensitivity = 0;

                for (int dz = 0; dz < FogBiomeTexture.PIXELS_PER_CHUNK; dz++) {
                    for (int dx = 0; dx < FogBiomeTexture.PIXELS_PER_CHUNK; dx++) {
                        int localX = px * FogBiomeTexture.PIXELS_PER_CHUNK + dx;
                        int localZ = pz * FogBiomeTexture.PIXELS_PER_CHUNK + dz;
                        int worldX = baseWorldX + localX;
                        int worldZ = baseWorldZ + localZ;

                        BlockPos samplePos = new BlockPos(worldX, topY, worldZ);
                        RegistryEntry<Biome> biomeEntry = client.world.getBiome(samplePos);
                        FogBiomeParams params = FogBiomeParams.forBiome(biomeEntry);

                        sumEmission += params.emissionMultiplier;
                        sumTargetDensity += params.targetDensityBase;
                        sumHumidity += params.humidity;
                        sumTimeSensitivity += params.timeSensitivity;
                    }
                }

                // Усредняем
                float invCount = 1.0f / (FogBiomeTexture.PIXELS_PER_CHUNK * FogBiomeTexture.PIXELS_PER_CHUNK);
                array[idx    ] = sumEmission * invCount;
                array[idx + 1] = sumTargetDensity * invCount;
                array[idx + 2] = sumHumidity * invCount;
                array[idx + 3] = sumTimeSensitivity * invCount;
                idx += 4;
            }
        }
        return true;
    }

    public static void uploadReadyData() {
        synchronized (sharedStateLock) {
            int originX = currentOriginChunkX;
            int originZ = currentOriginChunkZ;
            int ringOffsetX = currentRingChunkOffsetX;
            int ringOffsetZ = currentRingChunkOffsetZ;

            int processed = 0;
            int index = 0;
            int limit = MAX_CHUNKS_PER_TICK + (burstFrames > 0 ? MAX_CHUNKS_PER_TICK : 0);

            while (processed < limit) {
                index = nextSetBit(readyMask, index);
                if (index < 0) break;

                int physicalX = index % FogWorldVolume.CHUNKS_X;
                int physicalZ = index / FogWorldVolume.CHUNKS_X;

                int currentWorldX = originX + floorMod(physicalX - ringOffsetX, FogWorldVolume.CHUNKS_X);
                int currentWorldZ = originZ + floorMod(physicalZ - ringOffsetZ, FogWorldVolume.CHUNKS_Z);

                if (preparedWorldChunkX[index] == currentWorldX &&
                        preparedWorldChunkZ[index] == currentWorldZ) {

                    FogBiomeTexture.uploadChunk(physicalX, physicalZ, preparedData[index]);
                    clearBit(readyMask, index);
                    processed++;
                } else {
                    clearBit(readyMask, index);
                    setBit(pendingMask, index);
                }
                index++;
            }
            if (burstFrames > 0) burstFrames--;
        }
    }

    public static void setBurst(int frames) {
        burstFrames = Math.max(burstFrames, frames);
    }
}