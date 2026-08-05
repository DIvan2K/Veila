#version 150

uniform sampler2D DiffuseSampler;
uniform sampler2D DepthSampler;
uniform sampler3D FogVolume;
uniform sampler3D LightVolume;

uniform mat4 InverseProjection;
uniform mat4 InverseView;

uniform vec3 FogColor;
uniform vec3 CameraPosition;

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

// Физические коэффициенты volumetric rendering
// EXTINCTION: насколько сильно туман поглощает/рассеивает свет (0.1-2.0)
// Больше значение = туман сильнее затеняет далёкие объекты
const float EXTINCTION_COEFF = 1.0;

// SCATTERING: насколько сильно туман сам светится от источников
// Обычно равен EXTINCTION (консервативная среда), но можно варьировать
const float SCATTERING_COEFF = 1.0;

// Ambient — базовое освещение среды (воздух, микрочастицы).
// Не зависит от времени суток и от skyLight/blockLight.
// Даёт минимальную видимость тумана даже в полной темноте.
const float AMBIENT_INTENSITY = 0.10;

// Порог transmittance для early termination (оптимизация)
// Если transmittance упал ниже этого значения, дальнейшие шаги ничего не внесут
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
    return texture(FogVolume, uv).r;
}

vec2 light(vec3 worldPos)
{
    vec3 uv = worldToUV(worldPos);
    if (uv.x < 0.0) return vec2(0.0);

    vec2 rg = texture(LightVolume, uv).rg;
    float blockNorm = rg.r;
    float skyNorm = rg.g;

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
    vec4 sceneColor = texture(DiffuseSampler, texCoord);

    vec3 worldPos = reconstructWorldPosition(texCoord);
    vec3 rayDir = normalize(worldPos - CameraPosition);

    float rayLength = distance(worldPos, CameraPosition);
    rayLength = min(rayLength, MAX_DISTANCE);

    vec3 samplePos = CameraPosition;
    float currentDistance = 0.0;

    // Transmittance: сколько света от сцены дошло до текущего шага
    // Начинается с 1.0 (всё доходит) и экспоненциально падает
    float transmittance = 1.0;

    // Накопленный in-scattered свет (взвешенный по transmittance)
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

        // Оптическая толщина этого шага
        float opticalDepth = d * stepSize * EXTINCTION_COEFF;

        if (d > 0.0) {
            // Получаем освещение в текущей точке
            vec2 lightValues = light(samplePos);
            float totalLightAtPoint = lightValues.x + lightValues.y;

            // Базовая формула in-scattering для каждого источника
            float baseScattering = d * stepSize * SCATTERING_COEFF;

            // In-scattering: свет, рассеянный в камерy из этого шага.
            // Умножается на transmittance до этого шага (дальний туман затенён ближним).
            // Умножается на плотность (больше частиц = больше рассеяния).
            float stepScattering = totalLightAtPoint * d * stepSize * SCATTERING_COEFF;

            // Вклад ослабляется текущим transmittance
            skyScattered += lightValues.x * baseScattering * transmittance;
            //Свет от блоков не должен делать значимо ярче те воксели, которые и так подсвечены солнцем. Солнечный свет очень яркий, с ним сложно сравниться
            blockScattered += lightValues.y * baseScattering * transmittance*((lightValues.y-lightValues.x)*0.9+0.1);
            ambientScattered += AMBIENT_INTENSITY * baseScattering * transmittance;

            // Обновляем transmittance: Beer-Lambert law
            transmittance *= exp(-opticalDepth);
        }

        currentDistance = nextDistance;

        // Early termination: если transmittance упал почти до нуля,
        // дальние шаги ничего не внесут в итоговый цвет
        if (transmittance < MIN_TRANSMITTANCE) {
            transmittance = 0.0;
            break;
        }

        if (currentDistance >= rayLength) {
            break;
        }
    }

    // Суммарное освещение, рассеянное в камеру
    float totalScattered = skyScattered + blockScattered + ambientScattered;

    // Финальный цвет:
    // - sceneColor × transmittance: сцена, ослабленная туманом (Beer-Lambert)
    // - FogColor × totalScattered: свет, который рассеялся в тумане и попал в камеру
    //
    // Эта формула физически корректна:
    // - Когда тумана нет (transmittance=1, scattered=0): result = sceneColor ✓
    // - Когда туман очень плотный (transmittance=0): result = FogColor × scattered ✓
    // - Фонарь в толще тумана: ближние слои дают scattered, дальние уже не видны
    vec3 finalColor = sceneColor.rgb * transmittance + FogColor * totalScattered;

    FragColor = vec4(finalColor, 1.0);
}