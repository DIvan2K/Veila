#version 150

uniform sampler2D DepthSampler;
uniform vec2 ScreenSize;

in vec2 texCoord;

out vec4 FragColor;

void main()
{
    vec2 texelSize = 1.0 / ScreenSize;

    // Берём минимальный depth из 2x2 блока (ближайший объект)
    float d00 = texture(DepthSampler, texCoord + vec2(-0.5, -0.5) * texelSize).r;
    float d10 = texture(DepthSampler, texCoord + vec2( 0.5, -0.5) * texelSize).r;
    float d01 = texture(DepthSampler, texCoord + vec2(-0.5,  0.5) * texelSize).r;
    float d11 = texture(DepthSampler, texCoord + vec2( 0.5,  0.5) * texelSize).r;

    float minDepth = min(min(d00, d10), min(d01, d11));

    FragColor = vec4(minDepth, 0.0, 0.0, 1.0);
}