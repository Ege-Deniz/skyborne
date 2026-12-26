// The dragons on this page are the mod's own models and animations, drawn by the few hundred lines below.
// No libraries. The poses follow the same rules the game uses, and the flying is the mod's flight model.

export const rad = Math.PI / 180;
export const clamp = (v, a, b) => Math.max(a, Math.min(b, v));
export const lerp = (a, b, t) => a + (b - a) * t;
export const wrap = a => ((a + 540) % 360 + 360) % 360 - 180;

// ---------------------------------------------------------------- matrices, column by column
export const M = {
  id: () => new Float32Array([1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1]),
  mul(a, b, o = new Float32Array(16)) {
    for (let c = 0; c < 4; c++) for (let r = 0; r < 4; r++)
      o[c * 4 + r] = a[r] * b[c * 4] + a[4 + r] * b[c * 4 + 1] + a[8 + r] * b[c * 4 + 2] + a[12 + r] * b[c * 4 + 3];
    return o;
  },
  persp(fov, asp, n, f) {
    const t = 1 / Math.tan(fov / 2);
    return new Float32Array([t / asp, 0, 0, 0, 0, t, 0, 0, 0, 0, (f + n) / (n - f), -1, 0, 0, 2 * f * n / (n - f), 0]);
  },
  look(eye, at, roll = 0) {
    const f = norm(sub(at, eye));
    let s = norm(cross(f, [0, 1, 0])), u = cross(s, f);
    if (roll) {
      const c = Math.cos(roll), k = Math.sin(roll);
      [s, u] = [s.map((v, i) => v * c + u[i] * k), u.map((v, i) => v * c - s[i] * k)];
    }
    return new Float32Array([s[0], u[0], -f[0], 0, s[1], u[1], -f[1], 0, s[2], u[2], -f[2], 0, -dot(s, eye), -dot(u, eye), dot(f, eye), 1]);
  },
  // turn about y, then x, then z, then grow
  place(p, yaw, pitch, roll, k) {
    const m = rot(pitch, yaw, roll, "yxz");
    return new Float32Array([m[0] * k, m[3] * k, m[6] * k, 0, m[1] * k, m[4] * k, m[7] * k, 0, m[2] * k, m[5] * k, m[8] * k, 0, p[0], p[1], p[2], 1]);
  }
};
export const sub = (a, b) => [a[0] - b[0], a[1] - b[1], a[2] - b[2]];
export const add = (a, b, k = 1) => [a[0] + b[0] * k, a[1] + b[1] * k, a[2] + b[2] * k];
export const dot = (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
export const cross = (a, b) => [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]];
export const norm = a => { const l = Math.hypot(...a) || 1; return [a[0] / l, a[1] / l, a[2] / l]; };

const m3 = (a, b) => { const o = []; for (let r = 0; r < 3; r++) for (let c = 0; c < 3; c++) o.push(a[r * 3] * b[c] + a[r * 3 + 1] * b[3 + c] + a[r * 3 + 2] * b[6 + c]); return o; };
function rot(x, y, z, order = "zyx") {           // row by row
  const cx = Math.cos(x), sx = Math.sin(x), cy = Math.cos(y), sy = Math.sin(y), cz = Math.cos(z), sz = Math.sin(z);
  const X = [1, 0, 0, 0, cx, -sx, 0, sx, cx], Y = [cy, 0, sy, 0, 1, 0, -sy, 0, cy], Z = [cz, -sz, 0, sz, cz, 0, 0, 0, 1];
  return order === "zyx" ? m3(m3(Z, Y), X) : m3(m3(Y, X), Z);
}
const boneRot = (x, y, z) => rot(-x * rad, -y * rad, z * rad);   // the game mirrors x, so two of the turns change sign

// ---------------------------------------------------------------- a dragon

export async function loadDragon(gl, id, base) {
  const [data, img] = await Promise.all([fetch(`${base}${id}.json`).then(r => r.json()), loadImage(`${base}${id}.png`)]);
  return Object.assign(new Dragon(gl, id, data, img), { img, base });
}

// ---------------------------------------------------------------- its markings, painted onto a coat the way the game does it (client/Hide.java)

