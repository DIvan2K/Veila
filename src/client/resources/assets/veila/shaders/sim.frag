#version 150

uniform usampler3D WorldInfoSampler;
uniform sampler3D FogReadSampler;

uniform float GlobalEmissionMultiplier;
uniform float GlobalAbsorptionMultiplier;
uniform float GlobalDecay;
uniform float DiffusionRate;
uniform float UpDiffusion;
uniform float DownDiffusion;
uniform float HorizontalDiffusion;

uniform vec3 VoxelSize;
uniform float CurrentZ;

in vec2 texCoord;
out vec4 FragColor;

// Получение эмиссии из magnitude
float getEmission(uint magnitude, bool isAbsorber) {
    if (isAbsorber || magnitude == 0u) return 0.0;
    return float(magnitude) / 63.0 * 0.05;
}

// Получение абсорбции из magnitude
float getAbsorption(uint magnitude, bool isAbsorber) {
    if (!isAbsorber || magnitude == 0u) return 0.0;
    return float(magnitude) / 63.0 * 0.05;
}

void main() {
    vec3 uv = vec3(texCoord, CurrentZ);

    // Читаем упакованное значение
    uint packedSelf = texture(WorldInfoSampler, uv).r;

    // Распаковываем через арифметику (битовые операции не доступны в GLSL 1.50)
    bool selfSolid = (packedSelf >= 128u);
    uint tempSelf = packedSelf;
    if (selfSolid) tempSelf -= 128u;

    bool selfIsAbsorber = (tempSelf >= 64u);
    if (selfIsAbsorber) tempSelf -= 64u;

    uint selfMagnitude = tempSelf;

    // Если solid, плотность всегда 0
    if (selfSolid) {
        FragColor = vec4(0.0);
        return;
    }

    // Читаем текущую плотность
    float fogOld = texture(FogReadSampler, uv).r;
    float fogNew = fogOld;

    // === 1. Emission ===
    float emission = 0.0;

    // Эмиссия от текущего вокселя (если non-solid источник)
    emission += getEmission(selfMagnitude, selfIsAbsorber) * GlobalEmissionMultiplier;

    // Эмиссия от соседних solid источников
    // Инициализируем массив через индексы (так надежнее в GLSL 1.50)
    vec3 offsets[6];
    offsets[0] = vec3(VoxelSize.x, 0.0, 0.0);   // +X
    offsets[1] = vec3(-VoxelSize.x, 0.0, 0.0);  // -X
    offsets[2] = vec3(0.0, VoxelSize.y, 0.0);   // +Y (Up)
    offsets[3] = vec3(0.0, -VoxelSize.y, 0.0);  // -Y (Down)
    offsets[4] = vec3(0.0, 0.0, VoxelSize.z);   // +Z
    offsets[5] = vec3(0.0, 0.0, -VoxelSize.z);  // -Z

    for (int i = 0; i < 6; i++) {
        vec3 neighborUV = uv + offsets[i];
        uint packedNeighbor = texture(WorldInfoSampler, neighborUV).r;

        // Распаковываем соседа
        bool neighborSolid = (packedNeighbor >= 128u);
        uint tempNeighbor = packedNeighbor;
        if (neighborSolid) tempNeighbor -= 128u;

        bool neighborIsAbsorber = (tempNeighbor >= 64u);
        if (neighborIsAbsorber) tempNeighbor -= 64u;

        uint neighborMagnitude = tempNeighbor;

        // Solid источник влияет на non-solid соседей
        if (neighborSolid) {
            emission += getEmission(neighborMagnitude, neighborIsAbsorber) * GlobalEmissionMultiplier;
        }
    }

    fogNew += emission;

    // === 2. Absorption ===
    float absorption = 0.0;

    // Поглощение от текущего вокселя (если non-solid поглотитель)
    absorption += fogOld * getAbsorption(selfMagnitude, selfIsAbsorber) * GlobalAbsorptionMultiplier;

    // Поглощение от соседних solid поглотителей
    for (int i = 0; i < 6; i++) {
        vec3 neighborUV = uv + offsets[i];
        uint packedNeighbor = texture(WorldInfoSampler, neighborUV).r;

        // Распаковываем соседа
        bool neighborSolid = (packedNeighbor >= 128u);
        uint tempNeighbor = packedNeighbor;
        if (neighborSolid) tempNeighbor -= 128u;

        bool neighborIsAbsorber = (tempNeighbor >= 64u);
        if (neighborIsAbsorber) tempNeighbor -= 64u;

        uint neighborMagnitude = tempNeighbor;

        // Solid поглотитель влияет на non-solid соседей
        if (neighborSolid) {
            absorption += fogOld * getAbsorption(neighborMagnitude, neighborIsAbsorber) * GlobalAbsorptionMultiplier;
        }
    }

    fogNew -= absorption;

    // === 3. Diffusion ===
    float diffusion = 0.0;

    // +X (right)
    vec3 uvRight = uv + offsets[0];
    uint packedRight = texture(WorldInfoSampler, uvRight).r;
    bool rightSolid = (packedRight >= 128u);
    if (!rightSolid) {
        float fogRight = texture(FogReadSampler, uvRight).r;
        diffusion += (fogRight - fogOld) * HorizontalDiffusion * DiffusionRate;
    }

    // -X (left)
    vec3 uvLeft = uv + offsets[1];
    uint packedLeft = texture(WorldInfoSampler, uvLeft).r;
    bool leftSolid = (packedLeft >= 128u);
    if (!leftSolid) {
        float fogLeft = texture(FogReadSampler, uvLeft).r;
        diffusion += (fogLeft - fogOld) * HorizontalDiffusion * DiffusionRate;
    }

    // +Y (up)
    vec3 uvUp = uv + offsets[2];
    uint packedUp = texture(WorldInfoSampler, uvUp).r;
    bool upSolid = (packedUp >= 128u);
    if (!upSolid) {
        float fogUp = texture(FogReadSampler, uvUp).r;
        diffusion += (fogUp - fogOld) * UpDiffusion * DiffusionRate;
    }

    // -Y (down)
    vec3 uvDown = uv + offsets[3];
    uint packedDown = texture(WorldInfoSampler, uvDown).r;
    bool downSolid = (packedDown >= 128u);
    if (!downSolid) {
        float fogDown = texture(FogReadSampler, uvDown).r;
        diffusion += (fogDown - fogOld) * DownDiffusion * DiffusionRate;
    }

    // +Z
    vec3 uvFront = uv + offsets[4];
    uint packedFront = texture(WorldInfoSampler, uvFront).r;
    bool frontSolid = (packedFront >= 128u);
    if (!frontSolid) {
        float fogFront = texture(FogReadSampler, uvFront).r;
        diffusion += (fogFront - fogOld) * HorizontalDiffusion * DiffusionRate;
    }

    // -Z
    vec3 uvBack = uv + offsets[5];
    uint packedBack = texture(WorldInfoSampler, uvBack).r;
    bool backSolid = (packedBack >= 128u);
    if (!backSolid) {
        float fogBack = texture(FogReadSampler, uvBack).r;
        diffusion += (fogBack - fogOld) * HorizontalDiffusion * DiffusionRate;
    }

    fogNew += diffusion;

    // === 4. Global Decay ===
    fogNew -= fogOld * GlobalDecay;

    // === 5. Clamp ===
    fogNew = clamp(fogNew, 0.0, 1.0);

    FragColor = vec4(fogNew, 0.0, 0.0, 1.0);
}