#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform vec4  m_Color;
uniform float m_PointSize;
uniform float m_EdgePx;
uniform vec4  m_EdgeColor;

varying vec4 vColor;

void main() {
    vec2  offset = abs(gl_PointCoord - 0.5) * (m_PointSize + 2.0 * m_EdgePx);
    float square = clamp(0.5 * m_PointSize + 0.5 - max(offset.x, offset.y), 0.0, 1.0);

    vec4 color = m_Color * vColor;
    gl_FragColor = vec4(mix(m_EdgeColor.rgb, color.rgb, square), color.a);
}
