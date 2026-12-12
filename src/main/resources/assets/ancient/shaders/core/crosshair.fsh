#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec2 localPosition;
layout(location = 1) in vec4 vertexColor;
layout(location = 2) flat in vec2 shapeSize;
layout(location = 3) flat in float glowRadius;

layout(location = 0) out vec4 fragColor;

float boxDistance(vec2 position, vec2 halfSize) {
    vec2 edge = abs(position) - halfSize;
    return length(max(edge, 0.0)) + min(max(edge.x, edge.y), 0.0);
}

void main() {
    float distanceToEdge;
    if (shapeSize.y < 0.0) {
        distanceToEdge = abs(localPosition.y) + shapeSize.y;
    } else if (shapeSize.y == 0.0) {
        distanceToEdge = length(localPosition) - shapeSize.x;
    } else {
        distanceToEdge = min(boxDistance(localPosition, shapeSize),
                             boxDistance(localPosition, shapeSize.yx));
    }

    vec2 pixelSize = fwidth(localPosition);
    float pixelWidth = shapeSize.y < 0.0 ? pixelSize.y : 0.5 * (pixelSize.x + pixelSize.y);
    pixelWidth = max(pixelWidth, 0.0001);
    float fill = clamp(0.5 - distanceToEdge / pixelWidth, 0.0, 1.0);
    float halo = 0.0;
    if (glowRadius > 0.0) {
        float distanceFromShape = max(distanceToEdge, 0.0) / glowRadius;
        halo = 0.25 * exp(-4.5 * distanceFromShape * distanceFromShape)
             * (1.0 - smoothstep(0.75, 1.0, distanceFromShape));
    }

    float alpha = vertexColor.a * mix(halo, 1.0, fill);
    if (alpha <= 0.0) discard;
    fragColor = vec4(vertexColor.rgb, alpha);
}
