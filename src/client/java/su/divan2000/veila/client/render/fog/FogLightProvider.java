package su.divan2000.veila.client.render.fog;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.world.chunk.ChunkNibbleArray;
import net.minecraft.world.chunk.light.ChunkLightProvider;
import net.minecraft.world.chunk.light.LightingProvider;

public final class FogLightProvider {

    // Размер массива для одной секции: 16×16×16×2 = 8192 (×2 для двух каналов)
    public static final int SECTION_DATA_SIZE = 16 * 16 * 16 * 2;

    // Pre-allocated buffer для чтения одной секции из LightingProvider
    // используется в fillSectionIntoArray для избежания аллокаций
    private static final byte[] SECTION_BUFFER = new byte[SECTION_DATA_SIZE];

    // Флаг для отслеживания используется ли буфер сейчас (защита от race condition)
    // Так как fillSectionIntoArray может вызываться из разных потоков,
    // нужен второй буфер для параллельной работы
    private static final byte[] SECTION_BUFFER_ALT = new byte[SECTION_DATA_SIZE];
    private static volatile boolean bufferInUse = false;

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

        // Используем один из двух pre-allocated буферов (double buffering)
        byte[] result;
        if (!bufferInUse) {
            bufferInUse = true;
            result = SECTION_BUFFER;
        } else {
            result = SECTION_BUFFER_ALT;
        }

        int index = 0;

        for (int localZ = 0; localZ < 16; localZ++) {
            for (int localY = 0; localY < 16; localY++) {
                for (int localX = 0; localX < 16; localX++) {
                    int blockLight = (blockArray != null) ? blockArray.get(localX, localY, localZ) : 0;
                    int skyLight = (skyArray != null) ? skyArray.get(localX, localY, localZ) : 0;

                    FogLightVolume.packLight(blockLight, skyLight, result, index);
                    index += 2;
                }
            }
        }

        // Освобождаем буфер
        if (result == SECTION_BUFFER) {
            bufferInUse = false;
        }

        return result;
    }
}