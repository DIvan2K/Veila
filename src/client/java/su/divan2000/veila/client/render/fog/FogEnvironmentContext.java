package su.divan2000.veila.client.render.fog;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;

public final class FogEnvironmentContext {

    private static float emissionMultiplier = 1.0f;
    private static float targetDensityMultiplier = 0.0f;
    private static float fogDayRandom = 0.5f;
    private static float rainMultiplier = 0.0f;
    private static float heightFadeMax = 90.0f;  // НОВОЕ

    private static float smoothEmission = 1.0f;
    private static float smoothTargetDensity = 0.0f;
    private static float smoothRain = 0.0f;

    private static SimpleNoiseSampler dayNoise;
    private static Identifier lastWorldId = null;

    private FogEnvironmentContext() {}

    public static void init() {
        dayNoise = new SimpleNoiseSampler(12345L);
    }

    public static void update(float tickDelta) {
        MinecraftClient client = MinecraftClient.getInstance();
        World world = client.world;
        if (world == null) return;

        Identifier worldId = world.getRegistryKey().getValue();
        if (!worldId.equals(lastWorldId)) {
            lastWorldId = worldId;
            long seed = worldId.toString().hashCode();
            dayNoise = new SimpleNoiseSampler(seed);
        }

        long timeOfDay = world.getTimeOfDay() % 24000L;
        long totalDays = world.getTimeOfDay() / 24000L;
        float timeOfDayNorm = timeOfDay/24000.0F;

        // === 1. Трапеция для EMISSION ===
        double noiseValue = dayNoise.sample(totalDays * 0.05, 0);
        float dayOffset = (float)(noiseValue * 1000);

        float p1 = 16000 - dayOffset;
        float p2 = 20000;
        float p3 = 23000;
        float p4 = 3000 + dayOffset;

        float baseEmission = trapezoid(timeOfDay, p1, p2, p3, p4);

        float rain = world.getRainGradient(tickDelta);
        float thunder = world.getThunderGradient(tickDelta);
        float weatherBoost = 1.0f + rain * 2.0f + thunder * 1.0f;

        float rawEmission = (baseEmission + 0.1f) * weatherBoost;

        // === 2. Трапеция для TARGET DENSITY ===
        // РАСШИРЕННОЕ окно: 18000-6000 (полночь - полдень)
        // Это 12 часов игрового времени = 10 минут реального
        float t1 = 18000;  // полночь
        float t2 = 20000;  // 02:00
        float t3 = 4000;   // 10:00
        float t4 = 6000;   // полдень

        float baseTargetDensity = trapezoid(timeOfDay, t1, t2, t3, t4);
        float rainFactor = rain + thunder * 0.5f;
        float rawTargetDensity = Math.max(baseTargetDensity, rainFactor);

        // === 3. Случайное значение для "туманного дня" ===
        double dayNoiseValue = dayNoise.sample(totalDays * 0.1, 100);
        float rawFogDayRandom = (float)(0.5 + dayNoiseValue * 0.5);

        // === 4. HeightFadeMax (110 +15/-20 от дневного шума) ===
        double heightNoise = dayNoise.sample(totalDays * 0.5, 200)+dayNoise.sample(timeOfDayNorm*2, totalDays)*0.25;
        float rawHeightFadeMax = 110.0f + (float)(heightNoise * 15.0);
        rawHeightFadeMax = Math.max(90.0f, Math.min(125.0f, rawHeightFadeMax));

        // === 5. Сглаживание ===
        float lerpSpeed = 0.08f;
        smoothEmission = lerp(smoothEmission, rawEmission, lerpSpeed);
        smoothTargetDensity = lerp(smoothTargetDensity, rawTargetDensity, lerpSpeed * 2.0f);
        smoothRain = lerp(smoothRain, rainFactor, lerpSpeed * 2.0f);

        fogDayRandom = rawFogDayRandom;
        heightFadeMax = rawHeightFadeMax + rain*100;  // Не сглаживаем, постоянен в течение дня

        emissionMultiplier = smoothEmission;
        targetDensityMultiplier = smoothTargetDensity;
        rainMultiplier = smoothRain;
    }

    private static float trapezoid(float x, float p1, float p2, float p3, float p4) {
        x = ((x % 24000) + 24000) % 24000;

        if (p4 < p1) {
            if (x < p4) x += 24000;
            if (p2 < p1) p2 += 24000;
            if (p3 < p1) p3 += 24000;
            p4 += 24000;
        }

        if (x < p1) return 0.0f;
        if (x < p2) return (x - p1) / (p2 - p1);
        if (x < p3) return 1.0f;
        if (x < p4) return 1.0f - (x - p3) / (p4 - p3);
        return 0.0f;
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    public static float getEmissionMultiplier() { return emissionMultiplier; }
    public static float getTargetDensityMultiplier() { return targetDensityMultiplier; }
    public static float getFogDayRandom() { return fogDayRandom; }
    public static float getRainMultiplier() { return rainMultiplier; }
    public static float getHeightFadeMax() { return heightFadeMax; }
}