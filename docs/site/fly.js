// First light, above the clouds, and a dragon you can steer. The flight model is FlightPhysics.java from the mod, tick for tick.
import { Stage, Dragon, loadDragon, loadImage, texture, program, buffer, attrs, camera, whileSeen, M, SKY, hex, rad, clamp, lerp, wrap, norm, add, sub, dot, cross } from "./engine.js";

const DAWN = { sun: norm([-.28, .115, -1]), sunCol: hex("#ffc27a").map(v => v * 1.35), glow: hex("#ff9050").map(v => v * 1.1),
  sky: ["#5a4a78", "#ff9a76", "#ffb98a", "#c98fb4", "#26428f"].map(hex), fog: [150, 560], lit: 1.05 };

const N = 96, CELL = 7, SPAN = N * CELL;                 // a field of cloud that repeats, bigger than you can see across
const heights = (() => {
  const grid = (n, seed) => { let s = seed; const g = []; for (let i = 0; i < n * n; i++) { s = (s * 16807) % 2147483647; g.push(s / 2147483647); } return g; };
  const at = (g, n, x, y) => { const i = Math.floor(x), j = Math.floor(y), f = x - i, k = y - j, sm = t => t * t * (3 - 2 * t), q = (a, b) => g[((a % n) + n) % n + (((b % n) + n) % n) * n]; return lerp(lerp(q(i, j), q(i + 1, j), sm(f)), lerp(q(i, j + 1), q(i + 1, j + 1), sm(f)), sm(k)); };
  const a = grid(6, 77), b = grid(12, 5), c = grid(24, 991), out = new Float32Array(N * N);
  for (let z = 0; z < N; z++) for (let x = 0; x < N; x++) {
    const v = at(a, 6, x / 16, z / 16) * .55 + at(b, 12, x / 8, z / 8) * .3 + at(c, 24, x / 4, z / 4) * .15;
    out[x + z * N] = Math.round(clamp((v - .36) * 2.4, 0, 1) ** 1.9 * 12) * 3.5;
  }
  return out;
})();
const cloudAt = (x, z) => heights[((Math.floor(x / CELL) % N) + N) % N + (((Math.floor(z / CELL) % N) + N) % N) * N];

const BOX = (() => {                                     // a cube, with its faces' normals
  const v = [], f = [[[1, 0, 0], [0, 1, 0], [0, 0, 1]], [[-1, 0, 0], [0, 0, 1], [0, 1, 0]], [[0, 1, 0], [0, 0, 1], [1, 0, 0]], [[0, -1, 0], [1, 0, 0], [0, 0, 1]], [[0, 0, 1], [1, 0, 0], [0, 1, 0]], [[0, 0, -1], [0, 1, 0], [1, 0, 0]]];
  for (const [n, a, b] of f) for (const [i, j] of [[0, 0], [1, 0], [1, 1], [0, 0], [1, 1], [0, 1]]) v.push(...n.map((q, k) => (q > 0 ? 1 : 0) + a[k] * i + b[k] * j), ...n);
  return new Float32Array(v);
})();

