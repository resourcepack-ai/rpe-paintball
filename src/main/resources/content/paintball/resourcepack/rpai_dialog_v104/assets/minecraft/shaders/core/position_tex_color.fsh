#version 330
// rpai-dialog-shaders rev 2
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>

uniform sampler2D Sampler0;

layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 vertexColor;

layout(location = 0) out vec4 fragColor;

layout(location = 2) noperspective in float rpaiFooter;
layout(location = 3) noperspective in vec4 rpaiTypedPresent;
layout(location = 4) noperspective in vec4 rpaiTypedRows;

bool rpaiTypedMark(float alpha) {
    return abs(alpha * 255.0 - 254.0) < 0.5;
}

bool rpaiTypedApart(vec4 rows, vec4 present) {
    float a = -1.0;
    float b = -1.0;
    for (int k = 0; k < 4; k++) {
        float weight = present[k];
        // Not one of this triangle's corners, or this fragment is on the far
        // side of the triangle from it.
        if (weight < 0.00002) continue;
        float row = floor(rows[k] / weight + 0.5);
        if (row < 0.0) return false;
        if (a < 0.0 || a == row) a = row;
        else if (b < 0.0 || b == row) b = row;
        else return false;
    }
    if (b < 0.0) return false;
    float apart = mod(b - a, 32.0);
    return apart == 9.0 || apart == 23.0;
}

bool rpaiIsTypedBox(vec4 rows, vec4 present, float alpha) {
    return rpaiTypedApart(rows, present) && rpaiTypedMark(alpha);
}

void rpai_sprite_main() {
    vec4 color = texture(Sampler0, texCoord0) * vertexColor;
    if (color.a == 0.0) {
        discard;
    }
    fragColor = color * ColorModulator;
}

void main() {
    // Every corner of this triangle was one the hidden button could have.
    if (rpaiFooter > 0.999) {
        discard;
    }
    // The game's text box under a typed box: the drawn one shows instead.
    // The texture is read only for a piece the right height (&& stops first).
    if (rpaiTypedApart(rpaiTypedRows, rpaiTypedPresent) && rpaiTypedMark(texture(Sampler0, texCoord0).a)) {
        discard;
    }
    rpai_sprite_main();
}
