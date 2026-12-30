#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "probe/fx7/Atmosphere.glsllib"
uniform vec3 g_CameraPosition;
uniform float m_StarVeil;
varying vec3 sightLine;
void main() {
    vec3 sight = normalize(sightLine);
    vec3 ro = stretched(g_CameraPosition - m_PlanetCentre);
    vec3 rd = stretched(sight);
    vec3 light = vec3(0.0);
    vec3 through = vec3(1.0);
    float t0; float t1;
    if (cross2(ro, rd, RT, t0, t1)) {
        light = scatter(ro, rd, max(0.0, t0), t1, sight, through);
    }
    // The Sun's disc, 0.533 degrees across, with one pixel of softness.
    float off = length(sight - m_SunDir);
    float edge = fwidth(off);
    float disc = 1.0 - smoothstep(0.00465 - edge, 0.00465 + edge, off);
    vec3 colour = exposed(light + through * disc * m_SunLight * 60.0);
    float hidden = 1.0 - dot(through, vec3(1.0 / 3.0));
    float glare = exp(-m_StarVeil * dot(exposed(light), vec3(0.2126, 0.7152, 0.0722)));
    gl_FragColor = vec4(colour, 1.0 - (1.0 - hidden) * glare * (1.0 - disc));
}
