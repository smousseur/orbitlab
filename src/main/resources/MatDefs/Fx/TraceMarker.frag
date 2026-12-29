#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform vec4 m_Color;

varying vec4 vColor;

void main() {
    gl_FragColor = m_Color * vColor;
}
