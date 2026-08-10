#version 150

uniform usampler3D WorldInfoSampler;
uniform sampler3D FogReadSampler;
uniform sampler3D SkyLightSampler;
uniform sampler2D BiomeParamsSampler;

uniform float GlobalEmissionMultiplier;
uniform float GlobalAbsorptionMultiplier;
uniform float GlobalDecay;
uniform float DiffusionRate;
uniform float UpDiffusion;
uniform float DownDiffusion;
uniform float HorizontalDiffusion;

uniform vec3 VoxelSize;
uniform float CurrentZ;

uniform float EmissionMultiplier;
uniform float TargetDensityMultiplier;
uniform float FogDayRandom;
uniform float RainMultiplier;
uniform float HeightFadeMax;

in vec2 texCoord;
out vec4 FragColor;

const float HEIGHT_FADE_MIN = 75.0;
const float MIN_Y = -64.0;
const float SIZE_Y = 384.0;

const float UNDERGROUND_TARGET_DENSITY = 0.008;  // Подземная дымка (слабее поверхностной)
const float UNDERGROUND_EMISSION = 1.0;

float getEmission(uint magnitude, bool isAbsorber) {
    if (isAbsorber || magnitude == 0u) return 0.0;
    return float(magnitude) / 63.0 * 0.05;
}

float getAbsorption(uint magnitude, bool isAbsorber) {
    if (!isAbsorber || magnitude == 0u) return 0.0;
    return float(magnitude) / 63.0 * 0.05;
}

