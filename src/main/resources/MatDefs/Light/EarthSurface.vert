#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform mat4 g_WorldMatrix;
uniform mat4 g_WorldViewProjectionMatrix;

attribute vec3 inPosition;
attribute vec3 inNormal;
attribute vec2 inTexCoord;

varying vec2 texCoord;
varying vec3 vPosWorld;
varying vec3 vNormalWorld;

void main() {
    gl_Position = g_WorldViewProjectionMatrix * vec4(inPosition, 1.0);
    texCoord = inTexCoord;
    vPosWorld = (g_WorldMatrix * vec4(inPosition, 1.0)).xyz;
    vNormalWorld = mat3(g_WorldMatrix) * inNormal;
}
