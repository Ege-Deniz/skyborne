// A piece of the world for a dragon to stand in: blocks out to the horizon, real shadows, grass in the wind, clouds with
// shadows of their own, and whatever is drifting through the air. No pictures are loaded; it's all made here from a few numbers.
import { program, buffer, M, SKY, hex, norm, add, clamp, lerp } from "./engine.js";

// ---------------------------------------------------------------- numbers that look like land
export const hash = (x, z, s = 0) => { let h = Math.imul(x | 0, 374761393) + Math.imul(z | 0, 668265263) + Math.imul(s | 0, 1274126177) | 0; h = Math.imul(h ^ h >>> 13, 1274126177); return ((h ^ h >>> 16) >>> 0) / 4294967296; };
export const smooth = (a, b, v) => { const t = clamp((v - a) / (b - a), 0, 1); return t * t * (3 - 2 * t); };
export function noise(x, z, s = 0) {
  const i = Math.floor(x), j = Math.floor(z), f = x - i, g = z - j, u = f * f * (3 - 2 * f), v = g * g * (3 - 2 * g);
  return lerp(lerp(hash(i, j, s), hash(i + 1, j, s), u), lerp(hash(i, j + 1, s), hash(i + 1, j + 1, s), u), v) * 2 - 1;
}
export function fbm(x, z, s = 0, n = 4) { let a = .5, o = 0; for (let i = 0; i < n; i++) { o += noise(x, z, s + i) * a; x = x * 2.03 + 11.3; z = z * 2.03 - 7.1; a *= .5; } return o; }
export const ridge = (x, z, s = 0) => { let a = .55, o = 0; for (let i = 0; i < 4; i++) { const n = 1 - Math.abs(noise(x, z, s + i)); o += n * n * a; x = x * 2.07 + 3.7; z = z * 2.07 + 9.2; a *= .48; } return o; };

const rgb = h => typeof h === "number" ? h : parseInt(h.slice(1), 16);
export const shade = (h, k) => { h = rgb(h); const f = v => clamp(Math.round(v * k), 0, 255); return f(h >> 16) << 16 | f(h >> 8 & 255) << 8 | f(h & 255); };
export const blend = (a, b, t) => { a = rgb(a); b = rgb(b); const f = s => Math.round(lerp(a >> s & 255, b >> s & 255, t)); return f(16) << 16 | f(8) << 8 | f(0); };
const pick = (list, r) => rgb(list[Math.floor(r * list.length) % list.length]);

// ---------------------------------------------------------------- lots of little faces, twelve bytes a corner
// what: 0 ground, 1 leaves, 2 something that sways, 3 something that glows
const U = 16, FLAT = [255, 255, 255, 255];
class Faces {
  constructor(n = 1 << 15) { this.n = 0; this.grow(n); }
  grow(n) { const b = new ArrayBuffer(n * 12), old = this.u8; this.cap = n; this.i16 = new Int16Array(b); this.u8 = new Uint8Array(b); if (old) this.u8.set(old); }
  quad(p, side, col, what = 0, ao = FLAT) {
    if (this.n + 4 > this.cap) this.grow(this.cap * 2);
    const from = ao[0] + ao[2] < ao[1] + ao[3] ? 1 : 0;       // cut it along the darker corner, or the shade gets a kink in it
    for (let q = 0; q < 4; q++) {
      const c = p[(q + from) & 3], i = this.n * 6, j = this.n * 12;
      this.i16[i] = Math.round(c[0] * U); this.i16[i + 1] = Math.round(c[1] * U); this.i16[i + 2] = Math.round(c[2] * U);
      this.u8[j + 6] = what; this.u8[j + 7] = ao[(q + from) & 3];
      this.u8[j + 8] = col >> 16; this.u8[j + 9] = col >> 8 & 255; this.u8[j + 10] = col & 255; this.u8[j + 11] = side;
      this.n++;
    }
  }
  box(x0, y0, z0, x1, y1, z1, col, what = 0, open = 63, ao = null) {
    const F = [[[x1, y1, z1], [x1, y0, z1], [x1, y0, z0], [x1, y1, z0]], [[x0, y1, z0], [x0, y0, z0], [x0, y0, z1], [x0, y1, z1]], [[x0, y1, z0], [x0, y1, z1], [x1, y1, z1], [x1, y1, z0]],
               [[x0, y0, z1], [x0, y0, z0], [x1, y0, z0], [x1, y0, z1]], [[x0, y1, z1], [x0, y0, z1], [x1, y0, z1], [x1, y1, z1]], [[x1, y1, z0], [x1, y0, z0], [x0, y0, z0], [x0, y1, z0]]];
    for (let f = 0; f < 6; f++) if (open >> f & 1) this.quad(F[f], f, col, what, ao ? F[f].map(p => p[1] === y1 ? ao[1] : ao[0]) : FLAT);
  }
  // things stood in the grass: the higher up, the more they move
  stalk(x0, y0, z0, x1, y1, z1, col, a, b) { this.box(x0, y0, z0, x1, y1, z1, rgb(col), 2, 63, [a, b]); }
  send(gl) {
    const vao = gl.createVertexArray(), ix = new Uint32Array(this.n / 4 * 6);
    for (let i = 0, q = 0; q < this.n; q += 4) { ix[i++] = q; ix[i++] = q + 1; ix[i++] = q + 2; ix[i++] = q; ix[i++] = q + 2; ix[i++] = q + 3; }
    gl.bindVertexArray(vao);
    buffer(gl, gl.ARRAY_BUFFER, this.u8.subarray(0, this.n * 12));
    for (const [loc, size, type, off] of [[0, 3, gl.SHORT, 0], [1, 2, gl.UNSIGNED_BYTE, 6], [2, 4, gl.UNSIGNED_BYTE, 8]]) { gl.enableVertexAttribArray(loc); gl.vertexAttribPointer(loc, size, type, false, 12, off); }
    buffer(gl, gl.ELEMENT_ARRAY_BUFFER, ix);
    gl.bindVertexArray(null);
    return { vao, n: ix.length };
  }
}
export { Faces };