export const MARKS = ["socks", "blaze", "stripes", "patches", "spots", "cape", "bands", "speckles", "lace"], SHADES = ["pale", "dark", "copper", "bright"];
const bright = c => c[0] * .3 + c[1] * .59 + c[2] * .11, mix3 = (a, b, t) => a.map((v, i) => v + (b[i] - v) * t);
function paintFor(under, shine, shade) {
  const level = bright(under);
  if (shade === "pale") return level > 185 ? mix3(under, [150, 132, 124], .5) : mix3(under, [246, 239, 224], .8);
  if (shade === "dark") return level < 58 ? mix3(under, [134, 138, 156], .45) : mix3(under.map(v => v * .3), [24, 21, 30], .4);
  if (shade === "copper") return level < 58 ? mix3(under, [150, 78, 46], .8) : mix3(under, [176, 92, 52], .85);
  return mix3(shine, under, .12);
}
const pixels = (img, x, y, w, h) => { const c = new OffscreenCanvas(w, h).getContext("2d", { willReadFrequently: true }); c.drawImage(img, -x, -y); return c.getImageData(0, 0, w, h); };

/** marks: [["socks", "pale"], ...], at most two, or none to take them off again. */
export async function dress(d, coat, marks) {
  const mask = marks.length && await (d.masks ||= loadImage(`${d.base}${d.id}_marks.png`)), skin = pixels(d.img, coat * 256, 0, 256, 256), s = skin.data, glow = pixels(d.img, coat * 256, 256, 256, 256).data;
  marks.filter((m, i) => !i || m[0] !== marks[0][0]).forEach(([kind, shade]) => {
    const k = MARKS.indexOf(kind), on = pixels(mask, Math.floor(k / 3) * 256, 0, 256, 256).data, under = [0, 0, 0], shine = [0, 0, 0]; let n = 0, gn = 0;
    for (let i = 0; i < s.length; i += 4) {
      if (on[i + k % 3] > 100 && s[i + 3] > 128 && !glow[i + 3]) { n++; for (let j = 0; j < 3; j++) under[j] += s[i + j]; }
      if (glow[i + 3] > 128) { gn++; for (let j = 0; j < 3; j++) shine[j] += glow[i + j]; }
    }
    if (!n) return;
    const u = under.map(v => v / n), paint = paintFor(u, gn ? shine.map(v => v / gn) : u, shade), level = Math.max(12, bright(u));
    for (let i = 0; i < s.length; i += 4) {
      const much = on[i + k % 3]; if (!much || !s[i + 3] || glow[i + 3]) continue;
      const l = clamp(bright([s[i], s[i + 1], s[i + 2]]) / level, .72, 1.22), t = much / 255 * .94;
      for (let j = 0; j < 3; j++) s[i + j] = Math.round(lerp(s[i + j], paint[j] * l, t));
    }
  });
  const gl = d.gl; gl.bindTexture(gl.TEXTURE_2D, d.tex); gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, false);
  gl.texSubImage2D(gl.TEXTURE_2D, 0, coat * 256, 0, gl.RGBA, gl.UNSIGNED_BYTE, skin);
}
/** "Pale socks and dark stripes." */
export const marksName = (marks, words) => { const s = marks.map(([k, c]) => `${words.shade[c]} ${words.marks[k]}`).join(" and "); return s && s[0].toUpperCase() + s.slice(1) + "."; };
export function loadImage(src) {
  return new Promise((ok, no) => { const i = new Image(); i.onload = () => ok(i); i.onerror = no; i.src = src; });
}
export function texture(gl, img) {
  const t = gl.createTexture();
  gl.bindTexture(gl.TEXTURE_2D, t);
  gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, false);
  gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, img);
  for (const [k, v] of [[gl.TEXTURE_MIN_FILTER, gl.NEAREST], [gl.TEXTURE_MAG_FILTER, gl.NEAREST], [gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE], [gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE]]) gl.texParameteri(gl.TEXTURE_2D, k, v);
  return t;
}

