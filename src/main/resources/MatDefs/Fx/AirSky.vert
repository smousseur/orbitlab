#import "Common/ShaderLib/GLSLCompat.glsllib"

// A triangle that covers the whole view, at its far end: only what nothing else covers is drawn.
attribute vec3 inPosition;

uniform mat4 g_ProjectionMatrix;
uniform vec3 g_CameraLeft;
uniform vec3 g_CameraUp;
uniform vec3 g_CameraDirection;

// The line of sight, in world space, of any length.
varying vec3 vSight;

void main() {
    vec2 aside = inPosition.xy / vec2(g_ProjectionMatrix[0][0], g_ProjectionMatrix[1][1]);
    vSight = g_CameraDirection - g_CameraLeft * aside.x + g_CameraUp * aside.y;
    gl_Position = vec4(inPosition.xy, 1.0, 1.0);
}
