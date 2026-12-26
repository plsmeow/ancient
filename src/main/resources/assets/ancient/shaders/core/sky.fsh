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

vec3 sunset(vec3 dir, vec3 p, float t) {
    float y = dir.y - 0.12;
    vec3 c = mix(vec3(1.0, 0.36, 0.16), vec3(0.12, 0.045, 0.32), smoothstep(0.0, 0.52, abs(y)));
    float cloud = waves(p * vec3(1.2, 6.0, 1.2), t * 0.4);
    c += vec3(0.28, 0.09, 0.16) * smoothstep(0.25, 1.0, sin(cloud * 2.0));
    float sun = length(dir - normalize(vec3(-0.38, 0.31, 1.0)));
    return c + vec3(1.0, 0.7, 0.25) * (1.0 - smoothstep(0.087, 0.09, sun) + exp(-6.0 * sun));
}

vec3 prism(vec3 p, float t) {
    vec3 q = abs(fract(p * 1.4 + 0.22 * sin(t + p.zxy * 2.0)) - 0.5);
    float facet = max(max(q.x, q.y), q.z);
    vec3 tint = 0.55 + 0.45 * cos(vec3(0.0, 2.1, 4.2) + p.y * 3.0 + t + facet * 5.0);
    return vec3(0.07, 0.05, 0.18) + tint * (facet + 0.7 * exp(-70.0 * (0.5 - facet)));
}

vec3 eclipse(vec3 dir, float t) {
    vec3 delta = dir - normalize(vec3(0.41, 0.39, 1.0));
    float r = length(delta);
    float edge = r - 0.19 / Scale;
    float rays = 0.8 + 0.2 * sin(waves(delta * 18.0, t) * 3.0);
    vec3 glow = vec3(0.55, 0.26, 0.98) * rays * exp(-8.0 * abs(edge));
    glow += vec3(1.0, 0.84, 0.68) * exp(-125.0 * abs(edge));
    return vec3(0.018, 0.012, 0.06) + (glow + stars(dir)) * smoothstep(-0.005, 0.0, edge);
}

vec3 ocean(vec3 p, float t) {
    vec3 q = p * 3.5;
    for (int i = 0; i < 3; ++i) q += 0.65 * sin(q.yzx + t) + 0.45 * cos(q.zxy - t);
    float caustic = abs(sin(q.x) + sin(q.y) + sin(q.z));
    return vec3(0.015, 0.08, 0.21) + vec3(0.03, 0.49, 0.55) * exp(-caustic)
        + vec3(0.46, 0.84, 0.91) * exp(-16.0 * caustic);
}

vec3 embers(vec3 p, float t) {
    p.y -= t * 0.6;
    float fire = 0.5 + 0.5 * sin(waves(p * vec3(2.2, 0.85, 2.2), t) * 2.5);
    float sparks = stars(p * 0.24) + stars(p * 0.53 + vec3(0.0, t * 0.1, 0.0));
    return vec3(0.09, 0.016, 0.065) + vec3(0.62, 0.13, 0.025) * fire * fire + vec3(1.8, 0.9, 0.28) * sparks;
}

vec3 vortex(vec3 dir, float t) {
    vec2 q = (dir.xy - vec2(-0.29, 0.25)) * Scale;
    float r = max(length(q), 0.001);
    float angle = atan(q.y, q.x + 0.00001);
    float spiral = 0.5 + 0.5 * cos(5.0 * angle + 14.0 * log(r) - 3.0 * t);
    vec3 tint = mix(vec3(0.1, 0.54, 0.95), vec3(0.94, 0.17, 0.65), 0.5 + 0.5 * sin(3.0 * angle + t));
    return vec3(0.045, 0.02, 0.13) + tint * spiral * spiral * exp(-1.5 * r) + exp(-14.0 * r) + stars(dir);
}

void main() {
    vec3 dir = normalize((InverseViewProjection * vec4(texCoord * 2.0 - 1.0, 0.5, 1.0)).xyz);
    vec3 p = dir * (2.1 * Scale);
    float t = Time * 0.19;
    vec3 color;
    if (Style < 1.5) {
        float f = waves(p, t);
        color = Style < 0.5 ? rainbow(f) : rose(f);
    } else if (Style < 3.5) {
        color = Style < 2.5 ? aurora(dir, p, t) : nebula(p, t);
        color += stars(dir);
    } else if (Style < 4.5) {
        color = sunset(dir, p, t);
    } else if (Style < 5.5) {
        color = prism(p, t);
    } else if (Style < 6.5) {
        color = eclipse(dir, t);
    } else if (Style < 7.5) {
        color = ocean(p, t);
    } else if (Style < 8.5) {
        color = embers(p, t);
    } else {
        color = vortex(dir, t);
    }
    fragColor = vec4(color * Brightness, 1.0);
}
