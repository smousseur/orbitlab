#import "Common/ShaderLib/GLSLCompat.glsllib"
#ifdef HAS_GLOBE
#import "MatDefs/Fx/GlobeCover.glsllib"
#endif

// The markers of a mission's trace: flat squares of a fixed size on screen, one colour each.

attribute vec3 inPosition;
attribute vec4 inColor;

uniform mat4  g_WorldViewMatrix;
uniform mat4  g_ProjectionMatrix;
uniform float m_PointSize;

varying vec4 vColor;

void main() {
    vec4 posView = g_WorldViewMatrix * vec4(inPosition, 1.0);
    gl_Position  = g_ProjectionMatrix * posView;
#ifdef HAS_GLOBE
    gl_Position = inFrontOfTheGlobe(gl_Position);
    if (globeHides(posView.xyz, g_WorldViewMatrix)) {
        // Past the far plane, where nothing is drawn.
        gl_Position = vec4(0.0, 0.0, 2.0, 1.0);
    }
#endif
    gl_PointSize = m_PointSize;
    vColor = inColor;
}
