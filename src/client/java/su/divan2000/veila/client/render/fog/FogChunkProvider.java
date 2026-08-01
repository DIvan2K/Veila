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

    public static boolean fillChunkIntoArray(int chunkX, int chunkZ, byte[] array) {
        MinecraftClient client = MinecraftClient.getInstance();

        if (!isChunkLoaded(chunkX, chunkZ)) return false;

        WorldChunk chunk = client.world.getChunk(chunkX, chunkZ);

        ChunkSection[] sections = chunk.getSectionArray();
        int bottomY = client.world.getBottomY();
        int topYExclusive = bottomY + sections.length * 16;

        int index = 0;
        byte airValue = FogBlockRegistry.getPackedProperties(Blocks.AIR.getDefaultState());

        for (int z = 0; z < FogWorldVolume.CHUNK_SIZE; z++) {
            int currentSectionIndex = -1;
            ChunkSection currentSection = null;
            PalettedContainer<BlockState> currentContainer = null;
            boolean currentIsEmpty = false;

            for (int y = 0; y < FogWorldVolume.SIZE_Y; y++) {
                int worldY = FogWorldVolume.MIN_Y + y;

                if (worldY < bottomY || worldY >= topYExclusive) {
                    Arrays.fill(array, index, index + FogWorldVolume.CHUNK_SIZE, airValue);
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

                if (currentIsEmpty) {
                    Arrays.fill(array, index, index + FogWorldVolume.CHUNK_SIZE, airValue);
                    index += FogWorldVolume.CHUNK_SIZE;
                    continue;
                }

                int baseIndex = (localY << 8) | (z << 4);

                for (int x = 0; x < FogWorldVolume.CHUNK_SIZE; x++) {
                    BlockState currentBlock = currentContainer.get(baseIndex | x);
                    array[index++] = FogBlockRegistry.getPackedProperties(currentBlock);
                }
            }
        }

        return true;
    }

    public static byte computePackedVoxelValue(BlockState state) {
        return FogBlockRegistry.getPackedProperties(state);
    }
}