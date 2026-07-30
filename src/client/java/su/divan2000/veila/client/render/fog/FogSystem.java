package su.divan2000.veila.client.render.fog;

import net.minecraft.client.MinecraftClient;

import java.nio.FloatBuffer;

public final class FogSystem {

    private static boolean initialized;

    private static int originChunkX;
    private static int originChunkZ;

    private static int ringChunkOffsetX;
    private static int ringChunkOffsetZ;

    private FogSystem() {
    }

    /*
     * Вызывается в начале render()
     *
     * Только Render Thread.
     */

    public static void beginRender() {

        if (!initialized) {
            initialize();
        }

        updateWindow();
    }

    /*
     * Вызывается каждый client tick.
     *
     * Пока пусто.
     */

    public static void tick() {

    }

    /*
     * Инициализация всей системы.
     */

    private static void initialize() {

        FogWorldVolume.init();

        initialized = true;
    }

    /*
     * Пока просто заполняем весь объём
     * тестовыми чанками.
     */

    private static void fillTestVolume() {

        for (int chunkZ = 0;
             chunkZ < FogWorldVolume.CHUNKS_Z;
             chunkZ++) {

            for (int chunkX = 0;
                 chunkX < FogWorldVolume.CHUNKS_X;
                 chunkX++) {

                FloatBuffer buffer =
                        FogWorldVolume.chunkBuffer();

                FogChunkProvider.fillChunk(
                        originChunkX + chunkX,
                        originChunkZ + chunkZ,
                        buffer
                );

                buffer.flip();

                FogWorldVolume.uploadChunk(
                        chunkX,
                        chunkZ,
                        buffer
                );
            }
        }
    }

    private static void updateWindow() {

        MinecraftClient client = MinecraftClient.getInstance();

        if (client.world == null || client.player == null)
            return;

        int playerChunkX = client.player.getBlockX() >> 4;
        int playerChunkZ = client.player.getBlockZ() >> 4;

        int newOriginChunkX =
                playerChunkX - FogWorldVolume.CHUNKS_X / 2;

        int newOriginChunkZ =
                playerChunkZ - FogWorldVolume.CHUNKS_Z / 2;

        if (newOriginChunkX == originChunkX &&
                newOriginChunkZ == originChunkZ)
            return;

        int oldOriginChunkX = originChunkX;
        int oldOriginChunkZ = originChunkZ;

        originChunkX = newOriginChunkX;
        originChunkZ = newOriginChunkZ;

        FogChunkStreamer.update(
                oldOriginChunkX,
                oldOriginChunkZ,
                originChunkX,
                originChunkZ
        );

        ringChunkOffsetX =
                Math.floorMod(originChunkX,
                        FogWorldVolume.CHUNKS_X);

        ringChunkOffsetZ =
                Math.floorMod(originChunkZ,
                        FogWorldVolume.CHUNKS_Z);
    }

    public static int originChunkX() {
        return originChunkX;
    }

    public static int originChunkZ() {
        return originChunkZ;
    }

    public static int ringChunkOffsetX() {
        return ringChunkOffsetX;
    }

    public static int ringChunkOffsetZ() {
        return ringChunkOffsetZ;
    }
}