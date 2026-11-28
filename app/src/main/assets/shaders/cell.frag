#extension GL_OES_EGL_image_external : require
precision highp float;

varying vec2 vUv;
uniform samplerExternalOES uTex;
uniform mat4 uSt;          // matriz del SurfaceTexture
uniform vec2 uQuadPx;      // tamaño del quad (celda + margen de sombra) en px
uniform vec2 uCellPx;      // tamaño de la celda en px
uniform vec2 uTexel;       // 1 / tamaño del vídeo
uniform vec2 uCrop;        // recorte "cover" en espacio de pantalla
uniform vec3 uXf;          // zoom, panX, panY
uniform vec2 uFlip;        // 1 / -1
uniform float uRot;        // cuartos de vuelta
uniform int uFilter;
uniform vec4 uAdj;         // brillo, contraste, saturación, nitidez
uniform float uTime;       // segundos
uniform float uHas;
uniform float uRadius;     // px
uniform float uBorder;     // px
uniform vec4 uBorderColor;
uniform vec4 uGlow;        // rgb + alpha
uniform vec2 uGlowP;       // tamaño px, desplazamiento vertical px (hacia abajo)
uniform float uAlpha;
uniform float uRotRad;     // giro de la celda
uniform vec2 uReveal;      // fracción visible en x (izq→der) e y (arriba→abajo)

float sdBox(vec2 p, vec2 b, float r) {
    vec2 q = abs(p) - b + r;
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

vec4 smp(vec2 v) {
    v = clamp(v, 0.002, 0.998);
    return texture2D(uTex, (uSt * vec4(v, 0.0, 1.0)).xy);
}

vec2 toVideo(vec2 q) {
    q *= uFlip;
    for (int i = 0; i < 3; i++) {
        if (float(i) < uRot) q = vec2(q.y, -q.x);
    }
    return q + 0.5;
}

void main() {
    vec2 p = (vUv - 0.5) * uQuadPx;
    if (uRotRad != 0.0) {
        float cr = cos(uRotRad);
        float sr = sin(uRotRad);
        p = vec2(cr * p.x + sr * p.y, -sr * p.x + cr * p.y);
    }
    vec2 c0 = p / uCellPx + 0.5;
    if (c0.x > uReveal.x || (1.0 - c0.y) > uReveal.y) { gl_FragColor = vec4(0.0); return; }
    float r = min(uRadius, min(uCellPx.x, uCellPx.y) * 0.5);
    float d = sdBox(p, uCellPx * 0.5, r);
    float aa = 1.0 - smoothstep(-0.75, 0.75, d);
    vec3 col = vec3(0.09, 0.09, 0.11);

    if (uHas > 0.5 && aa > 0.0) {
        vec2 c = p / uCellPx + 0.5;
        vec2 q = c - 0.5;
        float sh = 0.0;
        if (uFilter == 11) q.x = -abs(q.x);
        if (uFilter == 9) {
            vec2 g = vec2(48.0, 48.0 * uCellPx.y / uCellPx.x);
            q = (floor(c * g) + 0.5) / g - 0.5;
        }
        if (uFilter == 10) {
            float band = floor(c.y * 24.0);
            float n = fract(sin(band * 12.9898 + floor(uTime * 9.0) * 78.233) * 43758.5453);
            if (n > 0.92) q.x += (n - 0.92) * 1.5;
            sh = 0.004;
        }
        q = q / uXf.x * uCrop + uXf.yz;
        vec2 v = toVideo(q);

        vec3 s;
        if (uFilter == 10) {
            s = vec3(smp(v + vec2(sh, 0.0)).r, smp(v).g, smp(v - vec2(sh, 0.0)).b);
            s *= 0.92 + 0.08 * sin(c.y * uCellPx.y * 1.2 + uTime * 30.0);
        } else if (uFilter == 8) {
            s = vec3(0.0);
            for (int i = -1; i <= 1; i++) {
                for (int j = -1; j <= 1; j++) {
                    s += smp(v + vec2(float(i), float(j)) * 0.010).rgb;
                }
            }
            s /= 9.0;
        } else {
            s = smp(v).rgb;
        }

        if (uAdj.w > 0.01) {
            vec2 st = uTexel * 1.5;
            vec3 n = (smp(v + vec2(st.x, 0.0)).rgb + smp(v - vec2(st.x, 0.0)).rgb
                    + smp(v + vec2(0.0, st.y)).rgb + smp(v - vec2(0.0, st.y)).rgb) * 0.25;
            s += (s - n) * uAdj.w * 2.5;
        }

        float l = dot(s, vec3(0.299, 0.587, 0.114));
        if (uFilter == 1) s = vec3(l);
        else if (uFilter == 2) s = vec3(dot(s, vec3(0.393, 0.769, 0.189)), dot(s, vec3(0.349, 0.686, 0.168)), dot(s, vec3(0.272, 0.534, 0.131)));
        else if (uFilter == 3) { s = mix(vec3(l), s, 0.6) * vec3(1.05, 0.95, 0.8) + 0.04; s = (s - 0.5) * 0.9 + 0.5; }
        else if (uFilter == 4) s *= vec3(1.1, 1.0, 0.85);
        else if (uFilter == 5) s *= vec3(0.85, 0.98, 1.15);
        else if (uFilter == 6) s = (s - 0.5) * 1.5 + 0.5;
        else if (uFilter == 7) s *= 1.0 - smoothstep(0.25, 0.75, length(c - 0.5)) * 0.8;
        else if (uFilter == 12) s = 1.0 - s;

        s += uAdj.x;
        s = (s - 0.5) * uAdj.y + 0.5;
        s = mix(vec3(dot(s, vec3(0.299, 0.587, 0.114))), s, uAdj.z);
        col = clamp(s, 0.0, 1.0);
    }

    if (uBorder > 0.0) {
        float bm = smoothstep(-uBorder - 0.75, -uBorder + 0.75, d);
        col = mix(col, uBorderColor.rgb, bm * uBorderColor.a);
    }

    float gl = 0.0;
    if (uGlow.a > 0.0) {
        float d2 = sdBox(p - vec2(0.0, -uGlowP.y), uCellPx * 0.5, r);
        gl = 1.0 - smoothstep(-uGlowP.x * 0.2, uGlowP.x, d2);
        gl *= gl * uGlow.a;
    }
    float a = aa + (1.0 - aa) * gl;
    vec3 rgb = (col * aa + uGlow.rgb * gl * (1.0 - aa)) / max(a, 0.0001);
    gl_FragColor = vec4(rgb, a * uAlpha);
}

