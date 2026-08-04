package su.divan2000.veila.client.render.fog;

public final class FogSimulationManager {

    private static boolean initialized = false;
    private static long lastSimulationTime = 0;

    // Симулируем каждые 100 мс (10 раз в секунду)
    private static final long SIMULATION_INTERVAL_NS = 100_000_000L;

    private static float globalEmissionMultiplier = 0.6f;
    private static float globalAbsorptionMultiplier = 1.0f;
    private static float globalDecay = 0.025f;
    private static float diffusionRate = 0.15f;
    private static float upDiffusion = 1.5f;
    private static float downDiffusion = 1.0f;
    private static float horizontalDiffusion = 1.0f;

    private FogSimulationManager() {
    }

    public static void init() {
        if (initialized) return;

        FogDensityTextures.init();
        FogSimulationShader.init();

        initialized = true;
        lastSimulationTime = System.nanoTime();
    }

    /**
     * Вызывается из RENDER THREAD в beginRender()
     */
    public static void update() {
        if (!initialized) return;

        long currentTime = System.nanoTime();

        if (currentTime - lastSimulationTime >= SIMULATION_INTERVAL_NS) {
            lastSimulationTime = currentTime;
            simulate();
        }
    }

    private static void simulate() {
        FogSimulationShader.simulate(
                globalEmissionMultiplier,
                globalAbsorptionMultiplier,
                globalDecay,
                diffusionRate,
                upDiffusion,
                downDiffusion,
                horizontalDiffusion
        );
    }

    public static int getCurrentDensityTexture() {
        return FogDensityTextures.getReadTexture();
    }

    public static void setGlobalEmissionMultiplier(float value) {
        globalEmissionMultiplier = value;
    }

    public static void setGlobalAbsorptionMultiplier(float value) {
        globalAbsorptionMultiplier = value;
    }

    public static void setGlobalDecay(float value) {
        globalDecay = value;
    }
}