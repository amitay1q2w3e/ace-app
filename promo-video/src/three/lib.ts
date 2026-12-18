import * as THREE from 'three';
import {toCreasedNormals} from 'three/examples/jsm/utils/BufferGeometryUtils.js';

// ---------- Shapes ----------
export const roundedRect = (w: number, h: number, r: number) => {
  const s = new THREE.Shape();
  const x = -w / 2, y = -h / 2;
  r = Math.min(r, w / 2, h / 2);
  s.moveTo(x + r, y);
  s.lineTo(x + w - r, y);
  s.absarc(x + w - r, y + r, r, -Math.PI / 2, 0, false);
  s.lineTo(x + w, y + h - r);
  s.absarc(x + w - r, y + h - r, r, 0, Math.PI / 2, false);
  s.lineTo(x + r, y + h);
  s.absarc(x + r, y + h - r, r, Math.PI / 2, Math.PI, false);
  s.lineTo(x, y + r);
  s.absarc(x + r, y + r, r, Math.PI, Math.PI * 1.5, false);
  return s;
};

/** App-icon superellipse |x/a|^n + |y/a|^n = 1. */
export const squircle = (size: number, n = 5, segments = 160) => {
  const a = size / 2;
  const pts: THREE.Vector2[] = [];
  for (let i = 0; i < segments; i++) {
    const t = (i / segments) * Math.PI * 2;
    const c = Math.cos(t), s = Math.sin(t);
    pts.push(new THREE.Vector2(a * Math.sign(c) * Math.pow(Math.abs(c), 2 / n), a * Math.sign(s) * Math.pow(Math.abs(s), 2 / n)));
  }
  return new THREE.Shape(pts);
};

/** A flat shape whose UVs run 0..1 across its bounding box (ShapeGeometry's own UVs are in shape units). */
export const flatGeometry = (shape: THREE.Shape, w: number, h: number, segments = 32) => {
  const g = new THREE.ShapeGeometry(shape, segments);
  const pos = g.attributes.position;
  const uv = g.attributes.uv;
  for (let i = 0; i < pos.count; i++) uv.setXY(i, pos.getX(i) / w + 0.5, pos.getY(i) / h + 0.5);
  uv.needsUpdate = true;
  return g;
};

export const extruded = (shape: THREE.Shape, depth: number, bevel: number, bevelSegments = 6, curveSegments = 48) => {
  const g = new THREE.ExtrudeGeometry(shape, {depth, bevelEnabled: true, bevelThickness: bevel, bevelSize: bevel, bevelSegments, curveSegments});
  g.translate(0, 0, -depth / 2);
  // Smooth shading across the many small side and bevel facets (no visible stair-steps in close-ups).
  // toCreasedNormals matches vertices on a 0.01-unit grid, too coarse for these small parts: work at 1000x scale.
  g.scale(1000, 1000, 1000);
  const smooth = toCreasedNormals(g, (25 * Math.PI) / 180);
  smooth.scale(0.001, 0.001, 0.001);
  return smooth;
};

// ---------- Canvas textures ----------
const canvasTexture = (w: number, h: number, draw: (c: CanvasRenderingContext2D) => void) => {
  const cv = document.createElement('canvas');
  cv.width = w;
  cv.height = h;
  draw(cv.getContext('2d')!);
  const t = new THREE.CanvasTexture(cv);
  t.colorSpace = THREE.SRGBColorSpace;
  return t;
};

export const glowTexture = () =>
  canvasTexture(256, 256, (c) => {
    const g = c.createRadialGradient(128, 128, 0, 128, 128, 128);
    g.addColorStop(0, 'rgba(255,255,255,1)');
    g.addColorStop(0.35, 'rgba(255,255,255,0.45)');
    g.addColorStop(0.7, 'rgba(255,255,255,0.1)');
    g.addColorStop(1, 'rgba(255,255,255,0)');
    c.fillStyle = g;
    c.fillRect(0, 0, 256, 256);
  });

export const shadowTexture = () =>
  canvasTexture(512, 256, (c) => {
    c.filter = 'blur(22px)';
    c.fillStyle = 'rgba(0,0,0,1)';
    c.beginPath();
    (c as any).roundRect(70, 60, 372, 136, 30);
    c.fill();
  });

export const glintTexture = () =>
  canvasTexture(512, 512, (c) => {
    const g = c.createRadialGradient(256, 256, 0, 256, 256, 120);
    g.addColorStop(0, 'rgba(255,255,255,1)');
    g.addColorStop(0.15, 'rgba(255,255,255,0.7)');
    g.addColorStop(1, 'rgba(255,255,255,0)');
    c.fillStyle = g;
    c.fillRect(0, 0, 512, 512);
  });