// ---------------------------------------------------------------- trees, block by block
function plant(out, x, y, z, kind, r, near) {
  const T = TREES[kind], bits = new Map(), key = (a, b, c) => (a + 32) * 4096 + (b + 32) * 64 + c + 32, put = (a, b, c, col, what) => bits.set(key(a, b, c), [a, b, c, col, what]);
  const rnd = i => hash(x * 7 + i, z * 13 - i, 91), leaf = (a, b, c) => { const q = hash(x + a * 3, z + c * 5, b + 7); put(a, b, c, shade(pick(T.leaf, q), .9 + hash(a, c, b * 3 + x) * .2), 1); };
  const disc = (h, rad, miss = .5, cx = 0, cz = 0) => { for (let a = -Math.ceil(rad); a <= rad; a++) for (let c = -Math.ceil(rad); c <= rad; c++) { const d = Math.hypot(a, c); if (d > rad + .3 || d > rad - .5 && hash(a + x, c + z, h) < miss) continue; leaf(a + cx, h, c + cz); } };
  let tall = 4 + Math.floor(r * 3);
  if (kind === "oak" || kind === "birch" || kind === "dark") {
    if (kind !== "oak") tall += 1; const w = kind === "dark" ? 3.4 : 2.4;
    disc(tall - 2, w, .35); disc(tall - 1, w, .5); disc(tall, w - 1, .3); disc(tall + 1, w - 1.4, .4);
  } else if (kind === "spruce") {
    tall = 8 + Math.floor(r * 6);
    for (let h = 2, i = 0; h <= tall; h++, i++) { const w = lerp(3.4, .6, (h - 2) / (tall - 2)) * (i % 2 ? .62 : 1); disc(h, w, .3); }
    leaf(0, tall + 1, 0);
  } else if (kind === "cherry") {
    tall = 5 + Math.floor(r * 2); const bx = rnd(1) < .5 ? 1 : -1, bz = rnd(2) < .5 ? 1 : -1;
    for (let i = 1; i < 3; i++) put(bx * i, tall - 2 + i - 1, 0, T.wood, 0); for (let i = 1; i < 3; i++) put(0, tall - 2 + i - 1, bz * i, T.wood, 0);
    disc(tall, 4.2, .4, bx, bz); disc(tall + 1, 4.4, .45, bx, bz); disc(tall + 2, 3.4, .4, bx, 0); disc(tall + 3, 2, .4, 0, bz);
    for (let a = -4; a <= 4; a++) for (let c = -4; c <= 4; c++) if (Math.hypot(a, c) < 4.6 && hash(a + x, c - z, 5) < .22) leaf(a + bx, tall - 1, c + bz);
  } else if (kind === "acacia") {
    tall = 5 + Math.floor(r * 2); const bx = rnd(1) < .5 ? 1 : -1;
    for (let i = 1; i < 3; i++) put(bx * i, tall - 2 + i, i - 1, T.wood, 0);
    disc(tall + 1, 3.4, .3, bx * 2, 1); disc(tall + 2, 1.8, .3, bx * 2, 1); disc(tall - 1, 2, .3, -bx, 0);
  } else if (kind === "swamp") {
    tall = 5 + Math.floor(r * 2);
    disc(tall - 1, 3.8, .35); disc(tall, 3.4, .4); disc(tall + 1, 2, .4);
    for (let a = -4; a <= 4; a++) for (let c = -4; c <= 4; c++) if (Math.abs(Math.hypot(a, c) - 3.8) < .7 && hash(a - x, c + z, 6) < .4) for (let i = 2, k = 2 + Math.floor(hash(a, c, x) * 4); i < k + 1; i++) put(a, tall - i, c, shade(T.leaf[0], .7), 1);
  }
  if (kind === "dead") { tall = 3 + Math.floor(r * 3); put(1, tall - 1, 0, T.wood, 0); put(0, tall - 2, -1, T.wood, 0); }
  for (let h = -1; h < tall; h++) { put(0, h, 0, shade(T.wood, .92 + hash(x, h, z) * .16), 0); if (kind === "dark") put(1, h, 0, shade(T.wood, .95), 0); }
  for (const [a, b, c, col, what] of bits.values()) {
    let open = 0, hid = 0;
    for (const [i, [p, q, s]] of [[1, 0, 0], [-1, 0, 0], [0, 1, 0], [0, -1, 0], [0, 0, 1], [0, 0, -1]].entries()) bits.has(key(a + p, b + q, c + s)) ? hid++ : open |= 1 << i;
    if (!open) continue;
    const up = what === 1 && bits.has(key(a, b + 1, c)) ? .84 : 1;
    out.box(x + a, y + b, z + c, x + a + 1, y + b + 1, z + c + 1, shade(col, up), what, open, what ? [175, 255] : null);
  }
}
// a tree you'll never get near
function far(out, x, y, z, kind, r) {
  const T = TREES[kind], c = pick(T.leaf, r), w = kind === "spruce" ? 2 : 2.5, h = kind === "spruce" ? 9 + r * 4 : 6 + r * 3;
  out.box(x - .5, y - 2, z - .5, x + .5, y + h * .5, z + .5, rgb(T.wood), 0, 51);
  if (kind === "dead") return;
  if (kind === "spruce") { out.box(x - 3, y + 2, z - 3, x + 3, y + h * .5, z + 3, shade(c, .85), 1); out.box(x - 1.5, y + h * .5, z - 1.5, x + 1.5, y + h, z + 1.5, c, 1, 55); }
  else { out.box(x - w, y + h * .5 - 1, z - w, x + w, y + h - 1, z + w, shade(c, .92), 1); out.box(x - w + 1, y + h - 1, z - w + 1, x + w - 1, y + h, z + w - 1, c, 1, 55); }
}
const TREES = {
  oak: { wood: 0x6b5232, leaf: ["#4f8a35", "#5a9a3b", "#488031"] }, birch: { wood: 0xd9d6c8, leaf: ["#7fae52", "#8ab95a", "#74a24a"] }, dark: { wood: 0x3b2a1b, leaf: ["#2f5a34", "#35653a", "#294f2f"] },
  spruce: { wood: 0x4b3421, leaf: ["#e8eefb", "#2f5548", "#355d4f", "#2a4c42", "#dfe8f7"] }, cherry: { wood: 0x3d2630, leaf: ["#f4b4cc", "#f9c6d9", "#eaa0be", "#ffd6e4"] }, acacia: { wood: 0x6d6459, leaf: ["#8c9a45", "#9aa650", "#7d8b3c"] },
  swamp: { wood: 0x5a4630, leaf: ["#56683a", "#617440", "#4b5c33"] }, dead: { wood: 0x7a6a55, leaf: ["#7a6a55"] }, plainspruce: { wood: 0x4b3421, leaf: ["#2f5548"] }
};

