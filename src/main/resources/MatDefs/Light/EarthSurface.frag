#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "MatDefs/Light/Twilight.glsllib"
#import "MatDefs/Light/Eclipse.glsllib"
#ifdef AIR
#import "MatDefs/Fx/Air.glsllib"
#endif

uniform vec3 g_CameraPosition;
uniform mat4 g_WorldMatrix;

uniform sampler2D m_GroundMap;
uniform sampler2D m_CloudsAndWaterMap;
uniform sampler2D m_ReliefMap;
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
uniform float m_SlopeRange;
uniform float m_SlopeFlat;
uniform float m_ReliefGain;
uniform vec2 m_ReliefDusk;
uniform float m_GlintWidth;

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
// How much of the light water sends back when it is looked at from straight above.
const float WATER_MIRROR = 0.02;
// The sea is never taken as seen from lower than 3 degrees: at the very edge of the globe, where the
// Sun sets, its glint would be nothing divided by nothing.
const float LOWEST_SIGHT = 0.05;

// How much of the Sun the clouds let through to the ground. The cloud that shades a place is not
// the one over it, but the one its ray to the Sun goes through.
float throughTheClouds(vec3 east, vec3 north, float parallel, float sunCosine) {
    float reach = m_CloudHeight / EARTH_RADIUS / max(sunCosine, LOWEST_SUN);
    vec2 aside = reach * vec2(dot(m_SunDirection, east) / parallel, dot(m_SunDirection, north));
    vec2 shading = texCoord + aside / vec2(2.0 * PI, PI);
    // The size of the pixel is the one of the ground: it stays so where the reach is cut short.
    float cloud =
        textureGrad(m_CloudsAndWaterMap, shading, dFdx(texCoord), dFdy(texCoord)).r;
    return 1.0 - m_CloudShadow * cloud;
}

// Which way the ground faces, its slopes made steeper than they are. Level again once the Sun has
// set, or the exaggerated slopes would catch it well into the night.
vec3 facing(vec3 up, vec3 east, vec3 north, float sunCosine) {
    vec2 rise = (texture2D(m_ReliefMap, texCoord).rg - m_SlopeFlat) / (1.0 - m_SlopeFlat);
    rise *= m_SlopeRange * m_ReliefGain;
    rise *= smoothstep(m_ReliefDusk.x, m_ReliefDusk.y, sunCosine);
    return normalize(up - rise.x * east - rise.y * north);
}

// How bright the sea mirrors the Sun, next to a white surface facing it. The waves are small
// mirrors turned every way around the upright: the GGX law for how many face the right one, with
// Schlick's Fresnel for what each sends back and Hammon's fit for what they hide of one another.
float glint(vec3 up, float sunCosine) {
    vec3 sight = normalize(g_CameraPosition - vPosWorld);
    vec3 halfway = m_SunDirection + sight;
    // Nothing where the Sun is right behind the edge of the globe.
    halfway /= max(length(halfway), 1e-4);
    float upright = max(0.0, dot(up, halfway));
    float seen = max(LOWEST_SIGHT, dot(up, sight));
    float lit = max(0.0, sunCosine);

    float spread = upright * upright * (m_GlintWidth - 1.0) + 1.0;
    float facingRight = m_GlintWidth / (spread * spread);
    // Rounded over 1 where the Sun is right behind the eye, the cosine would leave a black point.
    float aside = 1.0 - clamp(dot(halfway, sight), 0.0, 1.0);
    float sentBack = WATER_MIRROR + (1.0 - WATER_MIRROR) * pow(aside, 5.0);
    float hidden = mix(2.0 * lit * seen, lit + seen, sqrt(m_GlintWidth));
    return facingRight * sentBack * lit / (2.0 * hidden);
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

    // The pictures start from the south, which the globe has on its own +Z: EllipsoidGlobe.java.
    vec3 northPole = -normalize(g_WorldMatrix[2].xyz);
    vec3 eastward = cross(northPole, up);
    float parallel = max(NARROWEST_PARALLEL, length(eastward));
    vec3 east = eastward / max(length(eastward), 1e-6);
    vec3 north = cross(up, east);

    vec3 ground = texture2D(m_GroundMap, texCoord).rgb;
    vec2 cloudAndWater = texture2D(m_CloudsAndWaterMap, texCoord).rg;
    float cloud = cloudAndWater.r;
    // Read as it is, a picture half as fine as the ground leaves a dull edge along the coasts.
    float water = min(1.0, 2.0 * cloudAndWater.g);
    vec3 white = vec3(m_CloudWhite);

    vec3 sunlight = vec3(m_SunBrightness * eclipseIllumination(vPosWorld));
#ifdef AIR
    sunlight *= airOnTheGround(vPosWorld);
#endif

    vec3 slope = facing(up, east, north, sunCosine);
    vec3 day = ground * lightFalloff(slope, m_SunDirection, m_FallOffFactor);
    day += water * glint(up, sunCosine);
    day *= throughTheClouds(east, north, parallel, sunCosine);
    vec3 cloudy = white * lightFalloff(up, m_SunDirection, m_FallOffFactor);

    vec3 unlit = mix(ground, white, cloud) * m_NightAmbient;
    vec3 color = unlit + mix(day, cloudy, cloud) * sunlight;
    color += cityLights(sunCosine, cloud);

#ifdef AIR
    color = airDithered(airOver(g_CameraPosition, vPosWorld, unlit, color));
#endif

    gl_FragColor = vec4(color, 1.0);
}
