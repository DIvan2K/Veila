package su.divan2000.veila.client.render.fog;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.chunk.PalettedContainer;
import java.util.Arrays;

public final class FogChunkProvider {

    public static boolean isChunkLoaded(int chunkX, int chunkZ) {
        MinecraftClient client = MinecraftClient.getInstance();

        if (client.world == null) {
            return false;
        }

        return client.world.getChunkManager().getWorldChunk(chunkX, chunkZ, false) != null;
    }

    public static float computeVoxelValue(BlockState state) {
        if (state.isOf(Blocks.POPPY)) {
            return 0.2f;
        } else if (state.isOf(Blocks.GRASS)) {
            return 0.4f;
        } else {
            return 0.0f;
        }
    }

    public static boolean fillChunkIntoArray(int chunkX, int chunkZ, float[] array) {
        MinecraftClient client = MinecraftClient.getInstance();

        if (!isChunkLoaded(chunkX, chunkZ)) return false;

        WorldChunk chunk = client.world.getChunk(chunkX, chunkZ);

        ChunkSection[] sections = chunk.getSectionArray();
        int bottomY = client.world.getBottomY();
        int topYExclusive = bottomY + sections.length * 16;

        int index = 0;

        // Порядок циклов Z -> Y -> X критичен для glTexSubImage3D
        for (int z = 0; z < FogWorldVolume.CHUNK_SIZE; z++) {
            // Кэшируем секции и их состояние
            int currentSectionIndex = -1;
            ChunkSection currentSection = null;
            PalettedContainer<BlockState> currentContainer = null;
            boolean currentIsEmpty = false;

            for (int y = 0; y < FogWorldVolume.SIZE_Y; y++) {
                int worldY = FogWorldVolume.MIN_Y + y;

                // За пределами мира (например, ниже -64)
                if (worldY < bottomY || worldY >= topYExclusive) {
                    Arrays.fill(array, index, index + FogWorldVolume.CHUNK_SIZE, 0.0f);
                    index += FogWorldVolume.CHUNK_SIZE;
                    continue;
                }

                int newSectionIndex = (worldY - bottomY) >> 4;
                if (newSectionIndex != currentSectionIndex) {
                    currentSectionIndex = newSectionIndex;
                    currentSection = sections[currentSectionIndex];
                    if (currentSection != null) {
                        currentContainer = currentSection.getBlockStateContainer();
                        currentIsEmpty = currentSection.isEmpty();
                    } else {
                        currentContainer = null;
                        currentIsEmpty = true;
                    }
                }

                int localY = worldY & 15;

                // ОПТИМИЗАЦИЯ: Если текущая секция полностью пустая (только воздух)
                if (currentIsEmpty) {
                    Arrays.fill(array, index, index + FogWorldVolume.CHUNK_SIZE, 0.0f);
                    index += FogWorldVolume.CHUNK_SIZE;
                    continue;
                }

                // Предварительное вычисление базового индекса для строки Y и Z
                // Формула локального индекса в секции 16x16x16: (y << 8) | (z << 4) | x
                int baseIndex = (localY << 8) | (z << 4);

                for (int x = 0; x < FogWorldVolume.CHUNK_SIZE; x++) {
                    BlockState currentBlock = currentContainer.get(baseIndex | x);

                    array[index++] = computeVoxelValue(currentBlock);
                }
            }
        }

        return true;
    }
}