export class Dragon {
  constructor(gl, id, data, img) {
    Object.assign(this, { gl, id, ...data });
    this.tex = texture(gl, img);
    this.cols = data.coats.length + 1;
    const V = [], I = [];
    const skip = data.bones.findIndex(b => b[0] === "lids");
    this.lids = skip;
    for (const c of data.cubes) {
      const [bone, thin, g, ox, oy, oz, w0, h0, d0, px, py, pz, rx, ry, rz] = c;
      const x0 = ox - g, y0 = oy - g, z0 = oz - g, w = w0 + 2 * g, h = h0 + 2 * g, d = d0 + 2 * g, x1 = x0 + w, y1 = y0 + h, z1 = z0 + d;
      const R = boneRot(rx, ry, rz), pv = [-px, py, pz];
      const F = [[[x0, y1, z0], [w, 0, 0], [0, -h, 0]], [[x1, y1, z1], [-w, 0, 0], [0, -h, 0]], [[x1, y1, z0], [0, 0, d], [0, -h, 0]],
                 [[x0, y1, z1], [0, 0, -d], [0, -h, 0]], [[x0, y1, z1], [w, 0, 0], [0, 0, -d]], [[x0, y0, z0], [w, 0, 0], [0, 0, d]]];
      F.forEach(([o, du, dv], f) => {
        const [u, v, fw, fh] = c.slice(15 + f * 4, 19 + f * 4);
        if (!fw || !fh) return;
        const n = V.length / 7;
        for (const [a, b] of [[0, 0], [1, 0], [1, 1], [0, 1]]) {
          const q = [-(o[0] + du[0] * a + dv[0] * b) - pv[0], o[1] + du[1] * a + dv[1] * b - pv[1], o[2] + du[2] * a + dv[2] * b - pv[2]];
          V.push(R[0] * q[0] + R[1] * q[1] + R[2] * q[2] + pv[0], R[3] * q[0] + R[4] * q[1] + R[5] * q[2] + pv[1], R[6] * q[0] + R[7] * q[1] + R[8] * q[2] + pv[2],
                 u + fw * a + (a ? -.02 : .02) * Math.sign(fw), v + fh * b + (b ? -.02 : .02) * Math.sign(fh), bone, thin);
        }
        I.push(n, n + 1, n + 2, n, n + 2, n + 3);
      });
    }
    this.count = I.length;
    this.vao = gl.createVertexArray();
    gl.bindVertexArray(this.vao);
    buffer(gl, gl.ARRAY_BUFFER, new Float32Array(V));
    attrs(gl, 28, [[0, 3, 0], [1, 2, 12], [2, 2, 20]]);
    buffer(gl, gl.ELEMENT_ARRAY_BUFFER, new Uint16Array(I));
    gl.bindVertexArray(null);
    this.mats = data.bones.map(M.id);
    this.pack = new Float32Array(data.bones.length * 12);
  }

  sample(keys, t, out, w, neutral) {
    if (!keys) return;
    const n = keys.length / 4;
    let i = 0;
    while (i < n - 1 && keys[(i + 1) * 4] <= t) i++;
    const a = i * 4, b = Math.min(i + 1, n - 1) * 4, span = keys[b] - keys[a], k = span > 0 ? clamp((t - keys[a]) / span, 0, 1) : 0;
    for (let j = 0; j < 3; j++) out[j] += (lerp(keys[a + 1 + j], keys[b + 1 + j], k) - neutral) * w;
  }

  // layers: [[animation, seconds, how much], ...], laid over each other. tweak: {bone: [x, y, z]} by hand.
  pose(layers, tweak = {}) {
    this.bones.forEach((b, i) => {
      const r = [b[5], b[6], b[7]], p = [0, 0, 0], s = [1, 1, 1];
      for (const [name, time, w] of layers) {
        const a = this.anims[name];
        if (!a || w <= 0.001) continue;
        const ch = a[2][i];
        if (!ch) continue;
        const t = a[1] ? time % a[0] : Math.min(time, a[0]);
        this.sample(ch[0], t, r, w, 0); this.sample(ch[1], t, p, w, 0); this.sample(ch[2], t, s, w, 1);
      }
      const h = tweak[b[0]];
      if (h) { r[0] += h[0]; r[1] += h[1]; r[2] += h[2]; }
      const R = boneRot(r[0], r[1], r[2]), v = [-b[2], b[3], b[4]];
      const L = new Float32Array(16);
      for (let c = 0; c < 3; c++) for (let q = 0; q < 3; q++) L[c * 4 + q] = R[q * 3 + c] * s[c];
      const at = [v[0] - p[0], v[1] + p[1], v[2] + p[2]];
      for (let q = 0; q < 3; q++) L[12 + q] = at[q] - (L[q] * v[0] + L[4 + q] * v[1] + L[8 + q] * v[2]);
      L[15] = 1;
      const m = b[1] < 0 ? L : M.mul(this.mats[b[1]], L);
      this.mats[i] = m;
      for (let q = 0; q < 3; q++) { this.pack[i * 12 + q * 4] = m[q]; this.pack[i * 12 + q * 4 + 1] = m[4 + q]; this.pack[i * 12 + q * 4 + 2] = m[8 + q]; this.pack[i * 12 + q * 4 + 3] = m[12 + q]; }
    });
  }
}

