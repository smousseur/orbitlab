#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "MatDefs/Light/Eclipse.glsllib"
#import "MatDefs/Fx/Air.glsllib"

uniform vec3 g_CameraPosition;
uniform mat4 g_WorldMatrix;
uniform sampler2D m_GroundMap;
uniform sampler2D m_Layers;
uniform sampler2D m_Relief;
uniform float m_SunBrightness;
uniform float m_NightAmbient;
uniform float m_ReliefGain;
uniform float m_GlintGain;
uniform float m_GlintWidth;
uniform float m_GlintCap;
uniform float m_CityGain;
uniform float m_CloudHeight;
uniform float m_GroundGain;
uniform vec3 m_Ocean;

varying vec2 texCoord;
varying vec3 vPosWorld;
varying vec3 vNormalWorld;

const float PI = 3.14159265359;

float falloff(float cosine) {
    return max(0.0, cosine) * smoothstep(0.0, 0.3, cosine);
}

void main() {
    vec3 normal = normalize(vNormalWorld);
    float lon = 2.0 * PI * texCoord.x - PI;
    float lat = PI * texCoord.y - 0.5 * PI;
    mat3 world = mat3(g_WorldMatrix);
    vec3 east = normalize(world * vec3(-sin(lon), -cos(lon), 0.0));
    vec3 north = normalize(world * vec3(-sin(lat) * cos(lon), sin(lat) * sin(lon), -cos(lat)));

    vec3 ground = texture2D(m_GroundMap, texCoord).rgb;
    vec3 layers = texture2D(m_Layers, texCoord).rgb;
    float cloud = layers.r;
    float water = layers.b;

#if !defined(PAINTED) && !defined(BAKED)
    float deep = water * (1.0 - smoothstep(0.002, 0.02, max(ground.r, ground.g)));
    ground = mix(1.0 - exp(-ground * m_GroundGain), m_Ocean, deep);
#endif

    vec3 sight = normalize(g_CameraPosition - vPosWorld);
    float sunCosine = dot(normal, m_SunDirection);
    vec3 sunlight = eclipseIllumination(vPosWorld) * airOnTheGround(vPosWorld) * m_SunBrightness;

    vec3 slope = normal;
    float shade = 1.0;
#ifndef PAINTED
    vec2 rise = (texture2D(m_Relief, texCoord).rg - 0.5) * 2.0 * 0.15 * m_ReliefGain;
    slope = normalize(normal - rise.x * east - rise.y * north);
    vec2 aside = vec2(dot(m_SunDirection, east), dot(m_SunDirection, north))
        / max(sunCosine, 0.08) * m_CloudHeight / 6378.0;
    vec2 above = texCoord + vec2(aside.x / (2.0 * PI * max(0.05, cos(lat))), aside.y / PI);
    shade = 1.0 - 0.65 * textureGrad(m_Layers, above, dFdx(texCoord), dFdy(texCoord)).r;
#endif

    float day = falloff(dot(slope, m_SunDirection)) * smoothstep(-0.02, 0.05, sunCosine);
    vec3 lit = ground * day * shade * sunlight;

    vec3 half_ = normalize(m_SunDirection + sight);
    float nh = max(0.0, dot(normal, half_));
    float nv = max(0.05, dot(normal, sight));
    float nl = max(0.0, sunCosine);
    float a2 = m_GlintWidth;
    float spread = a2 / (PI * pow(nh * nh * (a2 - 1.0) + 1.0, 2.0));
    float fresnel = 0.02 + 0.98 * pow(1.0 - max(0.0, dot(half_, sight)), 5.0);
    float mask = 1.0 / (2.0 * mix(2.0 * nl * nv, nl + nv, sqrt(a2)) + 1e-4);
    float glint = spread * fresnel * mask * nl * PI * m_GlintGain;
    lit += m_GlintCap * (1.0 - exp(-glint / m_GlintCap)) * water * shade * (1.0 - cloud) * sunlight;

    vec3 unlit = ground * m_NightAmbient;
#ifndef PAINTED
    lit = mix(lit, vec3(0.88) * falloff(sunCosine) * sunlight, cloud);
    unlit = mix(unlit, vec3(0.8) * m_NightAmbient, cloud);
#endif

    float dark = 1.0 - smoothstep(-0.12, 0.02, sunCosine);
    float city = pow(layers.g, 1.4) * m_CityGain * dark * (1.0 - 0.85 * cloud);
    lit += unlit + city * vec3(1.0, 0.74, 0.42);

    gl_FragColor = vec4(airDithered(airOver(g_CameraPosition, vPosWorld, unlit, lit)), 1.0);
}
