#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "MatDefs/Light/Eclipse.glsllib"
#import "MatDefs/Fx/Sun.glsllib"

uniform vec3 g_CameraPosition;
uniform vec3 m_GlobeCentre;
uniform float m_GlobeRadius;

varying vec3 vSight;

void main() {
    vec3 sight = normalize(vSight);
    float sun = sunDisc(g_CameraPosition, sight);
    if (behindTheGlobe(g_CameraPosition - m_GlobeCentre, sight, m_GlobeRadius) || sun <= 0.0) {
        discard;
    }
    // Premultiplied: white, over the share of the pixel the disc fills.
    gl_FragColor = vec4(sun);
}