// ---------------------------------------------------------------- GL odds and ends

export function buffer(gl, kind, data, use = gl.STATIC_DRAW) { const b = gl.createBuffer(); gl.bindBuffer(kind, b); gl.bufferData(kind, data, use); return b; }
export function attrs(gl, stride, list, div = 0) {
  for (const [loc, size, off] of list) { gl.enableVertexAttribArray(loc); gl.vertexAttribPointer(loc, size, gl.FLOAT, false, stride, off); gl.vertexAttribDivisor(loc, div); }
}
export function program(gl, vs, fs) {
  const p = gl.createProgram();
  for (const [t, s] of [[gl.VERTEX_SHADER, vs], [gl.FRAGMENT_SHADER, fs]]) {
    const o = gl.createShader(t);
    gl.shaderSource(o, "#version 300 es\nprecision highp float;\nprecision highp int;\n" + s);
    gl.compileShader(o);
    if (!gl.getShaderParameter(o, gl.COMPILE_STATUS)) throw new Error(gl.getShaderInfoLog(o));
    gl.attachShader(p, o);
  }
  gl.linkProgram(p);
  if (!gl.getProgramParameter(p, gl.LINK_STATUS)) throw new Error(gl.getProgramInfoLog(p));
  const u = {};
  for (let i = 0; i < gl.getProgramParameter(p, gl.ACTIVE_UNIFORMS); i++) { const n = gl.getActiveUniform(p, i).name.replace("[0]", ""); u[n] = gl.getUniformLocation(p, n); }
  return { p, u };
}

export const SKY = `
uniform vec3 sun, sunCol, glowCol, sky0, sky1, sky2, sky3, sky4; uniform float night;
vec3 skyAt(vec3 d) {
  float h = d.y;
  vec3 c = mix(sky0, sky1, smoothstep(-.35, 0., h));
  c = mix(c, sky2, smoothstep(0., .14, h)); c = mix(c, sky3, smoothstep(.10, .42, h)); c = mix(c, sky4, smoothstep(.35, .95, h));
  float s = max(dot(d, sun), 0.);
  return c + glowCol * (pow(s, 6.) * .28 + pow(s, 40.) * .35 + pow(s, 400.) * .5);
}`;

