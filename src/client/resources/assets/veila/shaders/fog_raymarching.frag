#version 150

uniform sampler2D DepthSampler;
uniform sampler3D FogVolume;
uniform sampler3D PrevFogVolume;
uniform sampler3D SkyLightVolume;
uniform sampler3D BlockLightVolume;

uniform mat4 InverseProjection;
uniform mat4 InverseView;

uniform vec3 FogColor;
uniform vec3 CameraPosition;

uniform float FogInterpolation;
uniform float SkyBrightness;

uniform ivec2 FogOrigin;
uniform ivec2 RingBlockOffset;

in vec2 texCoord;

out vec4 FragColor;

//------------------------------------------------------------
// Настройки
//------------------------------------------------------------

const float FOG_SIZE_X = 256.0;
const float FOG_SIZE_Z = FOG_SIZE_X;

const int MAX_STEPS = 256;

const float WORLD_BOTTOM = -64.0;
const float WORLD_HEIGHT = 384.0;

const float MAX_DISTANCE = (FOG_SIZE_X / 2.0) - 18.0;

const float GAMMA = 2.0;

const bool USE_JITTERING = false;

const float EXTINCTION_COEFF = 1.0;
const float SCATTERING_COEFF = 1.0;
const float AMBIENT_INTENSITY = 0.10;
const float MIN_TRANSMITTANCE = 0.01;

//------------------------------------------------------------

vec3 reconstructViewPosition(vec2 uv)
{
    float depth = texture(DepthSampler, uv).r;

    vec4 clip = vec4(
    uv * 2.0 - 1.0,
    depth * 2.0 - 1.0,
    1.0
    );

    vec4 view = InverseProjection * clip;
    return view.xyz / view.w;
}

vec3 reconstructWorldPosition(vec2 uv)
{
    vec3 viewPos = reconstructViewPosition(uv);
    vec4 world = InverseView * vec4(viewPos, 1.0);
    return world.xyz + CameraPosition;
}

//------------------------------------------------------------

vec3 worldToUV(vec3 worldPos)
{
    float localX = worldPos.x - float(FogOrigin.x);
    float localZ = worldPos.z - float(FogOrigin.y);

    if (
    localX < 0.0 || localX >= FOG_SIZE_X ||
    localZ < 0.0 || localZ >= FOG_SIZE_Z ||
    worldPos.y < WORLD_BOTTOM ||
    worldPos.y >= WORLD_BOTTOM + WORLD_HEIGHT
    ){
        return vec3(-1.0);
    }

    float physicalX = localX + float(RingBlockOffset.x);
    float physicalZ = localZ + float(RingBlockOffset.y);

    vec3 uv;
    uv.x = physicalX / FOG_SIZE_X;
    uv.z = physicalZ / FOG_SIZE_Z;
    uv.y = (worldPos.y - WORLD_BOTTOM) / WORLD_HEIGHT;

    return uv;
}

float density(vec3 worldPos)
{
    vec3 uv = worldToUV(worldPos);
    if (uv.x < 0.0) return 0.0;
    float currentDensity = texture(FogVolume, uv).r;
    float prevDensity = texture(PrevFogVolume, uv).r;
    return mix(prevDensity, currentDensity, FogInterpolation);
}

vec2 light(vec3 worldPos)
{
    vec3 uv = worldToUV(worldPos);
    if (uv.x < 0.0) return vec2(0.0);

    float blockNorm = texture(BlockLightVolume, uv).r;
    float skyNorm = texture(SkyLightVolume, uv).r;

    float skyContribution = skyNorm * SkyBrightness;

    return vec2(skyContribution, blockNorm);
}

//------------------------------------------------------------

float random(vec2 st)
{
    vec3 p3 = fract(vec3(st.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float mapParameterToDistance(float t)
{
    return MAX_DISTANCE * pow(t, GAMMA);
}

//------------------------------------------------------------

void main()
{
    vec3 worldPos = reconstructWorldPosition(texCoord);
    vec3 rayDir = normalize(worldPos - CameraPosition);

    float rayLength = distance(worldPos, CameraPosition);
    rayLength = min(rayLength, MAX_DISTANCE);

    vec3 samplePos = CameraPosition;
    float currentDistance = 0.0;

    float transmittance = 1.0;

    float skyScattered = 0.0;
    float blockScattered = 0.0;
    float ambientScattered = 0.0;

    float jitter = 0.0;
    if (USE_JITTERING) {
        float firstStep = mapParameterToDistance(1.0 / float(MAX_STEPS));
        jitter = random(texCoord) * firstStep;
        currentDistance = jitter;
        samplePos += rayDir * currentDistance;
    }

    for (int i = 0; i < MAX_STEPS; i++) {
        float t = float(i + 1) / float(MAX_STEPS);
        float nextDistance = mapParameterToDistance(t);

        if (nextDistance > rayLength) {
            nextDistance = rayLength;
        }

        float stepSize = nextDistance - currentDistance;

        if (stepSize <= 0.0) {
            break;
        }

        samplePos += rayDir * stepSize;

        float d = density(samplePos);

        float opticalDepth = d * stepSize * EXTINCTION_COEFF;

        if (d > 0.0) {
            vec2 lightValues = light(samplePos);
            float totalLightAtPoint = lightValues.x + lightValues.y;

            float baseScattering = d * stepSize * SCATTERING_COEFF;

            float stepScattering = totalLightAtPoint * d * stepSize * SCATTERING_COEFF;

            skyScattered += lightValues.x * baseScattering * transmittance;
            blockScattered += lightValues.y * baseScattering * transmittance * ((lightValues.y - lightValues.x) * 0.9 + 0.1);
            ambientScattered += AMBIENT_INTENSITY * baseScattering * transmittance;

            transmittance *= exp(-opticalDepth);
        }

        currentDistance = nextDistance;

        if (transmittance < MIN_TRANSMITTANCE) {
            transmittance = 0.0;
            break;
        }

        if (currentDistance >= rayLength) {
            break;
        }
    }

    float totalScattered = skyScattered + blockScattered + ambientScattered;

    // Выводим: RGB = вложенный свет тумана, A = transmittance
    vec3 fogColor = FogColor * totalScattered;

    FragColor = vec4(fogColor, transmittance);
}