// ---------------------------------------------------------------- how it's lit. The same light the dragons are drawn in
const LIT = SKY + `
precision highp sampler2DShadow;
uniform vec3 eye; uniform vec2 haze; uniform vec4 mist; uniform float lit, t; uniform vec4 under, sky_; uniform vec3 dye;
uniform sampler2DShadow shA, shB; uniform mat4 mA, mB; uniform sampler2D cover;
float h31(ivec3 i) { uint h = uint(i.x * 73856093 ^ i.y * 19349663 ^ i.z * 83492791); h = (h ^ (h >> 13)) * 1274126177u; return float((h ^ (h >> 16)) & 1023u) / 1023.; }
float tap(sampler2DShadow s, mat4 m, vec3 w, float px) {
  vec3 q = (m * vec4(w, 1.)).xyz * .5 + .5; vec2 e = min(q.xy, 1. - q.xy);
  if (e.x < 0. || e.y < 0. || q.z > 1.) return 1.;
  float v = 0.; for (int i = 0; i < 9; i++) v += texture(s, vec3(q.xy + (vec2(i % 3, i / 3) - 1.) * px, q.z));
  return mix(1., v / 9., smoothstep(0., .04, min(e.x, e.y)));
}
float cloudy(vec3 w) { return 1. - sky_.w * texture(cover, (w.xz + sun.xz / max(sun.y, .12) * (sky_.z - w.y) - sky_.xy) / 768.).r; }
float sunny(vec3 w, vec3 n) { vec3 q = w + n * .07; return tap(shA, mA, q, 1.1 / 2048.) * tap(shB, mB, q, 1.6 / 1024.) * cloudy(w); }
vec3 ambient(float up) { return mix(sky0 * .75 + .05, mix(sky3, sky4, .4) + .12, up * .5 + .5) * lit; }
vec3 air(vec3 c, vec3 w) {
  vec3 v = w - eye; float d = length(v); v /= d;
  float f = 1. - exp(-pow(d / haze.x, haze.y)), m = mist.x * smoothstep(mist.z, mist.y, w.y) * (1. - exp(-d / mist.w));
  return mix(c, skyAt(normalize(vec3(v.x, max(v.y, .015), v.z))), clamp(max(f, m), 0., 1.));
}`;
const FACE_VS = `
layout(location=0) in vec3 p; layout(location=1) in vec2 k; layout(location=2) in vec4 c;
uniform mat4 vp, m; uniform float t, wind; out vec3 w, l; flat out vec3 nn, ln, cc; flat out int what; out float ao;
const vec3 N[6] = vec3[6](vec3(1,0,0), vec3(-1,0,0), vec3(0,1,0), vec3(0,-1,0), vec3(0,0,1), vec3(0,0,-1));
void main() {
  l = p / 16.; what = int(k.x + .5); ao = k.y / 255.; ln = N[int(c.a + .5)]; cc = pow(c.rgb / 255., vec3(2.2)); w = (m * vec4(l, 1.)).xyz; nn = mat3(m) * ln;
  if (what == 1) w += wind * .05 * vec3(sin(t * 1.3 + l.x * .7 + l.y), sin(t * 1.7 + l.z * .9) * .5, cos(t * 1.1 + l.z * .6 + l.y));
  if (what == 2) { w.xz += wind * ao * vec2(.16, .07) * (sin(t * 1.6 + l.x * .8 + l.z * .5) + .6); }
  gl_Position = vp * vec4(w, 1.);
}`;
const FACE_FS = LIT + `
in vec3 w, l; flat in vec3 nn, ln, cc; flat in int what; in float ao; out vec4 o; uniform float own;
void main() {
  vec3 v = normalize(w - eye); float d = length(w - eye), near = exp(-d / 34.);
  float grain = h31(ivec3(floor((l - ln * .01) * (own > 0. ? 1. : 16.)))), lump = h31(ivec3(floor(l - ln * .01)) + 71);
  vec3 g = cc * dye * (1. + (grain - .5) * .3 * max(near, own * .5) + (own > 0. ? 0. : (lump - .5) * .1));
  if (what == 3) { o = vec4(air(cc * (2.2 + grain), w), 1.); return; } if (own > 0.) g /= dye * .7 + .3;
  if (what == 1 && grain < .24) g *= mix(1., .62, near);
  float a = what == 2 ? .55 + .45 * ao : ao, n = max(dot(nn, sun), 0.), s = own > 0. ? 1. : sunny(w, nn);
  if (nn.y > .5 && own == 0.) n = pow(n, .72);                              // low light still finds the tops of things
  float u = smoothstep(under.w, under.w * .25, length(w.xz - under.xz)) * step(.5, nn.y) * smoothstep(1.8, .4, abs(w.y - under.y));
  vec3 col = g * (ambient(nn.y) * a * a * (1. - u * .5) + sunCol * n * 1.8 * s + .07 * a);
  if (what > 0) col += g * sunCol * s * (max(-dot(nn, sun), 0.) * .75 + pow(max(dot(v, sun), 0.), 4.) * .5) * a;
  o = vec4(air(col, w), 1.);
}`;
const WATER_VS = "uniform mat4 vp; uniform vec3 eye; uniform float level; out vec3 w; void main() { vec2 q = vec2(ivec2(0x1c >> gl_VertexID & 1, 0x32 >> gl_VertexID & 1)) * 2. - 1.; w = vec3(eye.x + q.x * 1500., level, eye.z + q.y * 1500.); gl_Position = vp * vec4(w, 1.); }";
const WATER_FS = LIT + `
in vec3 w; out vec4 o; uniform vec3 deep; uniform float calm;
void main() {
  vec3 v = w - eye; float d = length(v); v /= d; vec2 c = floor(w.xz * 4.) / 4.; float k = exp(-d / 120.);
  vec2 r = vec2(sin(c.x * 1.3 + c.y * .4 + t * 1.2) + sin(c.y * 2.1 - t * 1.7 + c.x * .9), sin(c.y * 1.6 - t * 1.4) + sin(c.x * 1.9 + c.y * .7 + t * 1.1));
  vec3 n = normalize(vec3(r.x, calm, r.y * .8)), q = reflect(v, n); q.y = abs(q.y) + .02; q = normalize(q);
  float f = .05 + .95 * pow(1. - max(dot(-v, n), 0.), 4.), s = sunny(w, vec3(0., 1., 0.));
  vec3 sp = skyAt(q) + sunCol * pow(max(dot(q, sun), 0.), 90.) * 5. * s * step(.35, h31(ivec3(floor(vec3(w.xz * 2., t * 2.5)))));
  vec3 body = deep * dye * (ambient(1.) + sunCol * max(sun.y, 0.) * s);
  o = vec4(air(mix(body, sp, f), w), clamp(mix(.62, 1., f) + (1. - k) * .4, 0., 1.));
}`;
const CLOUD_FS = LIT + `
in vec3 w, l; flat in vec3 nn, ln, cc; flat in int what; in float ao; out vec4 o; uniform vec3 white, shadeCol; uniform float solid;
void main() { vec3 v = w - eye; float d = length(v.xz); v = normalize(v); float s = pow(max(dot(v, sun), 0.), 5.);
  vec3 c = mix(shadeCol, white, .5 + .5 * nn.y) + sunCol * (max(dot(nn, sun), 0.) * .35 + s * .55); float a = solid * smoothstep(1250., 420., d);
  o = vec4(mix(c, skyAt(normalize(vec3(v.x, max(v.y, .02), v.z))), smoothstep(200., 1250., d) * .75), a); }`;
