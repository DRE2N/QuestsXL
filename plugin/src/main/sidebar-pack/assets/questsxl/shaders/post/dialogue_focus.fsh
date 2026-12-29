#version 330
#extension GL_ARB_separate_shader_objects : require

// Blurs and darkens what is far behind the person the player talks to. An NPC is at most eight blocks away, so
// everything up to there stays sharp and the shader does not have to know where the NPC is.

#include <minecraft:globals.glsl>

uniform sampler2D MainSampler;
uniform sampler2D MainDepthSampler;

#include <hecate:shader_data.glsl>

layout(std140) uniform FocusConfig {
    // 0 to 1
    float Strength;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const float NEAR = 0.05;
const float SHARP = 9.0;
const float BLURRED = 26.0;
const int SAMPLES = 20;
// Radius at a screen height of 1080 pixels
const float RADIUS = 6.5;

// Depth is reversed: 1 is at the near plane, 0 is infinitely far. The view matrix is only in the frame while other
// effects need it, but the distance along the view is all this takes.
float distanceAt(ivec2 pixel) {
    return NEAR / max(texelFetch(MainDepthSampler, pixel, 0).r, 0.0000001);
}

float farness(float away) {
    return smoothstep(SHARP, BLURRED, away);
}

void main() {
    ivec2 size = textureSize(MainSampler, 0);
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec3 color = texelFetch(MainSampler, pixel, 0).rgb;
    fragColor = vec4(color, 1.0);
    // The top rows hold values for the effects that follow, 256 of them each
    int highest = size.y - 1 - LAST_ROW - 1;
    if (pixel.y > highest && pixel.x < 256) {
        return;
    }
    float amount = farness(distanceAt(pixel)) * Strength;
    if (amount > 0.01) {
        float radius = RADIUS * float(size.y) / 1080.0 * amount;
        vec3 sum = color;
        float weights = 1.0;
        for (int i = 0; i < SAMPLES; i++) {
            float angle = float(i) * 2.3999632, reach = sqrt((float(i) + 0.5) / float(SAMPLES)) * radius;
            ivec2 at = clamp(pixel + ivec2(round(vec2(cos(angle), sin(angle)) * reach)), ivec2(0), ivec2(size.x - 1, highest));
            // What is near must not bleed into the background
            float weight = farness(distanceAt(at));
            sum += texelFetch(MainSampler, at, 0).rgb * weight;
            weights += weight;
        }
        color = sum / weights;
    }
    vec2 off = (texCoord - 0.5) * vec2(1.0, 0.9);
    float shade = 0.20 * amount + 0.30 * Strength * smoothstep(0.32, 0.72, length(off));
    fragColor = vec4(color * (1.0 - shade), 1.0);
}