const DRAGON_VS = `
layout(location=0) in vec3 p; layout(location=1) in vec2 uv; layout(location=2) in vec2 bt;
uniform vec4 B[156]; uniform mat4 model, vp; uniform float flat_; uniform vec3 sunDir;
out vec3 w; out vec2 t; out float thin;
void main() {
  int i = int(bt.x + .5) * 3; vec4 q = vec4(p, 1.);
  vec4 a = model * vec4(dot(B[i], q), dot(B[i+1], q), dot(B[i+2], q), 1.);
  if (flat_ > 0.) { a.xyz -= sunDir * (a.y / max(sunDir.y, .05)); a.y = .02; }
  w = a.xyz; t = uv; thin = bt.y; gl_Position = vp * a;
}`;
const DRAGON_FS = SKY + `
in vec3 w; in vec2 t; in float thin; out vec4 o;
uniform sampler2D tex; uniform float cols, coat, wear, flat_, shine, lit; uniform vec3 eye, cloth, fogCol; uniform vec2 fog;
vec4 at(float c, float r) { ivec2 q = ivec2(floor(t)) + ivec2(int(c) * 256, int(r) * 256); return texelFetch(tex, q, 0); }
void main() {
  vec4 c = at(coat, 0.);
  if (wear > 0.) { vec4 k = at(cols - 1., 0.), l = at(cols - 1., 1.); c = mix(c, vec4(k.rgb, 1.), k.a); c = mix(c, vec4(l.rgb * cloth, 1.), l.a); }
  if (c.a < .5) discard;
  if (flat_ > 0.) { o = vec4(fogCol, .34); return; }
  vec3 g = pow(c.rgb, vec3(2.2)), n = normalize(cross(dFdx(w), dFdy(w))), v = normalize(eye - w);
  if (dot(n, v) < 0.) n = -n;
  float d = dot(n, sun);
  vec3 amb = mix(sky0 * .75 + .05, mix(sky3, sky4, .4) + .12, n.y * .5 + .5) * lit;
  vec3 col = g * (amb + sunCol * max(d, 0.) * 2.1 + .1 + .34 * max(dot(n, v), 0.));
  float back = max(-d, 0.);
  vec3 web = pow(g, vec3(.8)) * sunCol * (back * 4.2 + .35);
  col = mix(col, col * .45 + web, thin * .75);
  float rim = pow(1. - max(dot(n, v), 0.), 3.) * max(dot(-v, sun) * .7 + .3, 0.);
  col += sunCol * rim * .35 * (g + .15);
  vec4 e = at(coat, 1.);
  col = mix(col, pow(e.rgb, vec3(2.2)) * shine, e.a * .92);
  float far = length(w - eye);
  col = mix(col, skyAt(-v), smoothstep(fog.x, fog.y, far));
  o = vec4(col, 1.);
}`;

const TONE = `vec3 tone(vec3 c) { c *= 1.05; c = c * (2.4 * c + .06) / (c * (2.2 * c + .62) + .14); return pow(clamp(c, 0., 1.), vec3(1. / 2.2)); }`;
export { TONE };

// ---------------------------------------------------------------- draws a scene into its own picture first, then lets the light bleed a little

export class Stage {
  constructor(canvas, opts = {}) {
    const gl = this.gl = canvas.getContext("webgl2", { antialias: false, alpha: false, powerPreference: "high-performance" });
    if (!gl) throw new Error("no WebGL 2");
    this.canvas = canvas;
    this.max = opts.dpr || 1.75;
    this.hdr = !!gl.getExtension("EXT_color_buffer_float") || !!gl.getExtension("EXT_color_buffer_half_float");
    this.dragon = program(gl, DRAGON_VS, DRAGON_FS);
    const FULL = "out vec2 q; void main() { q = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2); gl_Position = vec4(q * 2. - 1., 0., 1.); }";
    this.bright = program(gl, FULL, "in vec2 q; out vec4 o; uniform sampler2D a; uniform vec2 px; void main() { vec3 c = vec3(0.); for (int i = 0; i < 4; i++) c += min(texture(a, q + px * (vec2(i & 1, i >> 1) * 2. - 1.)).rgb, vec3(6.)); c *= .25; o = vec4(max(c - .85, 0.), 1.); }");
    this.blur = program(gl, FULL, "in vec2 q; out vec4 o; uniform sampler2D a; uniform vec2 px; void main() { vec3 c = texture(a, q).rgb * .2; for (int i = 1; i < 6; i++) { float k = exp(-float(i * i) / 9.) * .19; c += (texture(a, q + px * float(i)).rgb + texture(a, q - px * float(i)).rgb) * k; } o = vec4(c, 1.); }");
    this.last = program(gl, FULL, TONE + "in vec2 q; out vec4 o; uniform sampler2D a, b; uniform float bloom, white, dark; void main() { vec3 c = texture(a, q).rgb + texture(b, q).rgb * bloom; c = mix(c, vec3(1.25, 1.1, 1.05), white); vec2 v = q - .5; c *= 1. - dot(v, v) * dark; o = vec4(tone(c), 1.); }");
    this.empty = gl.createVertexArray();
    this.t0 = null;
  }

