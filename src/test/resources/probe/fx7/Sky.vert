#import "Common/ShaderLib/GLSLCompat.glsllib"
attribute vec3 inPosition;
uniform mat4 g_ProjectionMatrix;
uniform vec3 g_CameraLeft;
uniform vec3 g_CameraUp;
uniform vec3 g_CameraDirection;
varying vec3 sightLine;
void main() {
    vec2 v = inPosition.xy / vec2(g_ProjectionMatrix[0][0], g_ProjectionMatrix[1][1]);
    sightLine = g_CameraDirection - g_CameraLeft * v.x + g_CameraUp * v.y;
    gl_Position = vec4(inPosition.xy, 1.0, 1.0);
}
