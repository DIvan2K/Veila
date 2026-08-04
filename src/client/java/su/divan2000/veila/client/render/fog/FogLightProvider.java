package su.divan2000.veila.client.render.fog;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.world.LightType;
import net.minecraft.world.chunk.ChunkNibbleArray;
import net.minecraft.world.chunk.light.ChunkLightProvider;
import net.minecraft.world.chunk.light.LightingProvider;

public final class FogLightProvider {

    // Размер массива для одной секции: 16×16×16×2 = 8192 (×2 для двух каналов)
    public static final int SECTION_DATA_SIZE = 16 * 16 * 16 * 2;

    private FogLightProvider() {
    }

    public static byte[] fillSectionIntoArray(int sectionX, int sectionY, int sectionZ) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null) return null;

        LightingProvider provider = client.world.getLightingProvider();

        ChunkLightProvider<?, ?> blockProvider = provider.blockLightProvider;
        ChunkLightProvider<?, ?> skyProvider = provider.skyLightProvider;

        if (blockProvider == null || skyProvider == null) {
            return null;
        }

        ChunkSectionPos sectionPos = ChunkSectionPos.from(sectionX, sectionY, sectionZ);

        ChunkNibbleArray blockArray = blockProvider.getLightSection(sectionPos);
        ChunkNibbleArray skyArray = skyProvider.getLightSection(sectionPos);

        if (blockArray == null && skyArray == null) {
            return null;
        }

        byte[] result = new byte[SECTION_DATA_SIZE];
        int index = 0;

        for (int localZ = 0; localZ < 16; localZ++) {
            for (int localY = 0; localY < 16; localY++) {
                for (int localX = 0; localX < 16; localX++) {
                    int blockLight = (blockArray != null) ? blockArray.get(localX, localY, localZ) : 0;
                    int skyLight = (skyArray != null) ? skyArray.get(localX, localY, localZ) : 0;

                    // Упаковка в два байта: R=blockLight, G=skyLight
                    FogLightVolume.packLight(blockLight, skyLight, result, index);
                    index += 2;
                }
            }
        }

        return result;
    }
}