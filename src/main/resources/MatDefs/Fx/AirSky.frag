#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "MatDefs/Light/Eclipse.glsllib"
#import "MatDefs/Fx/Air.glsllib"
#import "MatDefs/Fx/Sun.glsllib"

uniform vec3 g_CameraPosition;

varying vec3 vSight;

// How fast the stars and the orbits go out behind a brighter sky: a quarter of them is left behind
// a tenth of white, nothing to be seen behind the blue of day. The night and space keep them all.
const float GLARE = 14.0;
// How bright the Sun's disc is, as a multiple of m_AirSunBrightness. Set by eye, for it to be white
// from five degrees up and yellow at the horizon. The real figure, one over the solid angle of the
// disc, is 15 000: it would be all but white down to the horizon.
const float SUN_GLARE = 60.0;

void main() {
    vec3 sight = normalize(vSight);
    vec3 from = airStretched(g_CameraPosition - m_AirCentre);
    vec3 along = airStretched(sight);
    float enters;
    float leaves;
    float sun = sunDisc(g_CameraPosition, sight);
    bool throughAir = airCrossing(from, along, m_AirRadii.y, enters, leaves);
    if (behindTheGlobe(from, along, m_AirRadii.z) || (!throughAir && sun <= 0.0)) {
        discard;
    }
    if (!throughAir) {
        gl_FragColor = vec4(sun);
        return;
    }
    vec3 through;
    vec3 light = airScattered(g_CameraPosition, sight, from, along, enters, leaves, through);
    vec3 shown = airExposed(light);
    float left = dot(through, vec3(1.0 / 3.0)) * exp(-GLARE * dot(shown, vec3(0.2126, 0.7152, 0.0722)));
    // The disc is not brightened with the sky as night falls: it would stay white down to the horizon.
    vec3 disc = 1.0 - (1.0 - shown) * exp(-through * SUN_GLARE * m_AirSunBrightness);
    shown = mix(shown, disc, sun);
    left *= 1.0 - sun;
    // Premultiplied: the light is added, and what lies behind keeps the share that is left of it.
    gl_FragColor = vec4(airDithered(shown), 1.0 - left);
}