// a tuft is a handful of blades, and gusts go over the hill like a hand over a cat
const GRASS_VS = `
layout(location=0) in vec3 b; layout(location=1) in vec4 at; layout(location=2) in vec4 tint; uniform mat4 vp; uniform vec3 eye; uniform float t, wind, tall; uniform vec4 under; out vec3 w, base; out float h; flat out vec3 cc; flat out float gust;
float r(float a) { return fract(sin(a * 91.17 + at.w * 47.3) * 43758.5453); }
void main() {
  float i = b.x, a = r(i) * 6.283, far = length(at.xyz - eye), H = (.24 + .62 * pow(r(i + 20.), 1.6)) * tall * tint.a; h = b.z;
  vec2 o = vec2(r(i + 40.), r(i + 60.)) * .9 - .45, side = vec2(cos(a), sin(a)); float W = (.021 + .016 * r(i + 80.)) * (1. + far * .035);
  gust = smoothstep(.1, 1., sin(dot(at.xz, vec2(.16, .07)) - t * 1.25 + sin(at.z * .11 + t * .2) * 1.3)) * wind;
  vec2 bend = vec2(.9, .35) * (.06 + gust * .34) * wind + side.yx * .05 * sin(t * 2.1 + i + at.w * 9.) * wind;
  vec2 lean = (vec2(r(i + 11.), r(i + 12.)) - .5) * .28;
  base = at.xyz + vec3(o.x, 0., o.y); H *= 1. - .75 * smoothstep(under.w * .7, under.w * .3, length(base.xz - under.xz));
  H *= smoothstep(tint.r < 0. ? 0. : 1.1, 2.1, far);
  w = base + vec3(side.x * b.y * W, b.z * H, side.y * b.y * W); w.xz += (bend + lean) * H * b.z; w.y -= length(bend) * H * b.z * .3;
  cc = pow(abs(tint.rgb), vec3(2.2)) * (.86 + .3 * r(i + 5.)); gl_Position = vp * vec4(w, 1.);
}`;
const GRASS_FS = LIT + `
in vec3 w, base; in float h; flat in vec3 cc; flat in float gust; out vec4 o;
void main() {
  vec3 v = normalize(w - eye); float s = sunny(base + vec3(0., .15 + h * .3, 0.), vec3(0., 1., 0.)), st = floor(h * 6.) / 6.;
  vec3 g = cc * dye * (.62 + .55 * st + gust * .22 * st);
  vec3 c = g * (ambient(.8) * (.55 + .45 * st) + sunCol * s * (pow(max(sun.y, 0.), .7) * 1.02 + .1) + .05) + g * sunCol * s * st * (pow(max(dot(v, sun), 0.), 3.) * 1.5 + .1);
  o = vec4(air(c, w), 1.);
}`;
// 1 specks in the light, 2 petals and leaves, 3 snow, 4 blown sand, 5 embers, 6 fireflies, 7 rain
const AIR_VS = `
uniform mat4 vp; uniform vec3 eye, X, Y, box, drift; uniform float t, size; uniform int kind; out vec2 q; out float glow, a; out vec3 w; flat out float r0;
vec4 r4(int i) { uvec4 u = uvec4(i * 4 + 1, i * 4 + 2, i * 4 + 3, i * 4 + 4) * uvec4(2654435761u, 2246822519u, 3266489917u, 668265263u); u ^= u >> 15; u *= 2246822519u; u ^= u >> 13; return vec4(u & 65535u) / 65535.; }
void main() {
  vec4 r = r4(gl_InstanceID), s = r4(gl_InstanceID + 5000); r0 = s.w; q = vec2(ivec2(0x1c >> gl_VertexID & 1, 0x32 >> gl_VertexID & 1)) * 2. - 1.;
  vec3 wob = kind == 7 ? vec3(0.) : vec3(sin(t * (.4 + s.x) + s.y * 6.), sin(t * (.6 + s.z) + s.x * 6.) * .5, cos(t * (.5 + s.y) + s.z * 6.)) * (kind == 6 ? 1.6 : .7);
  vec3 c = eye + mod(r.xyz * box + drift * t * (.7 + .6 * s.x) + wob - eye, box) - box * .5; float d = length(c - eye), z = size * (.6 + .9 * s.y);
  vec3 ax = X, ay = Y; if (kind == 7 || kind == 4) { ay = normalize(drift + vec3(0., 1e-4, 0.)); ax = normalize(cross(ay, c - eye)) * .16; if (kind == 4) { ax *= .9; } ay *= kind == 7 ? 7. : 3.; }
  if (kind == 2) { float g = t * (1. + s.z * 2.) + s.w * 6.; ax = cos(g) * X + sin(g) * Y; ay = (cos(g) * Y - sin(g) * X) * (.35 + .65 * abs(sin(t * (1.3 + s.x) + s.y * 6.))); }
  glow = kind == 6 ? pow(max(sin(t * (.5 + s.x * .7) + s.w * 6.283), 0.), 3.) : 1.; w = c + (ax * q.x + ay * q.y) * z;
  a = smoothstep(.6, 2., d) * (1. - smoothstep(.36, .5, max(abs(c.x - eye.x) / box.x, abs(c.z - eye.z) / box.z))) * (1. - smoothstep(.3, .5, abs(c.y - eye.y) / box.y)); gl_Position = vp * vec4(w, 1.);
}`;
const AIR_FS = LIT + `
in vec2 q; in float glow, a; in vec3 w; flat in float r0; uniform int kind; uniform vec3 tint, tint2; out vec4 o;
void main() {
  vec3 c = mix(tint, tint2, r0), v = normalize(w - eye); float s = pow(max(dot(v, sun), 0.), 3.), k = 1.;
  if (kind == 5 || kind == 6) { o = vec4(c * 5. * glow, a * min(1., glow * 1.5)); return; }
  if (kind == 1) k = .3 + 1.6 * s; if (kind == 7) k = .32; if (kind == 4) k = .5;
  o = vec4(c * (ambient(.4) + sunCol * (.35 + s * 1.8)), clamp(a * k, 0., 1.));
}`;
const SKY_FS = SKY + `
in vec2 q; out vec4 o; uniform vec3 X, Y, Z; uniform float t, disc; uniform vec3 discCol;
float h31(vec3 p) { return fract(sin(dot(p, vec3(12.9898, 78.233, 37.719))) * 43758.5453); }
void main() {
  vec3 d = normalize(X * q.x + Y * q.y + Z), c = skyAt(d), r = normalize(cross(sun, vec3(0., 1., 0.))), u = cross(r, sun);
  if (night > 0.) { vec3 a = abs(d); vec3 f = a.x > a.y && a.x > a.z ? vec3(d.yz / d.x, sign(d.x)) : a.y > a.z ? vec3(d.xz / d.y, 2. * sign(d.y)) : vec3(d.xy / d.z, 3. * sign(d.z));
    vec2 g = f.xy * 95., i = floor(g), j = abs(fract(g) - .5); float s = h31(vec3(i, f.z)), z = .1 + .28 * h31(vec3(i, f.z + 9.));
    if (s > .986 && max(j.x, j.y) < z) c += mix(vec3(1.1, 1.2, 1.7), vec3(1.7, 1.3, 1.), h31(vec3(i, 4.))) * night * smoothstep(.02, .3, d.y) * (.55 + .45 * sin(t * (.6 + s * 90. - 88.) + s * 900.)); }
  vec2 s = abs(vec2(dot(d, r), dot(d, u))); if (dot(d, sun) > 0. && max(s.x, s.y) < disc) c = discCol;
  o = vec4(c, 1.);
}`;
const FULL_VS = "out vec2 q; void main() { q = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2) * 2. - 1.; gl_Position = vec4(q, .99999, 1.); }";
const BONES_VS = "layout(location=0) in vec3 p; layout(location=1) in vec2 uv; layout(location=2) in vec2 bt; uniform vec4 B[156]; uniform mat4 model, vp; out vec2 u; void main() { int i = int(bt.x + .5) * 3; vec4 q = vec4(p, 1.); u = uv; gl_Position = vp * model * vec4(dot(B[i], q), dot(B[i+1], q), dot(B[i+2], q), 1.); }";