export async function start(canvas, base, ui) {
  const small = Math.min(innerWidth, innerHeight) < 600, stage = new Stage(canvas, { dpr: small ? 1.5 : 1.6 }), gl = stage.gl;
  const [dragon, riderMesh, riderImg] = await Promise.all([loadDragon(gl, "nightglide", base), fetch(base + "rider.json").then(r => r.json()), loadImage(base + "rider.png")]);

  // the person in the saddle
  const rider = { vao: gl.createVertexArray(), n: riderMesh.length / 5 / 4 * 6, tex: texture(gl, riderImg) };
  gl.bindVertexArray(rider.vao);
  buffer(gl, gl.ARRAY_BUFFER, new Float32Array(riderMesh)); attrs(gl, 20, [[0, 3, 0], [1, 2, 12]]);
  const ix = []; for (let i = 0; i < riderMesh.length / 5; i += 4) ix.push(i, i + 1, i + 2, i, i + 2, i + 3);
  buffer(gl, gl.ELEMENT_ARRAY_BUFFER, new Uint16Array(ix));
  const riderP = program(gl, "layout(location=0) in vec3 p; layout(location=1) in vec2 uv; uniform mat4 m, vp; out vec3 w; out vec2 t; void main() { vec4 a = m * vec4(p, 1.); w = a.xyz; t = uv; gl_Position = vp * a; }",
    SKY + "in vec3 w; in vec2 t; out vec4 o; uniform sampler2D tex; uniform vec3 eye; void main() { vec4 c = texelFetch(tex, ivec2(t), 0); if (c.a < .5) discard; vec3 n = normalize(cross(dFdx(w), dFdy(w))), v = normalize(eye - w); if (dot(n, v) < 0.) n = -n; vec3 g = pow(c.rgb, vec3(2.2)); o = vec4(g * (mix(sky0, sky3, n.y * .5 + .5) + .1 + sunCol * max(dot(n, sun), 0.) * 2.1) + sunCol * g * pow(1. - max(dot(n, v), 0.), 3.), 1.); }");

  // sky
  const skyP = program(gl, "out vec2 q; void main() { q = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2) * 2. - 1.; gl_Position = vec4(q, .99999, 1.); }",
    SKY + "in vec2 q; out vec4 o; uniform vec3 X, Y, Z; void main() { vec3 d = normalize(X * q.x + Y * q.y + Z); vec3 c = skyAt(d); vec3 r = normalize(cross(sun, vec3(0., 1., 0.))), u = cross(r, sun); vec2 s = abs(vec2(dot(d, r), dot(d, u))); if (dot(d, sun) > 0. && max(s.x, s.y) < .021) c = vec3(5., 3.9, 2.5); o = vec4(c, 1.); }");

  // clouds
  const box = buffer(gl, gl.ARRAY_BUFFER, BOX), cloudV = gl.createVertexArray();
  gl.bindVertexArray(cloudV);
  attrs(gl, 24, [[0, 3, 0], [1, 3, 12]]);
  const cd = [];
  for (let z = 0; z < N; z++) for (let x = 0; x < N; x++) if (heights[x + z * N] > 0) cd.push(x * CELL, z * CELL, heights[x + z * N]);
  const clouds = cd.length / 3;
  buffer(gl, gl.ARRAY_BUFFER, new Float32Array(cd)); attrs(gl, 12, [[2, 3, 0]], 1);
  const cloudP = program(gl, `
    layout(location=0) in vec3 p; layout(location=1) in vec3 n; layout(location=2) in vec3 c; uniform mat4 vp; uniform vec3 eye; uniform float t; out vec3 w; flat out vec3 nn; flat out float seed; out float top;
    void main() { vec2 a = c.xy - vec2(t * 1.5, 0.); a = eye.xz + mod(a - eye.xz + ${SPAN / 2}., ${SPAN}.) - ${SPAN / 2}.; float base = -26. + mod(c.x * 3. + c.y * 5., 7.) ;
      w = vec3(a.x + p.x * ${CELL}., mix(base, c.z, p.y), a.y + p.z * ${CELL}.); nn = n; top = c.z; seed = fract(sin(dot(c.xy, vec2(12.9, 78.2))) * 43758.5); gl_Position = vp * vec4(w, 1.); }`,
    SKY + `in vec3 w; flat in vec3 nn; flat in float seed; in float top; out vec4 o; uniform vec3 eye; uniform vec2 fog;
    void main() { vec3 v = normalize(w - eye); float d = dot(nn, sun), deep = clamp((w.y + 26.) / 62., 0., 1.);
      vec3 shade = mix(vec3(.055, .045, .19), vec3(.36, .25, .50), deep * deep * .6 + deep * .4), lit = vec3(1.55, .80, .50);
      vec3 c = shade * (.72 + .30 * max(nn.y, 0.)) + lit * (max(d, 0.) + max(nn.y, 0.) * .20) * (.9 + .25 * seed) * smoothstep(-.1, .5, deep + .1);
      c += sunCol * (pow(max(dot(v, sun), 0.), 5.) * .30 + pow(max(dot(v, sun), 0.), 40.) * .5) * deep * (1. - .5 * max(nn.y, 0.));                        // light coming through towards you
      c *= .95 + .07 * seed; float under = smoothstep(9., 0., top - w.y) * .12; c += under;
      float far = length(w.xz - eye.xz); vec3 hz = skyAt(normalize(vec3(v.x, max(v.y, -.02), v.z)));
      o = vec4(mix(c, hz, smoothstep(fog.x * .55, ${SPAN / 2 - 6}., far)), 1.); }`);

  // loose bits of cloud
  const MAX = small ? 160 : 320, bits = Array.from({ length: MAX }, () => ({ life: 0 })), bd = new Float32Array(MAX * 5), bitV = gl.createVertexArray();
  gl.bindVertexArray(bitV);
  gl.bindBuffer(gl.ARRAY_BUFFER, box); attrs(gl, 24, [[0, 3, 0], [1, 3, 12]]);
  const bitB = buffer(gl, gl.ARRAY_BUFFER, bd, gl.DYNAMIC_DRAW); attrs(gl, 20, [[2, 4, 0], [3, 1, 16]], 1);
  const bitP = program(gl, "layout(location=0) in vec3 p; layout(location=1) in vec3 n; layout(location=2) in vec4 c; layout(location=3) in float glow; uniform mat4 vp; flat out vec3 nn; flat out float g; void main() { nn = n; g = glow; gl_Position = vp * vec4(c.xyz + (p - .5) * c.w, 1.); }",
    SKY + "flat in vec3 nn; flat in float g; out vec4 o; void main() { o = vec4(mix(vec3(.74, .62, .82) + sunCol * max(dot(nn, sun), 0.) * .9, vec3(.6, .95, 2.4), g), 1.); }");
  let next = 0;
  const puff = (p, v, size, life, glow = 0) => { Object.assign(bits[next = (next + 1) % MAX], { p: [...p], v, size, life, all: life, glow }); };

  // everybody else who's up this early
  const COL = ["#7fa8ff", "#ff7a3a", "#3fd6c8", "#cff4ff", "#f2e46b", "#9bd25a", "#f0c274", "#6d8f3c", "#ffb0c8"].map(hex), F = small ? 46 : 110, fd = [];
  for (let i = 0; i < F; i++) { const row = Math.floor(i / 2), side = i % 2 ? 1 : -1, r = Math.sin(i * 91.7) * 43758.5, q = r - Math.floor(r); fd.push(side * (row * 3.4 + q * 5), Math.sin(i * 2.3) * 9 + q * 6, row * 3.1 + q * 9, q * 6.28, 1.5 + q * 2.4, ...COL[i % 9]); }
  const flockV = gl.createVertexArray();
  gl.bindVertexArray(flockV);
  // body, tail, and two wings of two panels each; last number: how far out along the wing
  const B = [], tri = (a, b, c, k) => { for (const q of [a, b, c]) B.push(...q, k[0], 0) && (B[B.length - 1] = Math.abs(q[0])); };
  tri([0, .1, -1.3], [.16, 0, .4], [-.16, 0, .4], [0]); tri([.16, 0, .3], [-.16, 0, .3], [0, 0, 1.9], [0]); tri([.3, 0, 2.1], [-.3, 0, 2.1], [0, 0, 1.5], [0]);
  for (const s of [1, -1]) { tri([0, 0, -.45], [s * 1.1, 0, -.6], [0, 0, .55], [1]); tri([s * 1.1, 0, -.6], [s * .9, 0, .5], [0, 0, .55], [1]); tri([s * 1.1, 0, -.6], [s * 2.6, 0, .1], [s * .9, 0, .5], [1]); tri([s * 1.1, 0, -.6], [s * 2.2, 0, -.5], [s * 2.6, 0, .1], [1]); }
  buffer(gl, gl.ARRAY_BUFFER, new Float32Array(B)); attrs(gl, 20, [[0, 3, 0], [1, 2, 12]]);
  buffer(gl, gl.ARRAY_BUFFER, new Float32Array(fd)); attrs(gl, 32, [[2, 4, 0], [3, 4, 16]], 1);
  const flockP = program(gl, "layout(location=0) in vec3 p; layout(location=1) in vec2 k; layout(location=2) in vec4 a; layout(location=3) in vec4 b; uniform mat4 vp; uniform vec3 at; uniform vec2 dir; uniform float t; out vec3 w; flat out vec3 c; out float web; void main() { vec3 q = p; float f = sin(t * (7.5 - b.x) + a.w) * .75 + .15; q.y += k.y * f * (.55 + k.y * .16); q.x *= 1. - abs(f) * .16; q *= b.x; q += a.xyz; q.y += sin(t * .7 + a.w) * 1.2; q = vec3(q.x * dir.y - q.z * dir.x, q.y, q.x * dir.x + q.z * dir.y); w = q + at; c = b.yzw; web = k.x; gl_Position = vp * vec4(w, 1.); }",
    SKY + "in vec3 w; flat in vec3 c; in float web; out vec4 o; uniform vec3 eye; void main() { vec3 n = normalize(cross(dFdx(w), dFdy(w))), v = normalize(w - eye); if (dot(n, v) > 0.) n = -n; float d = dot(n, sun); vec3 g = c * (.22 + sunCol * max(d, 0.)) + web * c * sunCol * max(-d, 0.) * 1.3; o = vec4(mix(g, skyAt(v), smoothstep(90., 620., length(w - eye))), 1.); }");
  gl.bindVertexArray(null);

  // ---------------------------------------------------------------- flying
  const f = { p: [0, 44, 0], v: [0, 0, -.95], yaw: 180, pitch: 0, yawVel: 0, pitchVel: 0, speed: .95, mom: 0, bank: 0, flow: 0, stamina: 1, roll: 0, rollDir: 1, surge: 0, kick: 0, dist: 9 };
  let prev = { ...f, p: [...f.p] }, left = 0, mine = false, blend = 0, flap = 0, t = 0, white = 0, cam = null, idle = 0, flapAt = 0;
  const keys = new Set(), aim = { x: 0, y: 0 }, look = { yaw: 180, pitch: 0 };
  const flockAt = [-70, 74, -230];

  function tick() {
    prev = { ...f, p: [...f.p] };
    const k = c => keys.has(c) ? 1 : 0;
    let strafe = 0, forward = 0, jump = false, descend = false, sprint = false;
    if (mine) {
      strafe = (k("KeyA") || k("ArrowLeft")) - (k("KeyD") || k("ArrowRight"));
      forward = (k("KeyW") || k("ArrowUp")) - (k("KeyS") || k("ArrowDown"));
      jump = !!k("Space"); descend = !!(k("ShiftLeft") || k("ShiftRight")) || aim.dive; sprint = !!(k("ControlLeft") || k("KeyE")) || aim.boost;
      look.yaw += aim.x * Math.abs(aim.x) * 6.2; look.pitch = lerp(look.pitch, aim.y * 58, .2);
      look.yaw += (k("ArrowRight") - k("ArrowLeft")) * 3.4;     // no mouse: the arrows do the looking as well
    } else {                                             // left alone it wanders, and can't resist a long swoop
      const s = t * .16; look.yaw = 176 + Math.sin(s) * 24 + Math.sin(s * 2.3) * 11;
      look.pitch = clamp(Math.sin(s * 1.9 + 1) * 17 + (Math.max(12, cloudAt(f.p[0], f.p[2])) + 22 - f.p[1]) * -.9, -26, 24);
    }
    const s0 = f.speed, hover = mine && forward < 0 && s0 < .45, brake = mine && forward < 0 && !hover;
    let ty = look.yaw - (hover ? 0 : strafe * 28), tp = clamp(look.pitch, -70, 80);
    if (jump) tp = Math.min(tp, hover ? 0 : -32);
    if (descend) tp = Math.max(tp, hover ? 0 : 48);
    const floor = Math.max(cloudAt(f.p[0], f.p[2]), -6), gap = f.p[1] - floor;
    if (gap < 2 && tp > 0 && s0 > .6) tp *= Math.max(0, gap / 2);
    const fast = clamp(s0 / 2.4, 0, 1), agility = 1.2;
    let kk = Math.min(.2, lerp(.12, .045, fast) * agility), keep = (1 - Math.sqrt(kk)) ** 2, turn = lerp(11, 5.5, fast) * agility;
    f.yawVel = clamp(f.yawVel * keep + wrap(ty - f.yaw) * kk, -turn, turn);
    f.pitchVel = clamp(f.pitchVel * keep + (tp - f.pitch) * kk, -7, 7);
    f.yaw += f.yawVel; f.pitch = clamp(f.pitch + f.pitchVel, -75, 85);
    const cy = f.yaw * rad, cp = f.pitch * rad, fwd = [-Math.sin(cy) * Math.cos(cp), -Math.sin(cp), Math.cos(cy) * Math.cos(cp)], down = -fwd[1];
    const cruise = .95 * 1.15 * (1 + .3 * f.flow);
    let target = hover ? 0 : brake ? .35 : forward > 0 ? cruise * 1.4 : cruise;
    const boost = sprint && f.stamina > .02 && !hover && !brake;
    if (boost) { target += .85; f.stamina -= .0055; } else f.stamina = Math.min(1, f.stamina + .0035);
    if (f.surge > 0) { f.surge--; target += 1.1; }
    f.mom = clamp(f.mom + down * (down > 0 ? .05 : .035), -.45, 1.7);
    if (Math.abs(down) < .25) f.mom *= .985;
    if (hover || brake) f.mom *= .9;
    target = Math.max(0, target + (hover ? 0 : f.mom));
    f.speed = clamp(f.speed + (target - f.speed) * (target > f.speed ? .07 : brake ? .12 : .035), 0, 3.4);
    const want = hover ? [0, jump ? .32 : descend ? -.32 : 0, 0] : fwd.map(v => v * f.speed);
    if (jump && !hover) want[1] += .12;
    f.v = f.v.map((v, i) => v + (want[i] - v) * (hover ? .2 : .3));
    f.p = add(f.p, f.v);
    // touch the clouds and you skip off them, throwing spray
    const top = Math.max(cloudAt(f.p[0], f.p[2]), -6), g2 = f.p[1] - top;
    if (g2 < -3) { f.p[1] += (-3 - g2) * .25; f.v[1] = Math.max(f.v[1], .18); if (mine && look.pitch > 0) look.pitch *= .6; }
    white = lerp(white, clamp((-1.2 - g2) / 9, 0, .5), .25);
    if (g2 < 4.5 && f.speed > .5) { f.flow = Math.min(1, f.flow + .006); for (let i = 0; i < 3; i++) puff([f.p[0] + (Math.random() - .5) * 6, Math.max(top, f.p[1] - 2) + Math.random(), f.p[2] + (Math.random() - .5) * 6], [f.v[0] * .35 + (Math.random() - .5) * .3, .12 + Math.random() * .3, f.v[2] * .35 + (Math.random() - .5) * .3], .5 + Math.random() * 1.1, 26); }
    else f.flow = Math.max(0, f.flow - .0015);
    f.bank = lerp(f.bank, clamp(f.yawVel * 9 - strafe * 8, -62, 62), .16);
    if (f.roll > 0) f.roll--;
    f.kick *= .9;
    f.dist = lerp(f.dist, 8.2 + f.speed * 1.7, .08);
    if (f.speed > 1.3 || Math.abs(f.yawVel) > 4) for (const s of [1, -1]) {
      const r = (f.bank + (f.roll ? f.roll / 14 * 360 * f.rollDir : 0)) * rad, side = [Math.cos(cy) * s * 4.4 * Math.cos(r), -Math.sin(r) * s * -4.4, Math.sin(cy) * s * 4.4 * Math.cos(r)];
      for (const b of [0, .5]) puff(add(add([f.p[0], f.p[1] + 1.4, f.p[2]], side), f.v, -b), [0, 0, 0], .11, 11);
    }
    for (const b of bits) if (b.life > 0) { b.life--; b.p = add(b.p, b.v); b.v = b.v.map(v => v * .93); }
    flockAt[0] -= .18; flockAt[2] -= .70; const gone = sub(flockAt, f.p); if (Math.hypot(gone[0], gone[2]) > 420) { flockAt[0] = f.p[0] + (Math.random() - .5) * 200; flockAt[2] = f.p[2] - 330; flockAt[1] = 70 + Math.random() * 26; }
  }

  function roll(dir) { if (!mine || f.roll) return; f.roll = 14; f.rollDir = dir; const y = f.yaw * rad; f.v = add(f.v, [Math.cos(y) * dir * .7, 0, Math.sin(y) * dir * .7]); ui.sound("whoosh"); }

  function frame(dt) {
    t += dt; left += dt * 20;
    while (left >= 1) { tick(); left--; }
    const q = left, P = prev.p.map((v, i) => lerp(v, f.p[i], q)), yaw = lerp(prev.yaw, f.yaw, q), pitch = lerp(prev.pitch, f.pitch, q), sp = lerp(prev.speed, f.speed, q);
    const bank = lerp(prev.bank, f.bank, q) + (f.roll ? (1 - (f.roll - q) / 14) * 360 * f.rollDir : 0);
    blend = lerp(blend, mine ? 1 : 0, 1 - Math.exp(-dt * 2.6));

    // which way it's flying decides how it moves
    const up = clamp(-pitch / 22 + (sp < .7 ? .6 : 0) + Math.abs(f.yawVel) / 14 + (f.speed < 1 ? .35 : 0), 0, 1), dv = clamp((pitch - 26) / 22, 0, 1);
    const wb = up * (1 - dv), gl_ = (1 - up) * (1 - dv);
    const was = flap; flap += dt * lerp(.75, 1.25, wb);
    if (wb > .3 && Math.floor(flap / .72 + .2) !== Math.floor(was / .72 + .2)) ui.sound("flap", wb);
    const turn = clamp(f.yawVel * 4, -26, 26);
    dragon.pose([["fly", flap, wb], ["glide", t, gl_], ["dive", t, dv], ["blink", t, 1]], { head: [pitch * .12, -turn * .8, 0], neck: [0, -turn * .5, 0], tail1: [0, turn * .35, 0], tail2: [0, turn * .35, 0] });
    const k = 1.75 / 16, body = M.place([P[0], P[1], P[2]], (180 - yaw) * rad, -pitch * rad, -bank * rad, k);

    // the camera: circling while you read, behind you once you fly
    const cy = yaw * rad, fw = [-Math.sin(cy), 0, Math.cos(cy)], rt = [-Math.cos(cy), 0, -Math.sin(cy)];
    const asp_ = canvas.clientWidth / Math.max(1, canvas.clientHeight), orbit = t * .05, turnBy = -.34 + Math.sin(orbit) * .3, wide = asp_ > 1, od = wide ? 13.5 : 15;
    const oe = add(add(add(P, fw, -Math.cos(turnBy) * od), rt, Math.sin(turnBy) * od), [0, 1, 0], 4.4 + Math.sin(orbit * 1.7 + 1) * 1.6);
    const pr = pitch * rad, d = lerp(prev.dist, f.dist, q), ce = add(add(P, [fw[0] * Math.cos(pr), -Math.sin(pr), fw[2] * Math.cos(pr)], -d), [0, 1, 0], 3.1);
    const want = [0, 1, 2].map(i => lerp(oe[i], ce[i], blend));
    // text sits on the left, so the dragon sits to the right of centre until it's yours
    const toView = norm(sub(P, want)), side = norm(cross(toView, [0, 1, 0]));
    const focus = add(add(add(P, [0, 1.4, 0]), side, (wide ? -4.6 : 0) * (1 - blend)), [fw[0], -Math.sin(pr) * .5, fw[2]], 5 * blend);
    if (!wide) focus[1] -= 6.4 * (1 - blend);
    if (!cam) cam = { e: want, a: focus }; else { const m = 1 - Math.exp(-dt * lerp(4, 9, blend)); cam.e = add(cam.e, f.v, dt * 20); cam.a = add(cam.a, f.v, dt * 20); cam.e = cam.e.map((v, i) => lerp(v, want[i], m)); cam.a = cam.a.map((v, i) => lerp(v, focus[i], m * 1.0)); }
    const shake = clamp((sp - 1.9) * .06, 0, .12) * blend, e = add(cam.e, [Math.sin(t * 34) * shake, Math.sin(t * 41 + 1) * shake, 0]);
    const crop = Math.min(1, 16 / 9 / asp_), rested = wide ? 2 * Math.atan(Math.tan(26 * rad) * crop) / rad : 66;      // a very wide window sees what site/img/key.webp shows there: the same width, less sky
    const C = camera(stage, e, cam.a, lerp(rested, wide ? 52 : 66, blend) + clamp((sp - .9) * 9, 0, 20) * blend, -bank * rad * .28 * blend * (f.roll ? .35 : 1));

    // draw
    stage.begin();
    const L = DAWN, V = C.view, tan = 1 / C.proj[5], asp = C.proj[5] / C.proj[0];
    gl.useProgram(cloudP.p); stage.light(cloudP.u, L);
    gl.uniformMatrix4fv(cloudP.u.vp, false, C.vp); gl.uniform3fv(cloudP.u.eye, e); gl.uniform1f(cloudP.u.t, 0); gl.uniform2fv(cloudP.u.fog, L.fog);
    stage.draw(dragon, body, C, L, { wear: true, cloth: [.72, .12, .06], shine: 2.1 });
    // the rider sits on the saddle and goes where the dragon goes
    const s = M.mul(body, new Float32Array([1 / k, 0, 0, 0, 0, 1 / k, 0, 0, 0, 0, 1 / k, 0, 0, 17.4 + .06 / k, -1.2, 1]));
    gl.useProgram(riderP.p); stage.light(riderP.u, L); gl.uniformMatrix4fv(riderP.u.m, false, s); gl.uniformMatrix4fv(riderP.u.vp, false, C.vp); gl.uniform3fv(riderP.u.eye, e);
    gl.bindTexture(gl.TEXTURE_2D, rider.tex); gl.uniform1i(riderP.u.tex, 0);
    gl.bindVertexArray(rider.vao); gl.drawElements(gl.TRIANGLES, rider.n, gl.UNSIGNED_SHORT, 0);
    let n = 0;
    for (const b of bits) if (b.life > 0) { const z = b.size * Math.sin(Math.min(1, b.life / b.all * 1.3) * Math.PI / 2); bd.set([b.p[0], b.p[1], b.p[2], z, b.glow], n++ * 5); }
    if (n) { gl.useProgram(bitP.p); stage.light(bitP.u, L); gl.uniformMatrix4fv(bitP.u.vp, false, C.vp); gl.bindVertexArray(bitV); gl.bindBuffer(gl.ARRAY_BUFFER, bitB); gl.bufferSubData(gl.ARRAY_BUFFER, 0, bd, 0, n * 5); gl.drawArraysInstanced(gl.TRIANGLES, 0, 36, n); }
    gl.useProgram(flockP.p); stage.light(flockP.u, L); gl.uniformMatrix4fv(flockP.u.vp, false, C.vp); gl.uniform3fv(flockP.u.at, flockAt); gl.uniform2f(flockP.u.dir, Math.sin(-.25), Math.cos(-.25)); gl.uniform1f(flockP.u.t, t); gl.uniform3fv(flockP.u.eye, e);
    gl.bindVertexArray(flockV); gl.drawArraysInstanced(gl.TRIANGLES, 0, B.length / 5, F);
    gl.useProgram(cloudP.p); gl.bindVertexArray(cloudV); gl.enable(gl.CULL_FACE); gl.drawArraysInstanced(gl.TRIANGLES, 0, 36, clouds); gl.disable(gl.CULL_FACE);
    gl.depthFunc(gl.LEQUAL); gl.useProgram(skyP.p); stage.light(skyP.u, L);
    gl.uniform3f(skyP.u.X, V[0] * tan * asp, V[4] * tan * asp, V[8] * tan * asp); gl.uniform3f(skyP.u.Y, V[1] * tan, V[5] * tan, V[9] * tan); gl.uniform3f(skyP.u.Z, -V[2], -V[6], -V[10]);
    gl.bindVertexArray(stage.empty); gl.drawArrays(gl.TRIANGLES, 0, 3); gl.depthFunc(gl.LESS);
    stage.end({ bloom: .75, white: white * blend, dark: .45 });
    ui.fly({ height: P[1], speed: sp, mine, wind: clamp(sp / 3, 0, 1) });
  }

  // ---------------------------------------------------------------- hands on
  const box2 = () => canvas.getBoundingClientRect();
  const point = e => { const b = box2(); aim.x = clamp((e.clientX - b.left) / b.width * 2 - 1, -1, 1); aim.y = clamp((e.clientY - b.top) / b.height * 2 - 1, -1, 1); if (e.pointerType === "touch") { aim.x = clamp(aim.x * 1.25, -1, 1); aim.y = clamp(aim.y * 1.25, -1, 1); } };
  canvas.addEventListener("pointermove", e => mine && point(e));
  canvas.addEventListener("pointerdown", e => { if (!mine) return; point(e); if (e.pointerType !== "touch") aim.boost = true; canvas.setPointerCapture(e.pointerId); });
  const up = e => { aim.boost = false; if (e.pointerType === "touch") { aim.x = 0; aim.y = 0; } };
  canvas.addEventListener("pointerup", up); canvas.addEventListener("pointercancel", up);
  let lastTap = {};
  addEventListener("keydown", e => {
    if (!mine) return;
    if (e.code === "Escape") return ui.stop();
    if (/^(Key[WASDE]|Arrow|Space|Shift|Control)/.test(e.code)) {
      if (e.code === "Space" && e.target.closest?.(".reins button")) return;      // on Land, Space means Land
      if (!e.metaKey) e.preventDefault();
      if (!e.repeat && /KeyA|KeyD|ArrowLeft|ArrowRight/.test(e.code)) { const now = performance.now(); if (now - (lastTap[e.code] || 0) < 280) roll(/A|Left/.test(e.code.slice(3)) ? 1 : -1); lastTap[e.code] = now; }
      keys.add(e.code);
    }
  });
  addEventListener("keyup", e => keys.delete(e.code));
  addEventListener("blur", () => keys.clear());
  // It's been up for a while before you look. site/img/key.webp and key-tall.webp are pictures of this very moment, so nothing jumps when the
  // live view takes over from them. Move this moment, or anything in the sky, and they need taking again.
  for (let i = 0; i < 220; i++) { t += .05; tick(); }
  flap = .1; flockAt.splice(0, 3, f.p[0] - 64, 58, f.p[2] - 250);
  let held = false, drawn = 0, shape = "";
  whileSeen(canvas, (dt, now) => { const s = canvas.clientWidth + "x" + canvas.clientHeight; if (held && s === shape && now - drawn < 1) return; shape = s; drawn = now; frame(held ? 0 : dt); });
  return {
    pause(on) { held = on; },
    take(on) { mine = on; keys.clear(); aim.x = aim.y = 0; aim.boost = aim.dive = false; look.yaw = f.yaw; look.pitch = 0; },
    hold(what, on) { aim[what] = on; }, roll, state: f
  };
}
