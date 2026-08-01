package su.divan2000.veila.client.render.fog;

import net.minecraft.block.BlockState;

import java.util.concurrent.ConcurrentLinkedQueue;

public final class FogChunkStreamer {

    private enum ChunkStatus {
        PENDING,
        LOADED
    }

    // Очередь изменений блоков (потокобезопасная)
    private static final ConcurrentLinkedQueue<BlockChangeEvent> blockChangeQueue =
            new ConcurrentLinkedQueue<>();

    private static final int TOTAL_CHUNKS =
            FogWorldVolume.CHUNKS_X * FogWorldVolume.CHUNKS_Z;

    private static final int CHUNK_DATA_SIZE =
            FogWorldVolume.CHUNK_SIZE *
                    FogWorldVolume.SIZE_Y *
                    FogWorldVolume.CHUNK_SIZE;

    private static final int MAX_CHUNKS_PER_TICK = 4;

    private static final ChunkStatus[] statuses = new ChunkStatus[TOTAL_CHUNKS];
    private static final boolean[] readyToUpload = new boolean[TOTAL_CHUNKS];

    private static final byte[][] preparedData = new byte[TOTAL_CHUNKS][CHUNK_DATA_SIZE];
    private static final int[] preparedWorldChunkX = new int[TOTAL_CHUNKS];
    private static final int[] preparedWorldChunkZ = new int[TOTAL_CHUNKS];

    private static volatile int currentOriginChunkX;
    private static volatile int currentOriginChunkZ;
    private static volatile int currentRingChunkOffsetX;
    private static volatile int currentRingChunkOffsetZ;

    private static boolean firstUpdate = true;

    private FogChunkStreamer() {
    }

    private record BlockChangeEvent(
            int chunkX,
            int chunkZ,
            int blockX,
            int blockY,
            int blockZ,
            BlockState newState
    ) {}

    // Вызывается из любого потока (в том числе серверного)
    public static void onBlockChanged(
            int chunkX,
            int chunkZ,
            int blockX,
            int blockY,
            int blockZ,
            BlockState newState
    ) {
        blockChangeQueue.add(new BlockChangeEvent(chunkX, chunkZ, blockX, blockY, blockZ, newState));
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
            markAllPending(newOriginChunkX, newOriginChunkZ);
            firstUpdate = false;
            return;
        }

        int dx = newOriginChunkX - oldOriginChunkX;
        int dz = newOriginChunkZ - oldOriginChunkZ;

        if (dx == 0 && dz == 0) {
            uploadReadyData();
            return;
        }

        if (Math.abs(dx) >= FogWorldVolume.CHUNKS_X ||
                Math.abs(dz) >= FogWorldVolume.CHUNKS_Z) {
            markAllPending(newOriginChunkX, newOriginChunkZ);
            uploadReadyData();
            return;
        }

        if (dx > 0) {
            for (int i = 0; i < dx; i++) {
                int worldChunkX = newOriginChunkX + FogWorldVolume.CHUNKS_X - dx + i;
                for (int z = 0; z < FogWorldVolume.CHUNKS_Z; z++) {
                    markSlotPending(worldChunkX, newOriginChunkZ + z);
                }
            }
        }

        if (dx < 0) {
            for (int i = 0; i < -dx; i++) {
                int worldChunkX = newOriginChunkX + i;
                for (int z = 0; z < FogWorldVolume.CHUNKS_Z; z++) {
                    markSlotPending(worldChunkX, newOriginChunkZ + z);
                }
            }
        }

        if (dz > 0) {
            for (int x = 0; x < FogWorldVolume.CHUNKS_X; x++) {
                int worldChunkX = newOriginChunkX + x;
                for (int i = 0; i < dz; i++) {
                    int worldChunkZ = newOriginChunkZ + FogWorldVolume.CHUNKS_Z - dz + i;
                    markSlotPending(worldChunkX, worldChunkZ);
                }
            }
        }

        if (dz < 0) {
            for (int x = 0; x < FogWorldVolume.CHUNKS_X; x++) {
                int worldChunkX = newOriginChunkX + x;
                for (int i = 0; i < -dz; i++) {
                    int worldChunkZ = newOriginChunkZ + i;
                    markSlotPending(worldChunkX, worldChunkZ);
                }
            }
        }

