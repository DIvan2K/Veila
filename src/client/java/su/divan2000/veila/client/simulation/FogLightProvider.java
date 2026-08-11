package su.divan2000.veila.client.simulation;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.world.chunk.ChunkNibbleArray;
import net.minecraft.world.chunk.light.ChunkLightProvider;
import net.minecraft.world.chunk.light.LightingProvider;

public final class FogLightProvider {

    public static final int SECTION_DATA_SIZE = 16 * 16 * 16;

    // Pre-allocated массивы для каждого индекса. Инициализируются лениво.
    private static byte[][] blockLightData;
    private static byte[][] skyLightData;

    private FogLightProvider() {
    }

    public static void init() {
        if (blockLightData != null) return;
        int total = FogLightStreamer.TOTAL_SECTIONS;
        blockLightData = new byte[total][SECTION_DATA_SIZE];
        skyLightData = new byte[total][SECTION_DATA_SIZE];
    }

    /**
     * Читает block light напрямую в pre-allocated массив.
     * Возвращает true если данные успешно прочитаны.
     */
    public static boolean fillBlockLightIntoArray(int sectionX, int sectionY, int sectionZ, int index) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null) return false;

        LightingProvider provider = client.world.getLightingProvider();
        ChunkLightProvider<?, ?> blockProvider = provider.blockLightProvider;
        if (blockProvider == null) return false;

        ChunkSectionPos sectionPos = ChunkSectionPos.from(sectionX, sectionY, sectionZ);
        ChunkNibbleArray blockArray = blockProvider.getLightSection(sectionPos);
        if (blockArray == null) return false;

        byte[] result = blockLightData[index];
        int idx = 0;

        for (int localZ = 0; localZ < 16; localZ++) {
            for (int localY = 0; localY < 16; localY++) {
                for (int localX = 0; localX < 16; localX++) {
                    result[idx++] = (byte) (blockArray.get(localX, localY, localZ) * 17);
                }
            }
        }
        return true;
    }

    /**
     * Читает sky light напрямую в pre-allocated массив.
     */
    public static boolean fillSkyLightIntoArray(int sectionX, int sectionY, int sectionZ, int index) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null) return false;

        LightingProvider provider = client.world.getLightingProvider();
        ChunkLightProvider<?, ?> skyProvider = provider.skyLightProvider;
        if (skyProvider == null) return false;

        ChunkSectionPos sectionPos = ChunkSectionPos.from(sectionX, sectionY, sectionZ);
        ChunkNibbleArray skyArray = skyProvider.getLightSection(sectionPos);
        if (skyArray == null) return false;

        byte[] result = skyLightData[index];
        int idx = 0;

        for (int localZ = 0; localZ < 16; localZ++) {
            for (int localY = 0; localY < 16; localY++) {
                for (int localX = 0; localX < 16; localX++) {
                    result[idx++] = (byte) (skyArray.get(localX, localY, localZ) * 17);
                }
            }
        }
        return true;
    }

    public static byte[] getBlockLightData(int index) {
        return blockLightData[index];
    }

    public static byte[] getSkyLightData(int index) {
        return skyLightData[index];
    }
}