void main() {
    vec3 uv = vec3(texCoord, CurrentZ);

    // Параметры биома
    vec4 biomeParams = texture(BiomeParamsSampler, uv.xz);
    float biomeEmission = biomeParams.r;
    float biomeTargetDensityBase = biomeParams.g;
    float biomeHumidity = biomeParams.b;
    float biomeTimeSensitivity = biomeParams.a;

    // Под землёй и в закрытых местах туман ведёт себя иначе
    float skyLight = texture(SkyLightSampler, uv).r;
    float skyLightSmooth = smoothstep(0.2, 0.8, skyLight);

    // === Emission ===
    float emissionTimeFactor = mix(1.0, EmissionMultiplier, biomeTimeSensitivity);

    float surfaceEmission = biomeEmission * emissionTimeFactor;
    float finalEmission = mix(UNDERGROUND_EMISSION, surfaceEmission, skyLightSmooth) * GlobalEmissionMultiplier;

    // === Target Density ===
    // 1. Определяем, туманный ли сегодня день
    float fogThreshold = 1.0 - biomeHumidity;
    float hasFogToday = step(fogThreshold, FogDayRandom);

    // В дождь дымка всегда (если humidity > 0)
    float hasRain = step(0.01, RainMultiplier);
    hasFogToday = max(hasFogToday, hasRain * step(0.01, biomeHumidity));

    // 2. Применяем зависимость от времени суток
    // Для plains (timeSensitivity = 1.0): дымка только в окно трапеции
    // Для джунглей (timeSensitivity = 0.3): дымка почти всегда
    float timeFactor = mix(1.0, TargetDensityMultiplier, biomeTimeSensitivity);

    // 3. Дымка плавно затухает к высоте 80-100
    float worldY = uv.y * SIZE_Y + MIN_Y;
    float heightFade = 1.0 - clamp((worldY - HEIGHT_FADE_MIN) / (HeightFadeMax - HEIGHT_FADE_MIN), 0.0, 1.0);

    // 4. Итоговая плотность
    float surfaceTargetDensity = biomeTargetDensityBase * hasFogToday * timeFactor * heightFade;
    float finalTargetDensity = mix(UNDERGROUND_TARGET_DENSITY, surfaceTargetDensity, skyLightSmooth);

    // Читаем воксель мира
    uint packedSelf = texture(WorldInfoSampler, uv).r;
    bool selfSolid = (packedSelf >= 128u);
    uint tempSelf = packedSelf;
    if (selfSolid) tempSelf -= 128u;
    bool selfIsAbsorber = (tempSelf >= 64u);
    if (selfIsAbsorber) tempSelf -= 64u;
    uint selfMagnitude = tempSelf;

    if (selfSolid) {
        FragColor = vec4(0.0);
        return;
    }

    float fogOld = texture(FogReadSampler, uv).r;
    float fogNew = fogOld;

    // Emission
    float emission = getEmission(selfMagnitude, selfIsAbsorber) * finalEmission;

    vec3 offsets[6];
    offsets[0] = vec3(VoxelSize.x, 0.0, 0.0);
    offsets[1] = vec3(-VoxelSize.x, 0.0, 0.0);
    offsets[2] = vec3(0.0, VoxelSize.y, 0.0);
    offsets[3] = vec3(0.0, -VoxelSize.y, 0.0);
    offsets[4] = vec3(0.0, 0.0, VoxelSize.z);
    offsets[5] = vec3(0.0, 0.0, -VoxelSize.z);

    for (int i = 0; i < 6; i++) {
        vec3 neighborUV = uv + offsets[i];
        uint packedNeighbor = texture(WorldInfoSampler, neighborUV).r;
        bool neighborSolid = (packedNeighbor >= 128u);
        uint tempN = packedNeighbor;
        if (neighborSolid) tempN -= 128u;
        bool neighborIsAbsorber = (tempN >= 64u);
        if (neighborIsAbsorber) tempN -= 64u;
        uint neighborMagnitude = tempN;
        if (neighborSolid) {
            emission += getEmission(neighborMagnitude, neighborIsAbsorber) * finalEmission;
        }
    }
    fogNew += emission;

    // Absorption
    float absorption = fogOld * getAbsorption(selfMagnitude, selfIsAbsorber) * GlobalAbsorptionMultiplier;
    for (int i = 0; i < 6; i++) {
        vec3 neighborUV = uv + offsets[i];
        uint packedNeighbor = texture(WorldInfoSampler, neighborUV).r;
        bool neighborSolid = (packedNeighbor >= 128u);
        uint tempN = packedNeighbor;
        if (neighborSolid) tempN -= 128u;
        bool neighborIsAbsorber = (tempN >= 64u);
        if (neighborIsAbsorber) tempN -= 64u;
        uint neighborMagnitude = tempN;
        if (neighborSolid) {
            absorption += fogOld * getAbsorption(neighborMagnitude, neighborIsAbsorber) * GlobalAbsorptionMultiplier;
        }
    }
    fogNew -= absorption;

    // Diffusion
    float diffusion = 0.0;
    vec3 uvRight = uv + offsets[0];
    uint packedRight = texture(WorldInfoSampler, uvRight).r;
    if (!(packedRight >= 128u)) {
        diffusion += (texture(FogReadSampler, uvRight).r - fogOld) * HorizontalDiffusion * DiffusionRate;
    }
    vec3 uvLeft = uv + offsets[1];
    uint packedLeft = texture(WorldInfoSampler, uvLeft).r;
    if (!(packedLeft >= 128u)) {
        diffusion += (texture(FogReadSampler, uvLeft).r - fogOld) * HorizontalDiffusion * DiffusionRate;
    }
    vec3 uvUp = uv + offsets[2];
    uint packedUp = texture(WorldInfoSampler, uvUp).r;
    if (!(packedUp >= 128u)) {
        diffusion += (texture(FogReadSampler, uvUp).r - fogOld) * UpDiffusion * DiffusionRate;
    }
    vec3 uvDown = uv + offsets[3];
    uint packedDown = texture(WorldInfoSampler, uvDown).r;
    if (!(packedDown >= 128u)) {
        diffusion += (texture(FogReadSampler, uvDown).r - fogOld) * DownDiffusion * DiffusionRate;
    }
    vec3 uvFront = uv + offsets[4];
    uint packedFront = texture(WorldInfoSampler, uvFront).r;
    if (!(packedFront >= 128u)) {
        diffusion += (texture(FogReadSampler, uvFront).r - fogOld) * HorizontalDiffusion * DiffusionRate;
    }
    vec3 uvBack = uv + offsets[5];
    uint packedBack = texture(WorldInfoSampler, uvBack).r;
    if (!(packedBack >= 128u)) {
        diffusion += (texture(FogReadSampler, uvBack).r - fogOld) * HorizontalDiffusion * DiffusionRate;
    }
    fogNew += diffusion;

    // Target Decay
    fogNew -= (fogOld - finalTargetDensity) * GlobalDecay;

    fogNew = clamp(fogNew, 0.0, 1.0);
    FragColor = vec4(fogNew, 0.0, 0.0, 1.0);
}