const BLADES = 13, AHEAD = 72, WOODS = 288;
const RINGS = [[AHEAD, 1], [288, 4], [672, 8], [1440, 32]];   // single blocks round your feet, and bigger and bigger ones out to the horizon

export class Land {
  constructor(stage, place, { small = false, light = place.light } = {}) {
    const gl = this.gl = stage.gl, t0 = performance.now();
    Object.assign(this, { stage, place, small, t: 0 });
    // ---- the ground
    const F = new Faces(1 << 18), rings = (place.rings || RINGS).map(([half, s], q, all) => {
      const inner = q ? all[q - 1][0] : 0;
      const n = half * 2 / s, H = new Float32Array((n + 2) * (n + 2));
      for (let j = -1; j <= n; j++) for (let i = -1; i <= n; i++) H[(j + 1) * (n + 2) + i + 1] = Math.round(place.height(-half + (i + .5) * s, -half + (j + .5) * s));
      return { half, inner, s, n, H, at: (i, j) => H[(j + 1) * (n + 2) + i + 1] };
    });
    this.near = rings[0];
    for (const g of rings) this.ring(F, g);
    this.grow(F);
    this.ground = F.send(gl);
    this.tufts();
    this.weather();
    // ---- what draws it
    this.faceP = program(gl, FACE_VS, FACE_FS);
    this.cloudP = program(gl, FACE_VS, CLOUD_FS);
    this.shadeP = program(gl, FACE_VS, "void main() {}");
    this.bonesP = program(gl, BONES_VS, "in vec2 u; uniform sampler2D tex; uniform float coat; void main() { if (texelFetch(tex, ivec2(floor(u)) + ivec2(int(coat) * 256, 0), 0).a < .5) discard; }");
    this.grassP = program(gl, GRASS_VS, GRASS_FS);
    this.airP = program(gl, AIR_VS, AIR_FS);
    this.skyP = program(gl, FULL_VS, SKY_FS);
    if (place.water) this.waterP = program(gl, WATER_VS, WATER_FS);
    this.sA = this.depth(2048); this.sB = this.depth(1024);
    this.relight(light);
    this.made = performance.now() - t0;
  }

  // height of the blocks here, and the same with the steps ironed out, for something walking over them
  top(x, z) { const g = this.near, i = clamp(Math.floor(x + g.half), 0, g.n - 1), j = clamp(Math.floor(z + g.half), 0, g.n - 1); return g.at(i, j); }
  soft(x, z) { const a = Math.floor(x - .5), b = Math.floor(z - .5), f = x - .5 - a, k = z - .5 - b; return lerp(lerp(this.top(a, b), this.top(a + 1, b), f), lerp(this.top(a, b + 1), this.top(a + 1, b + 1), f), k); }

  ring(F, g) {
    const { half, inner, s, n } = g, P = this.place;
    for (let j = 0; j < n; j++) for (let i = 0; i < n; i++) {
      const x = -half + i * s, z = -half + j * s;
      if (inner && x >= -inner && x < inner && z >= -inner && z < inner || z > (P.behind ?? 1e9)) continue;
      const y = g.at(i, j), e = g.at(i + 1, j), w = g.at(i - 1, j), u = g.at(i, j + 1), d = g.at(i, j - 1), r = hash(x, z, 3), steep = Math.max(Math.abs(e - w), Math.abs(u - d)) / (2 * s);
      if (P.water && Math.max(y, e, w, u, d) < P.water.level - 7) continue;                                   // too deep to see
      let col = rgb(P.top(x + s / 2, y, z + s / 2, steep, r));
      let ao = FLAT;
      if (s === 1) {
        const up = (a, b) => g.at(i + a, j + b) > y ? 1 : 0, k = (a, b) => 255 - Math.min(3, up(a, 0) + up(0, b) + up(a, b)) * 38;
        ao = [k(-1, -1), k(-1, 1), k(1, 1), k(1, -1)];
      }
      F.quad([[x, y, z], [x, y, z + s], [x + s, y, z + s], [x + s, y, z]], 2, col, 0, ao);
      for (const [f, a, b, h] of [[0, 1, 0, e], [1, -1, 0, w], [4, 0, 1, u], [5, 0, -1, d]]) {
        const ox = x + a * s, oz = z + b * s, hole = inner && ox >= -inner && ox < inner && oz >= -inner && oz < inner, rim = i + a < 0 || i + a >= n || j + b < 0 || j + b >= n;
        const to = hole || rim ? Math.min(h, y) - 5 : h;
        if (to >= y) continue;
        const X0 = f === 0 ? x + s : x, X1 = f === 1 ? x : x + s, Z0 = f === 4 ? z + s : z, Z1 = f === 5 ? z : z + s;
        const c = f === 0 ? [[X0, Z1], [X0, Z0]] : f === 1 ? [[X0, Z0], [X0, Z1]] : f === 4 ? [[X0, Z0], [X1, Z0]] : [[X1, Z0], [X0, Z0]];
        for (let k = y; k > to;) {
          const l = s === 1 ? k - 1 : to, q = rgb(P.side(x, k, z, y - k, col, hash(x + f, z + k * 7, 5))), lo = l <= to && s === 1 ? 185 : 225;
          F.quad([[c[0][0], k, c[0][1]], [c[0][0], l, c[0][1]], [c[1][0], l, c[1][1]], [c[1][0], k, c[1][1]]], f, q, 0, [k === y ? 255 : 215, lo, lo, k === y ? 255 : 215]);
          k = l;
        }
      }
    }
  }

