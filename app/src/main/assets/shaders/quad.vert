attribute vec2 aPos;      // 0..1, y hacia arriba
uniform vec4 uRect;       // x0,y0,x1,y1 en NDC
varying vec2 vUv;
void main() {
    vUv = aPos;
    gl_Position = vec4(mix(uRect.xy, uRect.zw, aPos), 0.0, 1.0);
}
