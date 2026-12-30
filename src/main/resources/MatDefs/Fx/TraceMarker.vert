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
uniform float m_EdgePx;

varying vec4 vColor;

// How much closer to the camera a marker is drawn than it is, as a share of its distance: enough to
// stand in front of the trace through it, whose dark edge would otherwise cut into the square. The
// trace crosses the square within a few pixels, which it does at the distance of the marker to 5 %
// unless it runs within a few degrees of the line of sight.
const float LEAD = 0.05;

void main() {
    vec4 posView = g_WorldViewMatrix * vec4(inPosition, 1.0);
    gl_Position  = g_ProjectionMatrix * vec4((1.0 - LEAD) * posView.xyz, 1.0);
#ifdef HAS_GLOBE
    // Twice the lead of the trace: far away, 5 % is less than one step of the depth buffer.
    gl_Position = inFrontOfTheGlobe(inFrontOfTheGlobe(gl_Position));
    if (globeHides(posView.xyz, g_WorldViewMatrix)) {
        // Past the far plane, where nothing is drawn.
        gl_Position = vec4(0.0, 0.0, 2.0, 1.0);
    }
#endif
    gl_PointSize = m_PointSize + 2.0 * m_EdgePx;
    vColor = inColor;
}