  grow(F) {
    const P = this.place, tree = P.tree;
    if (tree) for (let j = -WOODS; j < Math.min(WOODS, P.behind ?? WOODS); j += 6) for (let i = -WOODS; i < WOODS; i += 6) {
      const x = i + Math.floor(hash(i, j, 21) * 5), z = j + Math.floor(hash(i, j, 22) * 5), near = Math.max(Math.abs(x), Math.abs(z)) < AHEAD - 6, y = Math.round(P.height(x + .5, z + .5));
      if (P.water && y <= P.water.level && !P.wet) continue;
      const kind = tree(x, z, y, hash(i, j, 23), hash(i, j, 24)); if (!kind) continue;
      if (near && Math.hypot(x, z) < 60) plant(F, x, this.top(x + .5, z + .5), z, kind, hash(x, z, 25)); else far(F, x + .5, y, z + .5, kind, hash(x, z, 25));
    }
    if (P.stand) P.stand(F, this);
  }

  tufts() {                                                  // thirteen blades each, thickest where you're standing
    const P = this.place, gl = this.gl, d = [], reach = this.small ? 40 : 54, most = this.small ? 4200 : 12000;
    if (P.grass) for (let j = -reach; j < reach; j++) for (let i = -reach; i < reach; i++) {
      const far = Math.hypot(i, j); if (far > reach || j > (P.behind ? 1 : reach)) continue;
      const y = this.top(i + .5, j + .5); if (P.water && y < P.water.level) continue;
      const g = P.grass(i, j, y, hash(i, j, 31)); if (!g) continue;
      const n = Math.max(1, Math.round((g.n || 1) * (far < 12 ? 2 : 1) * (this.small ? .7 : 1)));
      for (let k = 0; k < n; k++) { const c = rgb(g.col); d.push([far, i + hash(i, j, 40 + k), y, j + hash(i, j, 50 + k), hash(i, j, 60 + k), (c >> 16) / 255, (c >> 8 & 255) / 255, (c & 255) / 255, (g.h || 1) * (.75 + hash(i, j, 70 + k) * .5)]); }
    }
    d.sort((a, b) => a[0] - b[0]); if (d.length > most) d.length = most;
    this.blades = d.length;
    const B = []; for (let i = 0; i < BLADES; i++) for (const [x, y] of [[-1, 0], [1, 0], [1, 1], [-1, 0], [1, 1], [-1, 1]]) B.push(i, x, y);
    this.grassV = gl.createVertexArray(); gl.bindVertexArray(this.grassV);
    buffer(gl, gl.ARRAY_BUFFER, new Float32Array(B)); gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 3, gl.FLOAT, false, 12, 0);
    buffer(gl, gl.ARRAY_BUFFER, new Float32Array(d.flatMap(q => q.slice(1)))); for (const l of [1, 2]) { gl.enableVertexAttribArray(l); gl.vertexAttribPointer(l, 4, gl.FLOAT, false, 32, l * 16 - 16); gl.vertexAttribDivisor(l, 1); }
    gl.bindVertexArray(null);
  }

  weather() {                                                // clouds twelve blocks to a square, and a map of them for their shadows
    const gl = this.gl, C = this.place.clouds || { cover: 0 }, N = 64, on = new Uint8Array(N * N), F = new Faces(1 << 14);
    const g = (n, s) => (x, z) => { const i = Math.floor(x * n / N), j = Math.floor(z * n / N), f = x * n / N - i, k = z * n / N - j, q = (a, b) => hash((a + n) % n, (b + n) % n, s), u = f * f * (3 - 2 * f), v = k * k * (3 - 2 * k); return lerp(lerp(q(i, j), q(i + 1, j), u), lerp(q(i, j + 1), q(i + 1, j + 1), u), v); };
    const a = g(8, 5), b = g(16, 6), c = g(32, 7), at = (x, z) => on[((z % N + N) % N) * N + (x % N + N) % N];
    for (let z = 0; z < N; z++) for (let x = 0; x < N; x++) on[z * N + x] = a(x, z) * .5 + b(x, z) * .3 + c(x, z) * .2 > 1 - C.cover ? 255 : 0;
    for (let z = 0; z < N; z++) for (let x = 0; x < N; x++) if (at(x, z)) F.box(x * 12, 0, z * 12, x * 12 + 12, C.thick || 5, z * 12 + 12, 0xffffff, 0, 12 | (at(x + 1, z) ? 0 : 1) | (at(x - 1, z) ? 0 : 2) | (at(x, z + 1) ? 0 : 16) | (at(x, z - 1) ? 0 : 32));
    this.cloudV = F.n ? F.send(gl) : null;
    this.cover = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, this.cover); gl.pixelStorei(gl.UNPACK_ALIGNMENT, 1);
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.R8, N, N, 0, gl.RED, gl.UNSIGNED_BYTE, on); gl.pixelStorei(gl.UNPACK_ALIGNMENT, 4);
    for (const [k, v] of [[gl.TEXTURE_MIN_FILTER, gl.LINEAR], [gl.TEXTURE_MAG_FILTER, gl.LINEAR], [gl.TEXTURE_WRAP_S, gl.REPEAT], [gl.TEXTURE_WRAP_T, gl.REPEAT]]) gl.texParameteri(gl.TEXTURE_2D, k, v);
  }

  depth(n) {
    const gl = this.gl, t = gl.createTexture(), f = gl.createFramebuffer();
    gl.bindTexture(gl.TEXTURE_2D, t); gl.texImage2D(gl.TEXTURE_2D, 0, gl.DEPTH_COMPONENT24, n, n, 0, gl.DEPTH_COMPONENT, gl.UNSIGNED_INT, null);
    for (const [k, v] of [[gl.TEXTURE_MIN_FILTER, gl.LINEAR], [gl.TEXTURE_MAG_FILTER, gl.LINEAR], [gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE], [gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE], [gl.TEXTURE_COMPARE_MODE, gl.COMPARE_REF_TO_TEXTURE], [gl.TEXTURE_COMPARE_FUNC, gl.LEQUAL]]) gl.texParameteri(gl.TEXTURE_2D, k, v);
    gl.bindFramebuffer(gl.FRAMEBUFFER, f); gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.DEPTH_ATTACHMENT, gl.TEXTURE_2D, t, 0); gl.drawBuffers([gl.NONE]); gl.readBuffer(gl.NONE);
    gl.bindFramebuffer(gl.FRAMEBUFFER, null);
    return { t, f, n, m: M.id() };
  }
  from(at, rx, ry, deep) { const s = this.light.sun, v = M.look(add(at, s, deep), at); return M.mul(new Float32Array([1 / rx, 0, 0, 0, 0, 1 / ry, 0, 0, 0, 0, -1 / deep, 0, 0, 0, -1, 1]), v); }

  // the sun moves, so the shadows of everything that stands still are drawn again, once
  relight(light) {
    const gl = this.gl, s = this.sA, c = this.place.centre || [0, 0, 0];
    this.light = light;
    s.m = this.from(c, 62, 62 * Math.max(.25, light.sun[1]) + 20, 150);
    gl.bindFramebuffer(gl.FRAMEBUFFER, s.f); gl.viewport(0, 0, s.n, s.n); gl.clear(gl.DEPTH_BUFFER_BIT); gl.enable(gl.DEPTH_TEST); gl.disable(gl.BLEND);
    gl.enable(gl.POLYGON_OFFSET_FILL); gl.polygonOffset(2, 4);
    const { p, u } = this.shadeP; gl.useProgram(p); gl.uniformMatrix4fv(u.vp, false, s.m); gl.uniformMatrix4fv(u.m, false, M.id()); gl.uniform1f(u.t, 0); gl.uniform1f(u.wind, 0);
    gl.bindVertexArray(this.ground.vao); gl.drawElements(gl.TRIANGLES, this.ground.n, gl.UNSIGNED_INT, 0);
    gl.disable(gl.POLYGON_OFFSET_FILL); gl.bindVertexArray(null); gl.bindFramebuffer(gl.FRAMEBUFFER, null);
  }

  use(pr, cam) {
    const gl = this.gl, { p, u } = pr, L = this.light, P = this.place, C = P.clouds || {}, set = (n, f, ...v) => u[n] && gl[f](u[n], ...v);
    gl.useProgram(p); this.stage.light(u, L);
    gl.uniformMatrix4fv(u.vp, false, cam.vp); set("eye", "uniform3fv", cam.eye); set("night", "uniform1f", L.night || 0); set("haze", "uniform2fv", L.haze || [620, 1.35]); set("mist", "uniform4fv", L.mist || [0, 0, 1, 80]); set("lit", "uniform1f", L.lit ?? 1); set("dye", "uniform3fv", L.dye || [1, 1, 1]); set("t", "uniform1f", this.t);
    set("wind", "uniform1f", P.wind ?? 1); set("under", "uniform4fv", this.under || [0, -999, 0, .001]); set("sky_", "uniform4f", this.t * 1.6 % 768, this.t * .5 % 768, C.y || 110, C.shadow ?? .5);
    if (u.m) gl.uniformMatrix4fv(u.m, false, M.id());
    if (u.shA) { [[this.sA.t, "shA"], [this.sB.t, "shB"], [this.cover, "cover"]].forEach(([t, n], i) => { gl.activeTexture(gl.TEXTURE2 + i); gl.bindTexture(gl.TEXTURE_2D, t); set(n, "uniform1i", 2 + i); }); gl.activeTexture(gl.TEXTURE0); set("mA", "uniformMatrix4fv", false, this.sA.m); set("mB", "uniformMatrix4fv", false, this.sB.m); }
    return u;
  }

  // who: [{ d, model, at, size, coat, wear, cloth }], things: [{ mesh, model }], held up close and lit by the same sun
  draw(cam, who = [], things = [], look = {}) {
    const gl = this.gl, st = this.stage, L = this.light, P = this.place, a = who[0];
    { // the dragon's own shadow, every time it breathes
      const s = this.sB; gl.bindFramebuffer(gl.FRAMEBUFFER, s.f); gl.viewport(0, 0, s.n, s.n); gl.clear(gl.DEPTH_BUFFER_BIT); gl.enable(gl.DEPTH_TEST); gl.disable(gl.BLEND);
      if (a) {
        const r = 6.5 * (a.size || 1); s.m = this.from(add(a.at, [0, 1.2, 0]), r, r, 60); gl.useProgram(this.bonesP.p); gl.enable(gl.POLYGON_OFFSET_FILL); gl.polygonOffset(2, 4);
        for (const b of who) { const u = this.bonesP.u; gl.uniform4fv(u.B, b.d.pack); gl.uniformMatrix4fv(u.model, false, b.model); gl.uniformMatrix4fv(u.vp, false, s.m); gl.uniform1f(u.coat, b.coat || 0); gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, b.d.tex); gl.uniform1i(u.tex, 0); gl.bindVertexArray(b.d.vao); gl.drawElements(gl.TRIANGLES, b.d.count, gl.UNSIGNED_SHORT, 0); }
        gl.disable(gl.POLYGON_OFFSET_FILL);
        this.under = [...a.at, 2.6 * (a.size || 1)];
      } else this.under = null;
    }
    st.begin();
    let u = this.use(this.faceP, cam); gl.uniform1f(u.own, 0);
    gl.bindVertexArray(this.ground.vao); gl.drawElements(gl.TRIANGLES, this.ground.n, gl.UNSIGNED_INT, 0);
    if (things.length) { gl.uniform1f(u.own, 1); for (const h of things) { gl.uniformMatrix4fv(u.m, false, h.model); gl.bindVertexArray(h.mesh.vao); gl.drawElements(gl.TRIANGLES, h.mesh.n, gl.UNSIGNED_INT, 0); } }
    if (this.blades) { u = this.use(this.grassP, cam); gl.uniform1f(u.tall, P.tall || 1); gl.bindVertexArray(this.grassV); gl.drawArraysInstanced(gl.TRIANGLES, 0, BLADES * 6, this.blades); }
    for (const b of who) st.draw(b.d, b.model, cam, L, { coat: b.coat, wear: b.wear, cloth: b.cloth, shine: L.shine ?? 1.8 });
    // sky behind all that
    const V = cam.view, h = 1 / cam.proj[5], w = 1 / cam.proj[0], sx = cam.proj[8] * w, sy = cam.proj[9] * h;
    u = this.use(this.skyP, cam); gl.depthFunc(gl.LEQUAL);
    gl.uniform3f(u.X, V[0] * w, V[4] * w, V[8] * w); gl.uniform3f(u.Y, V[1] * h, V[5] * h, V[9] * h); gl.uniform3f(u.Z, -V[2] + V[0] * sx + V[1] * sy, -V[6] + V[4] * sx + V[5] * sy, -V[10] + V[8] * sx + V[9] * sy);
    gl.uniform1f(u.disc, L.disc ?? .03); gl.uniform3fv(u.discCol, L.discCol || L.sunCol.map(v => v * 3.2)); gl.bindVertexArray(st.empty); gl.drawArrays(gl.TRIANGLES, 0, 3); gl.depthFunc(gl.LESS);
    gl.enable(gl.BLEND); gl.blendFunc(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA);
    if (P.water) { u = this.use(this.waterP, cam); gl.uniform1f(u.level, P.water.level - .12); gl.uniform3fv(u.deep, hex(P.water.col)); gl.uniform1f(u.calm, P.water.calm || 16); gl.drawArrays(gl.TRIANGLES, 0, 6); }
    if (this.cloudV) {
      const C = P.clouds; u = this.use(this.cloudP, cam); gl.uniform1f(u.wind, 0); gl.uniform3fv(u.white, hex(L.cloud || "#ffffff").map(v => v * 1.15)); gl.uniform3fv(u.shadeCol, hex(L.cloudShade || "#b8c4dc")); gl.uniform1f(u.solid, C.solid || .88); gl.bindVertexArray(this.cloudV.vao);
      const ox = this.t * 1.6 % 768, oz = this.t * .5 % 768, each = f => { for (let i = -2; i < 2; i++) for (let j = -2; j < 2; j++) { const x = ox + i * 768, z = oz + j * 768; if (Math.hypot(x + 384 - cam.eye[0], z + 384 - cam.eye[2]) > 1700) continue; const m = M.id(); m[12] = x; m[13] = C.y || 110; m[14] = z; gl.uniformMatrix4fv(u.m, false, m); f(); } }, go = () => gl.drawElements(gl.TRIANGLES, this.cloudV.n, gl.UNSIGNED_INT, 0);
      gl.colorMask(false, false, false, false); each(go); gl.colorMask(true, true, true, true); gl.depthMask(false); gl.depthFunc(gl.LEQUAL); each(go); gl.depthFunc(gl.LESS);
    }
    gl.depthMask(false);
    for (const A of L.air || P.air || []) {
      u = this.use(this.airP, cam); gl.uniform1i(u.kind, A.kind); gl.uniform3fv(u.X, [V[0], V[4], V[8]]); gl.uniform3fv(u.Y, [V[1], V[5], V[9]]); gl.uniform3fv(u.box, A.box || [34, 16, 34]); gl.uniform3fv(u.drift, A.drift || [.5, 0, .2]); gl.uniform1f(u.size, A.size); gl.uniform3fv(u.tint, hex(A.col)); gl.uniform3fv(u.tint2, hex(A.col2 || A.col));
      gl.blendFunc(gl.SRC_ALPHA, A.kind === 5 || A.kind === 6 ? gl.ONE : gl.ONE_MINUS_SRC_ALPHA); gl.bindVertexArray(st.empty); gl.drawArraysInstanced(gl.TRIANGLES, 0, 6, Math.round(A.n * (this.small ? .5 : 1)));
    }
    gl.depthMask(true); gl.disable(gl.BLEND); gl.bindVertexArray(null);
    st.end({ bloom: L.bloom ?? .6, dark: .34, white: 0, ...look });
  }
}

