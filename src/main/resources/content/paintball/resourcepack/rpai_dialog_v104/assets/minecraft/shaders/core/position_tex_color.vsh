#version 330
// rpai-dialog-shaders rev 2
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec2 UV0;
layout(location = 2) in vec4 Color;

layout(location = 0) out vec2 texCoord0;
layout(location = 1) out vec4 vertexColor;

layout(location = 2) noperspective out float rpaiFooter;
layout(location = 3) noperspective out vec4 rpaiTypedPresent;
layout(location = 4) noperspective out vec4 rpaiTypedRows;

// ResourcePack AI: hides a dialog's footer button, which the dialog draws
// itself.
float rpaiFooterCorner(vec2 position, mat4 projection) {
    // Orthographic only: the GUI. A perspective matrix has -1 here.
    if (projection[0][0] <= 0.0 || abs(projection[2][3]) > 0.001) return 0.0;
    float halfWidth = 1.0 / projection[0][0];
    float height = 2.0 / abs(projection[1][1]);
    if (abs(position.x - halfWidth) > 2.5) return 0.0;
    // The button's own rows: 20px centred in the 33px footer, so from 27 to 6
    // above the bottom, with a pixel of slack each way. The HUD's experience
    // and locator bar sit at 29 to 24 above the bottom, and from 26.3 the
    // game draws a piece of it narrow enough to fit this column, so a band
    // that took in the whole footer cut a hole in the middle of the bar. Every
    // triangle of that piece has a corner on its top row, at 29, which is
    // outside this band, so none of it is thrown away.
    if (position.y < height - 28.0 || position.y > height - 5.0) return 0.0;
    return 1.0;
}

// ResourcePack AI: hides the game's text box under a dialog's drawn one.
float rpaiTypedRow(vec2 position, mat4 projection) {
    if (projection[0][0] <= 0.0 || abs(projection[2][3]) > 0.001) return -1.0;
    return mod(floor(position.y + 0.5), 32.0);
}

void rpai_sprite_main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);

    texCoord0 = UV0;
    vertexColor = Color;
}

void main() {
    rpai_sprite_main();
    rpaiFooter = rpaiFooterCorner((ModelViewMat * vec4(Position, 1.0)).xy, ProjMat);
    // Any four vertices in a row are four different slots, which is all the
    // fragment stage needs to tell a triangle's corners apart.
    rpaiTypedPresent = vec4(equal(ivec4(gl_VertexIndex % 4), ivec4(0, 1, 2, 3)));
    rpaiTypedRows = rpaiTypedRow((ModelViewMat * vec4(Position, 1.0)).xy, ProjMat) * rpaiTypedPresent;
}
