package su.divan2000.veila.client.render.fog;

import net.minecraft.client.MinecraftClient;

public final class FogSystem {

    private static boolean initialized;

    private static int originChunkX;
    private static int originChunkZ;

    private static int ringChunkOffsetX;
    private static int ringChunkOffsetZ;

    private FogSystem() {
    }

    public static void beginRender(float tickDelta) {

        if (!initialized) {
            initialize();
        }

        updateWindow();

        // Блоки и density: загружаем готовые данные
        FogChunkStreamer.uploadReadyData();

        // Блоки и density: обрабатываем изменения
        FogChunkStreamer.processBlockChanges();

        // Освещение: загружаем готовые секции + инкрементальные обновления (render thread)
        FogLightStreamer.uploadReadySections();

        // Биомы
        FogBiomeStreamer.uploadReadyData();

        FogEnvironmentContext.update(tickDelta);

        FogSimulationManager.update();
    }

    public static void tick() {
        // Блоки: initial load в client thread
        FogChunkStreamer.processPending();

        // Освещение: читаем данные секций (client thread, без OpenGL)
        FogLightStreamer.prepareAllSections();

        // Читаем биомы в client thread
        FogBiomeStreamer.processPending();
    }

    private static void initialize() {
        FogWorldVolume.init();
        FogLightVolume.init();
        FogLightStreamer.init();
        FogSimulationManager.init();
        FogBiomeTexture.init();
        FogEnvironmentContext.init();
        initialized = true;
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

        ringChunkOffsetX =
                Math.floorMod(originChunkX,
                        FogWorldVolume.CHUNKS_X);

        ringChunkOffsetZ =
                Math.floorMod(originChunkZ,
                        FogWorldVolume.CHUNKS_Z);

        FogChunkStreamer.update(
                oldOriginChunkX,
                oldOriginChunkZ,
                originChunkX,
                originChunkZ,
                ringChunkOffsetX,
                ringChunkOffsetZ
        );

        // Освещение: помечаем новые секции для initial load
        FogLightStreamer.update(
                oldOriginChunkX,
                oldOriginChunkZ,
                originChunkX,
                originChunkZ,
                ringChunkOffsetX,
                ringChunkOffsetZ
        );

        // Вызов FogBiomeStreamer.update после FogLightStreamer.update
        FogBiomeStreamer.update(
                oldOriginChunkX, oldOriginChunkZ,
                originChunkX, originChunkZ,
                ringChunkOffsetX, ringChunkOffsetZ
        );

        // Boost uploads for a few frames to catch up after a window shift
        FogChunkStreamer.setBurst(8);
        FogLightStreamer.setBurst(8);
        FogBiomeStreamer.setBurst(8);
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