package su.divan2000.veila.client.simulation;

import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.world.biome.Biome;

public final class FogBiomeParams {

    public float emissionMultiplier;
    public float targetDensityBase;
    public float humidity;
    public float timeSensitivity;

    public FogBiomeParams(float emission, float targetDensityBase,
                          float humidity, float timeSensitivity) {
        this.emissionMultiplier = emission;
        this.targetDensityBase = targetDensityBase;
        this.humidity = humidity;
        this.timeSensitivity = timeSensitivity;
    }

    public static FogBiomeParams forBiome(RegistryEntry<Biome> biomeEntry) {
        Biome biome = biomeEntry.value();

        // Полный идентификатор: "minecraft:plains", "biomesoplenty:cherry_blossom_grove"
        String biomeId = biomeEntry.getKey()
                .map(key -> key.getValue().toString())
                .orElse("minecraft:unknown");

        float emission = 1.0f;
        float targetDensity = 0.03f;
        float humidity = 0.5f;
        float timeSensitivity = 1.0f;

        switch (biomeId) {
            // === Ванильные пустыни (никогда нет дымки) ===
            case "minecraft:desert":
                emission = 0.1f;
                targetDensity = 0.0f;
                humidity = 0.0f;
                timeSensitivity = 1.0f;
                break;

            // === Ванильные бесплодные земли ===
            case "minecraft:badlands":
            case "minecraft:wooded_badlands":
            case "minecraft:eroded_badlands":
                emission = 0.15f;
                targetDensity = 0.0f;
                humidity = 0.05f;
                timeSensitivity = 1.0f;
                break;

            // === Ванильные джунгли ===
            case "minecraft:jungle":
            case "minecraft:bamboo_jungle":
                emission = 1.0f;
                targetDensity = 0.045f;
                humidity = 0.9f;
                timeSensitivity = 0.3f;
                break;

            case "minecraft:sparse_jungle":
                emission = 0.8f;
                targetDensity = 0.035f;
                humidity = 0.75f;
                timeSensitivity = 0.5f;
                break;

            // === Ванильные болота ===
            case "minecraft:swamp":
                emission = 1.5f;
                targetDensity = 0.09f;
                humidity = 0.9f;
                timeSensitivity = 0.4f;
                break;

            case "minecraft:mangrove_swamp":
                emission = 1.4f;
                targetDensity = 0.075f;
                humidity = 0.85f;
                timeSensitivity = 0.5f;
                break;

            // === Ванильные равнины ===
            case "minecraft:plains":
            case "minecraft:sunflower_plains":
                emission = 1.0f;
                targetDensity = 0.03f;
                humidity = 0.5f;
                timeSensitivity = 1.0f;
                break;

            case "minecraft:snowy_plains":
                emission = 0.85f;
                targetDensity = 0.035f;
                humidity = 0.55f;
                timeSensitivity = 0.9f;
                break;

            // === Ванильные луга и вишнёвые рощи ===
            case "minecraft:meadow":
            case "minecraft:cherry_grove":
                emission = 1.1f;
                targetDensity = 0.035f;
                humidity = 0.6f;
                timeSensitivity = 0.9f;
                break;

            // === Ванильные леса ===
            case "minecraft:forest":
            case "minecraft:flower_forest":
            case "minecraft:birch_forest":
            case "minecraft:old_growth_birch_forest":
                emission = 0.9f;
                targetDensity = 0.036f;
                humidity = 0.6f;
                timeSensitivity = 0.9f;
                break;

            case "minecraft:dark_forest":
                emission = 1.0f;
                targetDensity = 0.04f;
                humidity = 0.65f;
                timeSensitivity = 0.85f;
                break;

            case "minecraft:mushroom_fields":
                emission = 0.7f;
                targetDensity = 0.025f;
                humidity = 0.5f;
                timeSensitivity = 0.8f;
                break;

            // === Ванильная тайга ===
            case "minecraft:taiga":
            case "minecraft:snowy_taiga":
                emission = 0.85f;
                targetDensity = 0.038f;
                humidity = 0.6f;
                timeSensitivity = 0.9f;
                break;

            case "minecraft:old_growth_pine_taiga":
            case "minecraft:old_growth_spruce_taiga":
                emission = 0.95f;
                targetDensity = 0.042f;
                humidity = 0.7f;
                timeSensitivity = 0.8f;
                break;

            // === Ванильные саванны ===
            case "minecraft:savanna":
            case "minecraft:savanna_plateau":
            case "minecraft:windswept_savanna":
                emission = 0.2f;
                targetDensity = 0.005f;
                humidity = 0.1f;
                timeSensitivity = 1.0f;
                break;

            // === Ванильные горы ===
            case "minecraft:windswept_hills":
            case "minecraft:windswept_gravelly_hills":
            case "minecraft:windswept_forest":
                emission = 0.6f;
                targetDensity = 0.02f;
                humidity = 0.35f;
                timeSensitivity = 1.0f;
                break;

            case "minecraft:grove":
                emission = 0.7f;
                targetDensity = 0.025f;
                humidity = 0.4f;
                timeSensitivity = 0.9f;
                break;

            case "minecraft:snowy_slopes":
                emission = 0.65f;
                targetDensity = 0.022f;
                humidity = 0.35f;
                timeSensitivity = 0.95f;
                break;

            case "minecraft:jagged_peaks":
            case "minecraft:frozen_peaks":
            case "minecraft:stony_peaks":
                emission = 0.5f;
                targetDensity = 0.015f;
                humidity = 0.25f;
                timeSensitivity = 1.0f;
                break;

            // === Ванильные побережья ===
            case "minecraft:beach":
            case "minecraft:snowy_beach":
                emission = 0.75f;
                targetDensity = 0.028f;
                humidity = 0.6f;
                timeSensitivity = 0.85f;
                break;

            case "minecraft:stony_shore":
                emission = 0.6f;
                targetDensity = 0.02f;
                humidity = 0.45f;
                timeSensitivity = 0.9f;
                break;

            // === Ванильные реки ===
            case "minecraft:river":
                emission = 0.8f;
                targetDensity = 0.032f;
                humidity = 0.65f;
                timeSensitivity = 0.8f;
                break;

            case "minecraft:frozen_river":
                emission = 0.7f;
                targetDensity = 0.035f;
                humidity = 0.6f;
                timeSensitivity = 0.85f;
                break;

            // === Ванильные океаны ===
            case "minecraft:warm_ocean":
                emission = 0.9f;
                targetDensity = 0.035f;
                humidity = 0.7f;
                timeSensitivity = 0.7f;
                break;

            case "minecraft:lukewarm_ocean":
            case "minecraft:deep_lukewarm_ocean":
                emission = 0.85f;
                targetDensity = 0.032f;
                humidity = 0.65f;
                timeSensitivity = 0.75f;
                break;

            case "minecraft:ocean":
            case "minecraft:deep_ocean":
                emission = 0.8f;
                targetDensity = 0.03f;
                humidity = 0.65f;
                timeSensitivity = 0.8f;
                break;

            case "minecraft:cold_ocean":
            case "minecraft:deep_cold_ocean":
                emission = 0.75f;
                targetDensity = 0.035f;
                humidity = 0.6f;
                timeSensitivity = 0.85f;
                break;

            case "minecraft:frozen_ocean":
            case "minecraft:deep_frozen_ocean":
                emission = 0.7f;
                targetDensity = 0.038f;
                humidity = 0.55f;
                timeSensitivity = 0.9f;
                break;

            case "minecraft:ice_spikes":
                emission = 0.7f;
                targetDensity = 0.04f;
                humidity = 0.6f;
                timeSensitivity = 0.85f;
                break;

            // === Ванильный Незер ===
            case "minecraft:nether_wastes":
            case "minecraft:soul_sand_valley":
            case "minecraft:basalt_deltas":
            case "minecraft:crimson_forest":
            case "minecraft:warped_forest":
                emission = 0.05f;
                targetDensity = 0.0f;
                humidity = 0.0f;
                timeSensitivity = 1.0f;
                break;

            // === Ванильный Край ===
            case "minecraft:the_end":
            case "minecraft:small_end_islands":
            case "minecraft:end_midlands":
            case "minecraft:end_highlands":
            case "minecraft:end_barrens":
                emission = 0.05f;
                targetDensity = 0.0f;
                humidity = 0.0f;
                timeSensitivity = 1.0f;
                break;

            case "minecraft:the_void":
                emission = 0.0f;
                targetDensity = 0.0f;
                humidity = 0.0f;
                timeSensitivity = 1.0f;
                break;

            // === Примеры модовых биомов (можно добавлять свои) ===
            // Biomes O' Plenty
            case "biomesoplenty:cherry_blossom_grove":
                emission = 1.1f;
                targetDensity = 0.035f;
                humidity = 0.65f;
                timeSensitivity = 0.85f;
                break;

            case "biomesoplenty:lavender_field":
                emission = 1.0f;
                targetDensity = 0.03f;
                humidity = 0.55f;
                timeSensitivity = 0.9f;
                break;

            case "biomesoplenty:wetland":
                emission = 1.3f;
                targetDensity = 0.06f;
                humidity = 0.8f;
                timeSensitivity = 0.6f;
                break;

            // Terrestria
            case "terrestria:redwood_forest":
                emission = 1.0f;
                targetDensity = 0.04f;
                humidity = 0.7f;
                timeSensitivity = 0.8f;
                break;

            // Traverse
            case "traverse:autumnal_wooded_hills":
                emission = 0.9f;
                targetDensity = 0.035f;
                humidity = 0.6f;
                timeSensitivity = 0.9f;
                break;

            // === Fallback для неизвестных биомов ===
            default:
                float temperature = biome.getTemperature();
                float downfall = biome.weather.downfall();

                humidity = downfall;
                emission = 0.7f + downfall * 0.6f;
                targetDensity = downfall * 0.06f;
                timeSensitivity = 1.0f - downfall * 0.5f;

                if (temperature < 0.3f) {
                    emission *= 1.2f;
                    targetDensity *= 1.3f;
                }
                break;
        }

        return new FogBiomeParams(emission, targetDensity, humidity, timeSensitivity);
    }

    public void pack(float[] array, int offset) {
        array[offset    ] = emissionMultiplier;
        array[offset + 1] = targetDensityBase;
        array[offset + 2] = humidity;
        array[offset + 3] = timeSensitivity;
    }
}