// ---------- Colours (sRGB hex -> linear working space) ----------
export const ACE = {
  teal: new THREE.Color('#46D0C9'),
  violet: new THREE.Color('#8B5CF6'),
  pink: new THREE.Color('#FF4F9A'),
  orange: new THREE.Color('#FF9A3C'),
};

// ---------- Shaders ----------
const GRADIENT_GLSL = /* glsl */ `
uniform vec3 uC0; uniform vec3 uC1; uniform vec3 uC2; uniform vec3 uC3;
vec3 aceGrad(float t) {
  t = clamp(t, 0.0, 1.0);
  if (t < 0.3333) return mix(uC0, uC1, t / 0.3333);
  if (t < 0.6666) return mix(uC1, uC2, (t - 0.3333) / 0.3333);
  return mix(uC2, uC3, (t - 0.6666) / 0.3334);
}`;
const gradientUniforms = () => ({
  uC0: {value: ACE.teal.clone()}, uC1: {value: ACE.violet.clone()}, uC2: {value: ACE.pink.clone()}, uC3: {value: ACE.orange.clone()},
});

/** A real screenshot (or a cut-out of one) on glass: push between two screens, a light sweep and a soft gloss. */
export const uiMaterial = (a: THREE.Texture, b?: THREE.Texture) =>
  new THREE.ShaderMaterial({
    uniforms: {
      uA: {value: a}, uB: {value: b ?? a}, uPush: {value: 0}, uSweep: {value: -1}, uSweepStrength: {value: 0.5},
      uGloss: {value: 0.035}, uOpacity: {value: 1}, uDim: {value: 0},
    },
    vertexShader: /* glsl */ `
      varying vec2 vUv;
      void main() { vUv = uv; gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0); }`,
    fragmentShader: /* glsl */ `
      uniform sampler2D uA; uniform sampler2D uB; uniform float uPush; uniform float uSweep;
      uniform float uSweepStrength; uniform float uGloss; uniform float uOpacity; uniform float uDim;
      varying vec2 vUv;
      void main() {
        float x = vUv.x + uPush;
        vec3 col = x < 1.0 ? texture2D(uA, vec2(x, vUv.y)).rgb : texture2D(uB, vec2(x - 1.0, vUv.y)).rgb;
        col *= 1.0 - uDim; // 1 = screen off (black glass)
        if (uSweep >= 0.0) {
          float d = vUv.x * 0.55 + (1.0 - vUv.y) * 0.85;
          float c = mix(-0.35, 1.75, uSweep);
          col += vec3(1.0) * uSweepStrength * exp(-pow((d - c) / 0.11, 2.0));
        }
        col += vec3(1.0) * uGloss * smoothstep(0.95, 0.0, distance(vUv, vec2(0.12, 0.96)));
        gl_FragColor = vec4(col, uOpacity);
        #include <colorspace_fragment>
      }`,
    toneMapped: false,
    transparent: true,
  });

/** The comet of light that runs along the icon's edge. Angles in degrees, counter-clockwise from +x. */
export const ringMaterial = () =>
  new THREE.ShaderMaterial({
    uniforms: {uHead: {value: 0}, uTail: {value: 0}, uIntensity: {value: 2.2}, ...gradientUniforms()},
    vertexShader: /* glsl */ `
      varying vec2 vPos;
      void main() { vPos = position.xy; gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0); }`,
    fragmentShader: /* glsl */ `
      ${GRADIENT_GLSL}
      uniform float uHead; uniform float uTail; uniform float uIntensity;
      varying vec2 vPos;
      void main() {
        float a = degrees(atan(vPos.y, vPos.x));
        float len = uHead - uTail;
        if (len <= 0.01) discard;
        // distance (deg) behind the head, wrapped
        float back = mod(uHead - a, 360.0);
        if (back > len) discard;
        float t = back / len;            // 0 at the head, 1 at the tail
        vec3 col = aceGrad(1.0 - t);
        float k = pow(1.0 - t, 1.6) * smoothstep(0.0, 0.035, t); // soft leading edge, brightest just behind it
        col = mix(col, vec3(1.0), smoothstep(0.12, 0.02, t) * 0.7);
        gl_FragColor = vec4(col * k * uIntensity, 1.0);
        #include <colorspace_fragment>
      }`,
    blending: THREE.AdditiveBlending,
    transparent: true,
    depthWrite: false,
    toneMapped: false,
  });

export const MAX_BARS = 36;

