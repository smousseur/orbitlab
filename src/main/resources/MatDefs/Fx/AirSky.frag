#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "MatDefs/Light/Eclipse.glsllib"
#import "MatDefs/Fx/Air.glsllib"

uniform vec3 g_CameraPosition;

varying vec3 vSight;

// How fast the stars and the orbits go out behind a brighter sky: a quarter of them is left behind
// a tenth of white, nothing to be seen behind the blue of day. The night and space keep them all.
const float GLARE = 14.0;

void main() {
    vec3 sight = normalize(vSight);
    vec3 from = airStretched(g_CameraPosition - m_AirCentre);
    vec3 along = airStretched(sight);
    float enters;
    float leaves;
    // The depth test does not keep the sky off the globe by itself: followed from a satellite, the
    // plane of the camera is metres away, and past 150 000 km the globe is as deep as the sky. The
    // pixels of its edge are left to the depth test, the globe covering only a part of them.
    float miss = length(from + along * max(0.0, -dot(from, along) / dot(along, along)));
    bool behindTheGlobe = miss < m_AirRadii.z - 0.5 * fwidth(miss);
    if (behindTheGlobe || !airCrossing(from, along, m_AirRadii.y, enters, leaves)) {
        discard;
    }
    vec3 through;
    vec3 light = airScattered(g_CameraPosition, sight, from, along, enters, leaves, through);
    vec3 shown = airExposed(light);
    float left = dot(through, vec3(1.0 / 3.0)) * exp(-GLARE * dot(shown, vec3(0.2126, 0.7152, 0.0722)));
    // Premultiplied: the light is added, and what lies behind keeps the share that is left of it.
    gl_FragColor = vec4(airDithered(shown), 1.0 - left);
}