  size() {
    const gl = this.gl, k = Math.min(devicePixelRatio || 1, this.max), w = Math.max(2, Math.round(this.canvas.clientWidth * k)), h = Math.max(2, Math.round(this.canvas.clientHeight * k));
    if (this.w === w && this.h === h) return;
    Object.assign(this, { w, h });
    this.canvas.width = w; this.canvas.height = h;
    for (const t of this.targets || []) { gl.deleteFramebuffer(t.f); t.t && gl.deleteTexture(t.t); t.r && t.r.forEach(r => gl.deleteRenderbuffer(r)); }
    const inner = this.hdr ? gl.RGBA16F : gl.RGBA8, type = this.hdr ? gl.HALF_FLOAT : gl.UNSIGNED_BYTE;
    const flat = (w, h) => {
      const t = gl.createTexture(), f = gl.createFramebuffer();
      gl.bindTexture(gl.TEXTURE_2D, t);
      gl.texImage2D(gl.TEXTURE_2D, 0, inner, w, h, 0, gl.RGBA, type, null);
      for (const [k, v] of [[gl.TEXTURE_MIN_FILTER, gl.LINEAR], [gl.TEXTURE_MAG_FILTER, gl.LINEAR], [gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE], [gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE]]) gl.texParameteri(gl.TEXTURE_2D, k, v);
      gl.bindFramebuffer(gl.FRAMEBUFFER, f);
      gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, t, 0);
      return { f, t, w, h };
    };
    const n = Math.min(4, gl.getParameter(gl.MAX_SAMPLES)), f = gl.createFramebuffer(), c = gl.createRenderbuffer(), d = gl.createRenderbuffer();
    gl.bindFramebuffer(gl.FRAMEBUFFER, f);
    gl.bindRenderbuffer(gl.RENDERBUFFER, c); gl.renderbufferStorageMultisample(gl.RENDERBUFFER, n, inner, w, h);
    gl.framebufferRenderbuffer(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.RENDERBUFFER, c);
    gl.bindRenderbuffer(gl.RENDERBUFFER, d); gl.renderbufferStorageMultisample(gl.RENDERBUFFER, n, gl.DEPTH24_STENCIL8, w, h);
    gl.framebufferRenderbuffer(gl.FRAMEBUFFER, gl.DEPTH_STENCIL_ATTACHMENT, gl.RENDERBUFFER, d);
    this.ms = { f, r: [c, d], w, h };
    this.full = flat(w, h);
    this.a = flat(w >> 2 || 1, h >> 2 || 1);
    this.b = flat(w >> 2 || 1, h >> 2 || 1);
    this.targets = [this.ms, this.full, this.a, this.b];
  }

  begin() {
    this.size();
    const gl = this.gl;
    gl.bindFramebuffer(gl.FRAMEBUFFER, this.ms.f);
    gl.viewport(0, 0, this.w, this.h);
    gl.clearColor(0, 0, 0, 1);
    gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT | gl.STENCIL_BUFFER_BIT);
    gl.enable(gl.DEPTH_TEST);
    gl.disable(gl.BLEND);
    gl.disable(gl.CULL_FACE);
  }

  end({ bloom = .8, white = 0, dark = .35 } = {}) {
    const gl = this.gl, pass = (pr, to, src, set) => {
      gl.bindFramebuffer(gl.FRAMEBUFFER, to ? to.f : null);
      gl.viewport(0, 0, to ? to.w : this.w, to ? to.h : this.h);
      gl.useProgram(pr.p);
      gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, src.t); gl.uniform1i(pr.u.a, 0);
      set && set(pr.u);
      gl.drawArrays(gl.TRIANGLES, 0, 3);
    };
    gl.bindFramebuffer(gl.READ_FRAMEBUFFER, this.ms.f);
    gl.bindFramebuffer(gl.DRAW_FRAMEBUFFER, this.full.f);
    gl.blitFramebuffer(0, 0, this.w, this.h, 0, 0, this.w, this.h, gl.COLOR_BUFFER_BIT, gl.NEAREST);
    gl.disable(gl.DEPTH_TEST);
    gl.bindVertexArray(this.empty);
    pass(this.bright, this.a, this.full, u => gl.uniform2f(u.px, 1 / this.w, 1 / this.h));
    for (const k of [1, 2.4]) {
      pass(this.blur, this.b, this.a, u => gl.uniform2f(u.px, k / this.a.w, 0));
      pass(this.blur, this.a, this.b, u => gl.uniform2f(u.px, 0, k / this.a.h));
    }
    pass(this.last, null, this.full, u => {
      gl.activeTexture(gl.TEXTURE1); gl.bindTexture(gl.TEXTURE_2D, this.a.t); gl.uniform1i(u.b, 1);
      gl.uniform1f(u.bloom, bloom); gl.uniform1f(u.white, white); gl.uniform1f(u.dark, dark);
      gl.activeTexture(gl.TEXTURE0);
    });
    gl.bindVertexArray(null);
  }

  light(u, L) {
    const gl = this.gl;
    gl.uniform3fv(u.sun, L.sun); gl.uniform3fv(u.sunCol, L.sunCol); gl.uniform3fv(u.glowCol, L.glow);
    L.sky.forEach((c, i) => gl.uniform3fv(u["sky" + i], c));
  }

  draw(d, model, cam, L, o = {}) {
    const gl = this.gl, { p, u } = this.dragon;
    gl.useProgram(p);
    this.light(u, L);
    gl.uniform4fv(u.B, d.pack);
    gl.uniformMatrix4fv(u.model, false, model); gl.uniformMatrix4fv(u.vp, false, cam.vp);
    gl.uniform3fv(u.eye, cam.eye); gl.uniform3fv(u.sunDir, L.sun);
    gl.uniform1f(u.cols, d.cols); gl.uniform1f(u.coat, o.coat || 0); gl.uniform1f(u.wear, o.wear ? 1 : 0);
    gl.uniform3fv(u.cloth, o.cloth || [.85, .27, .18]); gl.uniform1f(u.shine, o.shine ?? 1.9); gl.uniform1f(u.lit, L.lit ?? 1);
    gl.uniform2fv(u.fog, L.fog || [1e5, 2e5]);
    gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, d.tex); gl.uniform1i(u.tex, 0);
    gl.bindVertexArray(d.vao);
    if (o.shadow) {                              // its shadow, squashed onto the ground, each spot darkened once
      gl.uniform1f(u.flat_, 1); gl.uniform3fv(u.fogCol, o.shadow);
      gl.enable(gl.BLEND); gl.blendFunc(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA);
      gl.enable(gl.STENCIL_TEST); gl.stencilFunc(gl.EQUAL, 0, 255); gl.stencilOp(gl.KEEP, gl.KEEP, gl.INCR); gl.depthMask(false);
      gl.drawElements(gl.TRIANGLES, d.count, gl.UNSIGNED_SHORT, 0);
      gl.disable(gl.STENCIL_TEST); gl.disable(gl.BLEND); gl.depthMask(true);
    }
    gl.uniform1f(u.flat_, 0);
    gl.drawElements(gl.TRIANGLES, d.count, gl.UNSIGNED_SHORT, 0);
    gl.bindVertexArray(null);
  }
}