/** One plane draws the light bar, its break into a waveform, and the fold into the two library thumbnails. */
export const barsMaterial = (thumbL: THREE.Texture, thumbR: THREE.Texture) =>
  new THREE.ShaderMaterial({
    uniforms: {
      uBars: {value: Array.from({length: MAX_BARS}, () => new THREE.Vector4())},
      uFlips: {value: new Array(MAX_BARS).fill(0)},
      uRect: {value: new THREE.Vector4()},
      uMerge: {value: 1}, uRound: {value: 1}, uSweep: {value: -1}, uGlow: {value: 1},
      uThumbL: {value: thumbL}, uThumbR: {value: thumbR},
      uRectL: {value: new THREE.Vector4()}, uRectR: {value: new THREE.Vector4()},
      uSpan: {value: new THREE.Vector2(-2.4, 2.4)},
      ...gradientUniforms(),
    },
    vertexShader: /* glsl */ `
      varying vec2 vPos;
      void main() { vPos = position.xy; gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0); }`,
    fragmentShader: /* glsl */ `
      ${GRADIENT_GLSL}
      #define N ${MAX_BARS}
      uniform vec4 uBars[N]; uniform float uFlips[N]; uniform vec4 uRect;
      uniform float uMerge; uniform float uRound; uniform float uSweep; uniform float uGlow;
      uniform sampler2D uThumbL; uniform sampler2D uThumbR; uniform vec4 uRectL; uniform vec4 uRectR;
      uniform vec2 uSpan;
      varying vec2 vPos;
      float sdBox(vec2 p, vec2 b, float r) { vec2 q = abs(p) - b + r; return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r; }
      void main() {
        vec2 p = vPos;
        float dB = 1e5; int best = 0; float bestFlip = 0.0; vec2 bestC = vec2(0.0); vec2 bestHalf = vec2(1.0);
        for (int i = 0; i < N; i++) {
          vec4 b = uBars[i];
          float fl = uFlips[i];
          vec2 hs = b.zw * 0.5;
          hs.x *= max(abs(cos(3.14159265 * fl)), 0.002);
          float r = min(hs.x, hs.y) * uRound;
          float d = sdBox(p - b.xy, hs, r);
          if (d < dB) { dB = d; best = i; bestFlip = fl; bestC = b.xy; bestHalf = b.zw * 0.5; }
        }
        float dM = sdBox(p - uRect.xy, uRect.zw * 0.5, uRect.w * 0.5);
        float d = mix(dB, dM, uMerge);
        float aa = fwidth(d) * 0.75 + 1e-5;
        float body = clamp(0.5 - d / aa, 0.0, 1.0);
        float t = (p.x - uSpan.x) / (uSpan.y - uSpan.x);
        vec3 col = aceGrad(t);
        // shaded as a glass tube across its short side, with a soft specular line
        vec2 c = mix(bestC, uRect.xy, uMerge);
        vec2 hh = mix(bestHalf, uRect.zw * 0.5, uMerge);
        float across = hh.x < hh.y ? (p.x - c.x) / max(hh.x, 1e-4) : (p.y - c.y) / max(hh.y, 1e-4);
        across = clamp(across, -1.0, 1.0);
        float tube = sqrt(max(0.0, 1.0 - across * across));
        col *= 0.68 + 0.45 * tube;
        col += vec3(1.0) * 0.3 * exp(-pow((across - 0.38) / 0.2, 2.0));
        if (bestFlip > 0.5 && uMerge < 0.5) {
          vec4 R = best < N / 2 ? uRectL : uRectR;
          vec2 uv = (p - R.xy) / R.zw + 0.5;
          vec3 tex = best < N / 2 ? texture2D(uThumbL, uv).rgb : texture2D(uThumbR, uv).rgb;
          col = tex;
        }
        if (uSweep >= 0.0) {
          float hx = mix(uRect.x - uRect.z * 0.5, uRect.x + uRect.z * 0.5, uSweep);
          col += vec3(1.0) * 0.9 * exp(-pow((p.x - hx) / 0.16, 2.0)) * uMerge;
        }
        // The bars are solid; their glow is added light (premultiplied output), so it brightens the dark
        // background but never washes a white screen out.
        float halo = uGlow * 0.55 * exp(-max(d, 0.0) / 0.05) * (1.0 - body) * (bestFlip > 0.5 ? 0.0 : 1.0);
        // encode to the output colour space first, then premultiply (encoding after would inflate the faint glow)
        vec3 bodyOut = linearToOutputTexel(vec4(col, 1.0)).rgb;
        vec3 glowOut = linearToOutputTexel(vec4(aceGrad(t), 1.0)).rgb;
        gl_FragColor = vec4(bodyOut * body + glowOut * halo, body);
      }`,
    transparent: true,
    premultipliedAlpha: true,
    depthWrite: false,
    toneMapped: false,
  });
