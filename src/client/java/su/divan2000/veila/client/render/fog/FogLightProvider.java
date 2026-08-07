package su.divan2000.veila.client.render.fog;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.world.chunk.ChunkNibbleArray;
import net.minecraft.world.chunk.light.ChunkLightProvider;
import net.minecraft.world.chunk.light.LightingProvider;

public final class FogLightProvider {

    public static final int SECTION_DATA_SIZE = 16 * 16 * 16;

    private FogLightProvider() {
    }

    public static byte[] fillBlockLightIntoArray(int sectionX, int sectionY, int sectionZ) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null) return null;

        LightingProvider provider = client.world.getLightingProvider();
        ChunkLightProvider<?, ?> blockProvider = provider.blockLightProvider;
        if (blockProvider == null) return null;

        ChunkSectionPos sectionPos = ChunkSectionPos.from(sectionX, sectionY, sectionZ);
        ChunkNibbleArray blockArray = blockProvider.getLightSection(sectionPos);

        if (blockArray == null) return null;

        // СОЗДАЁМ НОВЫЙ массив, а не используем ThreadLocal
        byte[] result = new byte[SECTION_DATA_SIZE];
        int index = 0;

        for (int localZ = 0; localZ < 16; localZ++) {
            for (int localY = 0; localY < 16; localY++) {
                for (int localX = 0; localX < 16; localX++) {
                    result[index++] = (byte) (blockArray.get(localX, localY, localZ) * 17);
                }
            }
        }
        return result;
    }

    public static byte[] fillSkyLightIntoArray(int sectionX, int sectionY, int sectionZ) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null) return null;

        LightingProvider provider = client.world.getLightingProvider();
        ChunkLightProvider<?, ?> skyProvider = provider.skyLightProvider;
        if (skyProvider == null) return null;

        ChunkSectionPos sectionPos = ChunkSectionPos.from(sectionX, sectionY, sectionZ);
        ChunkNibbleArray skyArray = skyProvider.getLightSection(sectionPos);

        if (skyArray == null) return null;

        // СОЗДАЁМ НОВЫЙ массив, а не используем ThreadLocal
        byte[] result = new byte[SECTION_DATA_SIZE];
        int index = 0;

        for (int localZ = 0; localZ < 16; localZ++) {
            for (int localY = 0; localY < 16; localY++) {
                for (int localX = 0; localX < 16; localX++) {
                    result[index++] = (byte) (skyArray.get(localX, localY, localZ) * 17);
                }
            }
        }
        return result;
    }
}