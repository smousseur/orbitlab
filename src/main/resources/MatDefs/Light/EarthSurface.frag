#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "MatDefs/Light/Twilight.glsllib"
#import "MatDefs/Light/Eclipse.glsllib"
#ifdef AIR
#import "MatDefs/Fx/Air.glsllib"
uniform vec3 g_CameraPosition;
#endif

uniform mat4 g_WorldMatrix;

uniform sampler2D m_GroundMap;
uniform sampler2D m_CloudsAndWaterMap;
uniform sampler2D m_CitiesMap;

uniform float m_SunBrightness;
uniform float m_FallOffFactor;
uniform float m_NightAmbient;
uniform vec3 m_CityLight;
uniform float m_CityContrast;
uniform vec2 m_CityDusk;
uniform float m_CloudOverCities;
uniform float m_CloudWhite;
uniform float m_CloudHeight;
uniform float m_CloudShadow;

varying vec2 texCoord;
varying vec3 vPosWorld;
varying vec3 vNormalWorld;

const float PI = 3.14159265359;
const float EARTH_RADIUS = 6378.137;
// The Sun is never taken lower than 4.6 degrees over the ground to find what shades it: its rays
// would come from ever farther away, and the shadows would stretch over a ground already dark.
const float LOWEST_SUN = 0.08;
// Next to the poles, where the columns of the pictures meet, a step to the east crosses them all.
const float NARROWEST_PARALLEL = 0.05;

// How much of the Sun the clouds let through to the ground. The cloud that shades a place is not
// the one over it, but the one its ray to the Sun goes through.
float throughTheClouds(vec3 up, float sunCosine) {
    // The pictures start from the south, which the globe has on its own +Z: EllipsoidGlobe.java.
    vec3 northPole = -normalize(g_WorldMatrix[2].xyz);
    vec3 eastward = cross(northPole, up);
    float parallel = max(NARROWEST_PARALLEL, length(eastward));
    vec3 east = eastward / max(length(eastward), 1e-6);
    vec3 north = cross(up, east);

    float reach = m_CloudHeight / EARTH_RADIUS / max(sunCosine, LOWEST_SUN);
    vec2 aside = reach * vec2(dot(m_SunDirection, east) / parallel, dot(m_SunDirection, north));
    vec2 shading = texCoord + aside / vec2(2.0 * PI, PI);
    // The size of the pixel is the one of the ground: it stays so where the reach is cut short.
    float cloud =
        textureGrad(m_CloudsAndWaterMap, shading, dFdx(texCoord), dFdy(texCoord)).r;
    return 1.0 - m_CloudShadow * cloud;
}

// The lights of the cities, lit by the clock rather than by the dark: the height of the Sun decides
// alone, for the shadow of the Moon to cross them without lighting them.
vec3 cityLights(float sunCosine, float cloud) {
    float night = 1.0 - smoothstep(m_CityDusk.x, m_CityDusk.y, sunCosine);
    float city = pow(texture2D(m_CitiesMap, texCoord).r, m_CityContrast);
    return m_CityLight * city * night * (1.0 - m_CloudOverCities * cloud);
}

void main() {
    vec3 up = normalize(vNormalWorld);
    float sunCosine = dot(up, m_SunDirection);

    vec3 ground = texture2D(m_GroundMap, texCoord).rgb;
    float cloud = texture2D(m_CloudsAndWaterMap, texCoord).r;
    vec3 white = vec3(m_CloudWhite);

    vec3 sunlight = vec3(m_SunBrightness * eclipseIllumination(vPosWorld));
#ifdef AIR
    sunlight *= airOnTheGround(vPosWorld);
#endif
    sunlight *= lightFalloff(up, m_SunDirection, m_FallOffFactor);

    vec3 unlit = mix(ground, white, cloud) * m_NightAmbient;
    vec3 color = unlit + mix(ground * throughTheClouds(up, sunCosine), white, cloud) * sunlight;
    color += cityLights(sunCosine, cloud);

#ifdef AIR
    color = airDithered(airOver(g_CameraPosition, vPosWorld, unlit, color));
#endif

    gl_FragColor = vec4(color, 1.0);
}
