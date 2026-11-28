attribute vec2 aPos;      // 0..1, y hacia arriba
uniform vec4 uRect;       // x0,y0,x1,y1 en NDC
uniform float uRot;       // giro (rad) alrededor del centro del quad (0 = sin giro)
uniform float uAspect;    // ancho / alto del lienzo, para girar en píxeles
varying vec2 vUv;
void main() {
    vUv = aPos;
    vec2 c = (uRect.xy + uRect.zw) * 0.5;
    vec2 hs = (uRect.zw - uRect.xy) * 0.5;
    vec2 l = (aPos - 0.5) * 2.0 * hs;
    if (uRot != 0.0) {
        l.x *= uAspect;
        float cr = cos(uRot);
        float sr = sin(uRot);
        l = vec2(cr * l.x - sr * l.y, sr * l.x + cr * l.y);
        l.x /= uAspect;
    }
    gl_Position = vec4(c + l, 0.0, 1.0);
}
