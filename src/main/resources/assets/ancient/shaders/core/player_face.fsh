#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};

uniform sampler2D Sampler0;

layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 vertexColor;

layout(location = 0) out vec4 fragColor;

void main() {
    // Composite the face and hat before clipping so their edges share one coverage mask.
    ivec2 tile = textureSize(Sampler0, 0) / 8;
    ivec2 pixel = clamp(ivec2(texCoord0 * vec2(tile)), ivec2(0), tile - 1);
    vec3 face = texelFetch(Sampler0, tile + pixel, 0).rgb;
    vec4 hat = texelFetch(Sampler0, ivec2(5, 1) * tile + pixel, 0);

    // Match the 4-unit radius of the 22-unit fallback avatar.
    vec2 p = (texCoord0 - 0.5) * 22.0;
    vec2 q = abs(p) - 7.0;
    float dist = length(max(q, vec2(0.0))) + min(max(q.x, q.y), 0.0) - 4.0;
    float aa = max(0.5 * (fwidth(p.x) + fwidth(p.y)), 1e-4);
    float coverage = clamp(0.5 - dist / aa, 0.0, 1.0);
    fragColor = vec4(mix(face, hat.rgb, hat.a), coverage) * vertexColor * ColorModulator;
    if (fragColor.a <= 0.001) discard;
}
