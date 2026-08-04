package su.divan2000.veila.client.render.fog;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.world.LightType;
import net.minecraft.world.chunk.ChunkNibbleArray;
import net.minecraft.world.chunk.light.ChunkLightProvider;
import net.minecraft.world.chunk.light.LightingProvider;

public final class FogLightProvider {

    public static final int SECTION_DATA_SIZE = 4096;

    private FogLightProvider() {
    }

    public static byte[] fillSectionIntoArray(int sectionX, int sectionY, int sectionZ) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null) return null;

        LightingProvider provider = client.world.getLightingProvider();

        // Прямой доступ к провайдерам через AccessWidener
        ChunkLightProvider<?, ?> blockProvider = provider.blockLightProvider;
        ChunkLightProvider<?, ?> skyProvider = provider.skyLightProvider;

        // Проверка на null (поля @Nullable)
        if (blockProvider == null || skyProvider == null) {
            return null;
        }

        // Используем ПУБЛИЧНЫЙ метод ChunkLightProvider.getLightSection()
        ChunkSectionPos sectionPos = ChunkSectionPos.from(sectionX, sectionY, sectionZ);

        ChunkNibbleArray blockArray = blockProvider.getLightSection(sectionPos);
        ChunkNibbleArray skyArray = skyProvider.getLightSection(sectionPos);

        if (blockArray == null && skyArray == null) {
            return null;
        }

        byte[] result = new byte[SECTION_DATA_SIZE];
        int index = 0;

        // Порядок заполнения: Z → Y → X (как в FogChunkProvider)
        for (int localZ = 0; localZ < 16; localZ++) {
            for (int localY = 0; localY < 16; localY++) {
                for (int localX = 0; localX < 16; localX++) {
                    int blockLight = (blockArray != null) ? blockArray.get(localX, localY, localZ) : 0;
                    int skyLight = (skyArray != null) ? skyArray.get(localX, localY, localZ) : 0;

                    result[index++] = FogLightVolume.packLight(blockLight, skyLight);
                }
            }
        }

        return result;
    }

    public static byte computeLightValue(BlockPos pos) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null) return FogLightVolume.DEFAULT_LIGHT;

        LightingProvider provider = client.world.getLightingProvider();
        int blockLight = provider.get(LightType.BLOCK).getLightLevel(pos);
        int skyLight = provider.get(LightType.SKY).getLightLevel(pos);

        return FogLightVolume.packLight(blockLight, skyLight);
    }
}