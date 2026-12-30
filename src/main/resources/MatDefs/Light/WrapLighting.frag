#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Lighting.glsllib"
#import "MatDefs/Light/Twilight.glsllib"
#import "MatDefs/Light/Eclipse.glsllib"
#ifdef AIR
#import "MatDefs/Fx/Air.glsllib"
uniform vec3 g_CameraPosition;
#endif

uniform vec4 g_LightData[NB_LIGHTS];

uniform float m_FallOffFactor;
uniform vec3 m_SunColour;

#ifdef DIFFUSEMAP
uniform sampler2D m_DiffuseMap;
#endif

varying vec2 texCoord;
varying vec3 vNormal;
varying vec3 vPos;
varying vec3 vPosWorld;
varying vec3 AmbientSum;
varying vec4 DiffuseSum;

void main() {
    vec3 normal = normalize(vNormal);
    if (!gl_FrontFacing) {
        normal = -normal;
    }

#ifdef DIFFUSEMAP
    vec4 diffuseColor = texture2D(m_DiffuseMap, texCoord);
#else
    vec4 diffuseColor = vec4(1.0);
#endif

    vec3 color = AmbientSum * diffuseColor.rgb;
#ifdef AIR
    vec3 unlit = color;
    vec3 sunlight = eclipseIllumination(vPosWorld) * airOnTheGround(vPosWorld);
#else
    vec3 sunlight = eclipseIllumination(vPosWorld) * m_SunColour;
#endif

    for (int i = 0; i < NB_LIGHTS; i += 3) {
        vec4 lightColor = g_LightData[i];
        vec4 lightData1 = g_LightData[i + 1];

        vec4 lightDir;
        vec3 lightVec;
        lightComputeDir(vPos, lightColor.w, lightData1, lightDir, lightVec);

        float diff = lightFalloff(normal, lightDir.xyz, m_FallOffFactor);
        color += DiffuseSum.rgb * lightColor.rgb * diffuseColor.rgb * diff * lightDir.w * sunlight;
    }

#ifdef AIR
    color = airDithered(airOver(g_CameraPosition, vPosWorld, unlit, color));
#endif

    gl_FragColor = vec4(color, DiffuseSum.a * diffuseColor.a);
}
