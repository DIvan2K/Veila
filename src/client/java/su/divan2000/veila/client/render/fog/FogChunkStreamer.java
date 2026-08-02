package su.divan2000.veila.client.render.fog;

import net.minecraft.block.BlockState;

import java.util.concurrent.ConcurrentLinkedQueue;

public final class FogChunkStreamer {

    private enum ChunkStatus {
        PENDING,
        LOADED
    }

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

    private static final int MAX_REGIONS = 16;
    private static final int[] regionPhysX = new int[MAX_REGIONS];
    private static final int[] regionPhysZ = new int[MAX_REGIONS];
    private static final int[] regionWidth = new int[MAX_REGIONS];
    private static final int[] regionDepth = new int[MAX_REGIONS];
    private static int regionCount = 0;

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

    public static void onBlockChanged(
            int chunkX, int chunkZ,
            int blockX, int blockY, int blockZ,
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

    private static void collectRegions(
            int worldX, int worldZ,
            int countX, int countZ
    ) {
        int[] xStarts = new int[2];
        int[] xCounts = new int[2];
        int xSegCount = splitIntoSegments(worldX, countX, FogWorldVolume.CHUNKS_X, xStarts, xCounts);

        int[] zStarts = new int[2];
        int[] zCounts = new int[2];
        int zSegCount = splitIntoSegments(worldZ, countZ, FogWorldVolume.CHUNKS_Z, zStarts, zCounts);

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

    private static void markPendingRange(
            int worldX, int worldZ,
            int countX, int countZ
    ) {
        for (int i = 0; i < countX; i++) {
            for (int j = 0; j < countZ; j++) {
                int wx = worldX + i;
                int wz = worldZ + j;
                int physicalX = Math.floorMod(wx, FogWorldVolume.CHUNKS_X);
                int physicalZ = Math.floorMod(wz, FogWorldVolume.CHUNKS_Z);
                int physicalIndex = physicalZ * FogWorldVolume.CHUNKS_X + physicalX;
                statuses[physicalIndex] = ChunkStatus.PENDING;
                readyToUpload[physicalIndex] = false;
            }
        }
    }

    private static void markAllPending(int originChunkX, int originChunkZ) {
        regionCount = 1;
        regionPhysX[0] = 0;
        regionPhysZ[0] = 0;
        regionWidth[0] = FogWorldVolume.CHUNKS_X;
        regionDepth[0] = FogWorldVolume.CHUNKS_Z;

        for (int i = 0; i < TOTAL_CHUNKS; i++) {
            statuses[i] = ChunkStatus.PENDING;
            readyToUpload[i] = false;
        }

        FogWorldVolume.clearRegions(regionPhysX, regionPhysZ, regionWidth, regionDepth, regionCount);
        FogDensityTextures.clearRegions(regionPhysX, regionPhysZ, regionWidth, regionDepth, regionCount);
    }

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

        int relativeX = event.chunkX() - originX;
        int relativeZ = event.chunkZ() - originZ;

        if (relativeX < 0 || relativeX >= FogWorldVolume.CHUNKS_X ||
                relativeZ < 0 || relativeZ >= FogWorldVolume.CHUNKS_Z) {
            return;
        }

        int physicalX = Math.floorMod(relativeX + ringOffsetX, FogWorldVolume.CHUNKS_X);
        int physicalZ = Math.floorMod(relativeZ + ringOffsetZ, FogWorldVolume.CHUNKS_Z);

        int localX = event.blockX() & 15;
        int localZ = event.blockZ() & 15;
        int yIndex = event.blockY() - FogWorldVolume.MIN_Y;

        if (yIndex < 0 || yIndex >= FogWorldVolume.SIZE_Y) {
            return;
        }

        byte value = FogChunkProvider.computePackedVoxelValue(event.newState());

        FogWorldVolume.updateSingleVoxel(physicalX, physicalZ, localX, yIndex, localZ, value);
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