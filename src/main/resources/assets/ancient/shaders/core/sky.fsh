#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform SkyConfig {
    mat4 InverseViewProjection;
    float Time;
    float Style;
    float Scale;
    float Brightness;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

float hash(vec3 p) {
    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.x + p.y) * p.z);
}

float stars(vec3 dir) {
    vec3 p = dir * 92.0;
    float seed = hash(floor(p));
    vec3 d = fract(p) - 0.5;
    float light = exp(-dot(d, d) * 145.0);
    return light * smoothstep(0.79, 1.0, seed) * (0.8 + 0.2 * sin(Time * 1.7 + seed * 93.0));
}

float waves(vec3 p, float t) {
    vec3 q = p + 0.64 * sin(p.zxy * 1.7 + t);
    q += 0.23 * cos(q.yzx * 2.4 - t * 1.3);
    return q.x + 0.62 * q.z + 0.4 * sin(q.y * 2.3 + q.z + t);
}

vec3 rainbow(float f) {
    float a = f * 2.1;
    vec3 color = 0.67 + 0.28 * cos(a + vec3(0.0, 2.1, 4.2));
    float edge = sin(a + 0.65);
    return color + vec3(0.26, 0.31, 0.36) * exp(-32.0 * edge * edge);
}

vec3 rose(float f) {
    float a = f * 2.7;
    float veil = 0.5 + 0.5 * sin(a);
    float fold = cos(a + 0.6);
    vec3 color = mix(vec3(0.27, 0.18, 0.26), vec3(0.78, 0.52, 0.66), veil);
    return color + vec3(0.29, 0.22, 0.26) * exp(-38.0 * fold * fold) * veil;
}

vec3 aurora(vec3 dir, vec3 p, float t) {
    vec3 color = mix(vec3(0.025, 0.035, 0.15), vec3(0.15, 0.25, 0.43), 1.0 - abs(dir.y));
    for (int i = 0; i < 3; ++i) {
        float phase = float(i) * 2.1 + t;
        float x = p.x + 0.65 * sin(p.z * 2.0 + phase);
        float h = dir.y - 0.26 - 0.19 * float(i) - 0.14 * sin(x * 2.4 + phase);
        float rays = 0.78 + 0.13 * sin(x * 46.0 + phase) + 0.09 * cos(x * 83.0 - phase);
        float curtain = exp(-abs(h) * (h < 0.0 ? 52.0 : 7.5));
        color += mix(vec3(0.06, 0.8, 0.57), vec3(0.53, 0.18, 0.96), smoothstep(0.0, 0.23, h)) * rays * curtain;
    }
    return color;
}

vec3 nebula(vec3 p, float t) {
    float clouds = 0.0;
    float weight = 0.5;
    for (int i = 0; i < 5; ++i) {
        p += 0.45 * sin(p.yzx + t);
        clouds += weight * abs(dot(sin(p), cos(p.zxy)));
        p = p.yzx * 2.13 + 1.7;
        weight *= 0.53;
    }
    vec3 color = mix(vec3(0.024, 0.018, 0.10), vec3(0.24, 0.16, 0.63), clouds * clouds);
    return color + vec3(0.68, 0.17, 0.28) * smoothstep(0.82, 1.48, clouds);
}

void main() {
    vec3 dir = normalize((InverseViewProjection * vec4(texCoord * 2.0 - 1.0, 0.5, 1.0)).xyz);
    vec3 p = dir * (2.1 * Scale);
    float t = Time * 0.19;
    vec3 color;
    if (Style < 1.5) {
        float f = waves(p, t);
        color = Style < 0.5 ? rainbow(f) : rose(f);
    } else {
        color = Style < 2.5 ? aurora(dir, p, t) : nebula(p, t);
        color += stars(dir);
    }
    fragColor = vec4(color * Brightness, 1.0);
}