// a light: where the sun is, what colour, five colours of sky from below the ground to straight up
export const light = (sun, sunCol, glow, sky, more = {}) => ({ sun: norm(sun), sunCol: hex(sunCol).map(v => v * 1.25), glow: hex(glow), sky: sky.map(hex), fog: [90, 1400], lit: 1, ...more });

// small things that grow, built out of sixteenths of a block
export const small = {
  flower(F, x, y, z, col, mid, h = .5) { const s = 1 / 16; F.stalk(x - s * .5, y, z - s * .5, x + s * .5, y + h, z + s * .5, "#4f8a35", 0, 180); F.stalk(x - 2 * s, y + h, z - 2 * s, x + 2 * s, y + h + s, z + 2 * s, col, 190, 210); F.stalk(x - s, y + h + s, z - s, x + s, y + h + 2 * s, z + s, mid, 210, 215); },
  mushroom(F, x, y, z, col, k = 1) { const s = k / 16; F.box(x - s, y, z - s, x + s, y + 4 * s, z + s, 0xe6dcc8); F.box(x - 3 * s, y + 4 * s, z - 3 * s, x + 3 * s, y + 6.5 * s, z + 3 * s, rgb(col)); F.box(x - 2 * s, y + 6.5 * s, z - 2 * s, x + 2 * s, y + 7.5 * s, z + 2 * s, shade(col, 1.12)); },
  bush(F, x, y, z, r) { const s = 1 / 16, c = 0x7a5c36; for (let i = 0; i < 7; i++) { const a = r * 9 + i * 2.4, k = 2 + (i % 3) * 2, h = .3 + (i % 4) * .13; F.stalk(x + Math.cos(a) * k * s - s * .6, y, z + Math.sin(a) * k * s - s * .6, x + Math.cos(a) * k * s + s * .6, y + h, z + Math.sin(a) * k * s + s * .6, shade(c, .8 + (i % 3) * .15), 0, 90); } },
  cactus(F, x, y, z, h) { const s = 1 / 16; for (let i = 0; i < h; i++) { F.box(x + s, y + i, z + s, x + 1 - s, y + i + 1, z + 1 - s, shade(0x5b8c3c, i % 2 ? 1 : .95), 0, i === h - 1 ? 55 : 51, i ? null : [170, 255]); for (const [a, b] of [[.2, .3], [.7, .65], [.45, .85]]) { F.box(x + a, y + i + b, z + 1 - s, x + a + s, y + i + b + s, z + 1, 0xe6e2c0, 0); F.box(x + 1 - s, y + i + b, z + a, x + 1, y + i + b + s, z + a + s, 0xe6e2c0, 0); } } },
  reeds(F, x, y, z, r, col = "#7f9a4a") { const s = 1 / 16; for (let i = 0; i < 5; i++) { const a = hash(i, r * 99, 1) * .8, b = hash(i, r * 99, 2) * .8, h = .9 + hash(i, r * 99, 3) * 1.1; F.stalk(x + a, y, z + b, x + a + 1.4 * s, y + h, z + b + 1.4 * s, shade(col, .8 + i * .08), 0, 160); if (i % 2) F.stalk(x + a - s * .8, y + h - .28, z + b - s * .8, x + a + 2.2 * s, y + h, z + b + 2.2 * s, "#6b4a2c", 140, 165); } },
  pad(F, x, y, z, col) { const s = 1 / 16; F.box(x, y, z, x + 13 * s, y + s, z + 14 * s, rgb(col)); },
  rock(F, x, y, z, w, h, d, col) { F.box(x, y - 1, z, x + w, y + h, z + d, rgb(col), 0, 63, [170, 255]); }
};
