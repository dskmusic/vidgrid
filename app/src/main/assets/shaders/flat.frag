precision highp float;

varying vec2 vUv;
uniform int uMode;         // 0 sólido, 1 degradado, 2 imagen (cover), 3 textura premultiplicada (texto)
uniform vec4 uC1;
uniform vec4 uC2;
uniform vec4 uC3;
uniform float uUse3;
uniform vec2 uDir;
uniform vec2 uCrop;
uniform sampler2D uImg;
uniform float uAlpha;

void main() {
    if (uMode == 0) {
        gl_FragColor = vec4(uC1.rgb, uC1.a * uAlpha);
    } else if (uMode == 1) {
        float t = clamp(dot(vUv - 0.5, uDir) / (abs(uDir.x) + abs(uDir.y)) + 0.5, 0.0, 1.0);
        vec4 c;
        if (uUse3 > 0.5) c = t < 0.5 ? mix(uC1, uC2, t * 2.0) : mix(uC2, uC3, (t - 0.5) * 2.0);
        else c = mix(uC1, uC2, t);
        gl_FragColor = vec4(c.rgb, c.a * uAlpha);
    } else {
        vec2 uv = (vUv - 0.5) * uCrop + 0.5;
        gl_FragColor = texture2D(uImg, vec2(uv.x, 1.0 - uv.y)) * uAlpha;
    }
}

