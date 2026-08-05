#version 150

uniform sampler2D DiffuseSampler;
uniform sampler2D FogSampler;
uniform sampler2D DepthSampler;
uniform sampler2D ScaledDepthSampler;
uniform vec2 ScreenSize;
uniform vec2 ScaledScreenSize;
uniform mat4 InverseProjection;

in vec2 texCoord;

out vec4 FragColor;

//------------------------------------------------------------
// Параметры JBU
//------------------------------------------------------------

const int WINDOW_SIZE = 5;
const int WINDOW_RADIUS = WINDOW_SIZE / 2;

const float SIGMA_SPATIAL = 2.0;
const float SIGMA_SPECTRAL = 0.3; // Меньше = резче границы

const float MIN_WEIGHT = 0.0001;

//------------------------------------------------------------

// Предвычисленные spatial weights для окна 5x5
const float spatialWeights[25] = float[25](
0.003765, 0.015019, 0.023792, 0.015019, 0.003765,
0.015019, 0.059912, 0.094907, 0.059912, 0.015019,
0.023792, 0.094907, 0.150342, 0.094907, 0.023792,
0.015019, 0.059912, 0.094907, 0.059912, 0.015019,
0.003765, 0.015019, 0.023792, 0.015019, 0.003765
);

//------------------------------------------------------------

float linearizeDepth(float depth)
{
    vec4 clip = vec4(0.0, 0.0, depth * 2.0 - 1.0, 1.0);
    vec4 view = InverseProjection * clip;
    return -view.z / view.w;
}

//------------------------------------------------------------

void main()
{
    vec3 sceneColor = texture(DiffuseSampler, texCoord).rgb;

    // Линеаризованный depth текущего full-res пикселя
    float depthFull = linearizeDepth(texture(DepthSampler, texCoord).r);

    vec2 lowResCoord = texCoord;
    vec2 texelSize = 1.0 / ScaledScreenSize;

    vec4 sumColor = vec4(0.0);
    float sumWeight = 0.0;

    int sampleIndex = 0;

    for (int y = -WINDOW_RADIUS; y <= WINDOW_RADIUS; y++) {
        for (int x = -WINDOW_RADIUS; x <= WINDOW_RADIUS; x++) {
            vec2 neighborCoord = lowResCoord + vec2(float(x), float(y)) * texelSize;

            if (any(lessThan(neighborCoord, vec2(0.0))) || any(greaterThan(neighborCoord, vec2(1.0)))) {
                sampleIndex++;
                continue;
            }

            float wSpatial = spatialWeights[sampleIndex];

            // Линеаризованный depth из half-res depth buffer
            float depthNeighbor = linearizeDepth(texture(ScaledDepthSampler, neighborCoord).r);
            float depthDiff = abs(depthFull - depthNeighbor);

            // Range weight с линеаризованным depth в метрах
            float wRange = exp(-(depthDiff * depthDiff) / (2.0 * SIGMA_SPECTRAL * SIGMA_SPECTRAL));

            float weight = wSpatial * wRange;

            vec4 fogSample = texture(FogSampler, neighborCoord);

            sumColor += fogSample * weight;
            sumWeight += weight;

            sampleIndex++;
        }
    }

    vec4 result;
    if (sumWeight < MIN_WEIGHT) {
        result = texture(FogSampler, lowResCoord);
    } else {
        result = sumColor / sumWeight;
    }

    vec3 scattered = result.rgb;
    float transmittance = result.a;

    vec3 finalColor = sceneColor * transmittance + scattered;

    FragColor = vec4(finalColor, 1.0);
}