export function camera(stage, eye, at, fov, roll = 0, shift = [0, 0]) {
  const view = M.look(eye, at, roll), proj = M.persp(fov * rad, stage.canvas.clientWidth / Math.max(1, stage.canvas.clientHeight), .1, 3000);
  proj[8] = -shift[0]; proj[9] = -shift[1];               // slides the picture without turning the camera
  return { eye, view, proj, vp: M.mul(proj, view) };
}
export const hex = h => [1, 3, 5].map(i => Math.pow(parseInt(h.slice(i, i + 2), 16) / 255, 2.2));

// runs a frame function only while its canvas can be seen
export function whileSeen(canvas, frame) {
  let on = false, last = 0, id = 0;
  const loop = t => { if (!on) return; const dt = Math.min(.05, (t - last) / 1000 || .016); last = t; frame(dt, t / 1000); id = requestAnimationFrame(loop); };
  const go = v => { v = v && !document.hidden; if (v === on) return; on = v; if (on) { last = performance.now(); id = requestAnimationFrame(loop); } else cancelAnimationFrame(id); };
  let seen = false;
  new IntersectionObserver(e => { seen = e[e.length - 1].isIntersecting; go(seen); }, { rootMargin: "60px" }).observe(canvas);
  document.addEventListener("visibilitychange", () => go(seen));
}