        uploadReadyData();
    }

    // Обрабатывает очередь изменений блоков (только в render thread)
    public static void processBlockChanges() {
        BlockChangeEvent event;
        while ((event = blockChangeQueue.poll()) != null) {
            processSingleBlockChange(event);
        }
    }

    private static void processSingleBlockChange(BlockChangeEvent event) {
        int originX = currentOriginChunkX;
        int originZ = currentOriginChunkZ;
        int ringOffsetX = currentRingChunkOffsetX;
        int ringOffsetZ = currentRingChunkOffsetZ;

        // Проверяем, находится ли чанк в нашей области
        int relativeX = event.chunkX - originX;
        int relativeZ = event.chunkZ - originZ;

        if (relativeX < 0 || relativeX >= FogWorldVolume.CHUNKS_X ||
                relativeZ < 0 || relativeZ >= FogWorldVolume.CHUNKS_Z) {
            return; // Чанк вне области обработки
        }

        // Вычисляем физический индекс
        int physicalX = Math.floorMod(relativeX + ringOffsetX, FogWorldVolume.CHUNKS_X);
        int physicalZ = Math.floorMod(relativeZ + ringOffsetZ, FogWorldVolume.CHUNKS_Z);

        // Вычисляем позицию вокселя
        int localX = event.blockX & 15;
        int localZ = event.blockZ & 15;
        int yIndex = event.blockY - FogWorldVolume.MIN_Y;

        if (yIndex < 0 || yIndex >= FogWorldVolume.SIZE_Y) {
            return; // Y вне диапазона
        }

        // Вычисляем значение для этого вокселя
        byte value = FogChunkProvider.computePackedVoxelValue(event.newState());

        // Обновляем один воксель в текстуре
        FogWorldVolume.updateSingleVoxel(
                physicalX,
                physicalZ,
                localX,
                yIndex,
                localZ,
                value
        );
    }

    public static void processPending() {
        int originX = currentOriginChunkX;
        int originZ = currentOriginChunkZ;
        int ringOffsetX = currentRingChunkOffsetX;
        int ringOffsetZ = currentRingChunkOffsetZ;

        int processedCount = 0;

        for (int physicalIndex = 0; physicalIndex < TOTAL_CHUNKS; physicalIndex++) {
            if (statuses[physicalIndex] != ChunkStatus.PENDING) {
                continue;
            }

            if (processedCount >= MAX_CHUNKS_PER_TICK) {
                break;
            }

            int physicalX = physicalIndex % FogWorldVolume.CHUNKS_X;
            int physicalZ = physicalIndex / FogWorldVolume.CHUNKS_X;

            int worldChunkX = originX + Math.floorMod(
                    physicalX - ringOffsetX,
                    FogWorldVolume.CHUNKS_X
            );
            int worldChunkZ = originZ + Math.floorMod(
                    physicalZ - ringOffsetZ,
                    FogWorldVolume.CHUNKS_Z
            );

            if (FogChunkProvider.fillChunkIntoArray(worldChunkX, worldChunkZ, preparedData[physicalIndex])) {
                preparedWorldChunkX[physicalIndex] = worldChunkX;
                preparedWorldChunkZ[physicalIndex] = worldChunkZ;
                readyToUpload[physicalIndex] = true;
                processedCount++;
            }
        }
    }

    private static void markAllPending(int originChunkX, int originChunkZ) {
        for (int physicalZ = 0; physicalZ < FogWorldVolume.CHUNKS_Z; physicalZ++) {
            for (int physicalX = 0; physicalX < FogWorldVolume.CHUNKS_X; physicalX++) {
                int worldChunkX = originChunkX + physicalX;
                int worldChunkZ = originChunkZ + physicalZ;
                markSlotPending(worldChunkX, worldChunkZ);
            }
        }
    }

    private static void markSlotPending(int worldChunkX, int worldChunkZ) {
        int physicalX = Math.floorMod(worldChunkX, FogWorldVolume.CHUNKS_X);
        int physicalZ = Math.floorMod(worldChunkZ, FogWorldVolume.CHUNKS_Z);
        int physicalIndex = physicalZ * FogWorldVolume.CHUNKS_X + physicalX;

        FogWorldVolume.uploadZeros(physicalX, physicalZ);
        FogDensityTextures.clearColumn(physicalX, physicalZ);

        statuses[physicalIndex] = ChunkStatus.PENDING;
        readyToUpload[physicalIndex] = false;
    }

    public static void uploadReadyData() {
        int originX = currentOriginChunkX;
        int originZ = currentOriginChunkZ;
        int ringOffsetX = currentRingChunkOffsetX;
        int ringOffsetZ = currentRingChunkOffsetZ;

        for (int physicalIndex = 0; physicalIndex < TOTAL_CHUNKS; physicalIndex++) {
            if (!readyToUpload[physicalIndex]) {
                continue;
            }

            int physicalX = physicalIndex % FogWorldVolume.CHUNKS_X;
            int physicalZ = physicalIndex / FogWorldVolume.CHUNKS_X;

            int currentWorldX = originX + Math.floorMod(
                    physicalX - ringOffsetX,
                    FogWorldVolume.CHUNKS_X
            );
            int currentWorldZ = originZ + Math.floorMod(
                    physicalZ - ringOffsetZ,
                    FogWorldVolume.CHUNKS_Z
            );

            if (preparedWorldChunkX[physicalIndex] == currentWorldX &&
                    preparedWorldChunkZ[physicalIndex] == currentWorldZ) {

                FogWorldVolume.uploadChunkFromArray(
                        physicalX,
                        physicalZ,
                        preparedData[physicalIndex]
                );

                statuses[physicalIndex] = ChunkStatus.LOADED;
            }

            readyToUpload[physicalIndex] = false;
        }
    }
}