#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "MatDefs/Light/Eclipse.glsllib"
#import "MatDefs/Fx/Air.glsllib"

uniform vec3 g_CameraPosition;

varying vec3 vSight;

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
    // Premultiplied: the light is added, and what lies behind keeps the share that gets through.
    gl_FragColor = vec4(airExposed(light), 1.0 - dot(through, vec3(1.0 / 3.0)));
}
