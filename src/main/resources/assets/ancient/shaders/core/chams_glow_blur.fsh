#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;

layout(std140) uniform GlowBlurConfig {
    vec2 SampleStep;
    float Sigma;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    if (Sigma == 0.0) {
        vec2 halfStep = SampleStep * 0.5;
        vec2 diagonal = vec2(halfStep.x, -halfStep.y);
        float alpha = texture(InSampler, texCoord + halfStep).a
                    + texture(InSampler, texCoord - halfStep).a
                    + texture(InSampler, texCoord + diagonal).a
                    + texture(InSampler, texCoord - diagonal).a;
        fragColor = vec4(alpha * 0.25);
        return;
    }

    float alpha = texture(InSampler, texCoord).a;
    float totalWeight = 1.0;
    float ratio = exp(-0.5 / (Sigma * Sigma));
    float ratioStep = ratio * ratio;
    float weight = 1.0;
    int pairs = int(ceil(Sigma * 1.5));
    for (int pair = 0; pair < pairs; ++pair) {
        float nearWeight = weight * ratio;
        ratio *= ratioStep;
        weight = nearWeight * ratio;
        ratio *= ratioStep;

        float pairWeight = nearWeight + weight;
        float offset = float(pair * 2 + 1) + weight / pairWeight;
        vec2 delta = SampleStep * offset;
        alpha += (texture(InSampler, texCoord + delta).a + texture(InSampler, texCoord - delta).a) * pairWeight;
        totalWeight += 2.0 * pairWeight;
    }
    fragColor = vec4(alpha / totalWeight);
}
