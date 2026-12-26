// Turn them round, change their coat, ask them to roar.
import { Stage, loadDragon, dress, program, buffer, attrs, camera, whileSeen, M, SKY, hex, rad, clamp, lerp, norm } from "./engine.js";

const L = (sun, sunCol, glow, sky, fog) => ({ sun: norm(sun), sunCol: hex(sunCol).map(v => v * 1.25), glow: hex(glow), sky: sky.map(hex), fog: fog || [60, 220], lit: 1 });
export const PLACES = {
  nightglide: { scale: 1, light: L([-.55, .42, -.7], "#cfe0ff", "#6f8cff", ["#0b1236", "#3b4f9e", "#2b3d8c", "#18225f", "#0a0f34"]), ground: ["#3f6b45", "#36603f", "#4b7a4c"], shadow: [.004, .008, .03], lit: 1.6 },
  cinderhorn: { scale: 1.25, light: L([.6, .34, -.7], "#ffb46a", "#ff7a3a", ["#5c2a20", "#ff9a5c", "#f58a55", "#c4605a", "#5a3358"]), ground: ["#b1613a", "#9a5133", "#c4774a", "#8e4a35"], shadow: [.05, .012, .01] },
  tidewyrm: { scale: 1.1, light: L([-.5, .5, -.6], "#fff0cf", "#a9f0ff", ["#5fa8c8", "#d8f4fa", "#a9e2f2", "#59b4dc", "#1f6fb0"]), ground: ["#e6d9aa", "#dccfa0", "#efe3b8"], shadow: [.12, .13, .12] },
  rimeback: { scale: 1.05, light: L([.5, .3, -.75], "#ffd2b0", "#ffb0a0", ["#8a90c0", "#ffd9cc", "#ecc0d0", "#a4a6dc", "#4f63ae"]), ground: ["#f4f7ff", "#e9effc", "#ffffff"], shadow: [.14, .16, .32] },
  twinstorm: { scale: 1, light: L([-.4, .5, -.7], "#dfe6d0", "#c8d0a0", ["#3c4650", "#a9b2ae", "#7f8b94", "#515f70", "#29323f"]), ground: ["#7f8a80", "#8d9a86", "#6f7a72", "#77876a"], shadow: [.03, .04, .05] },
  thornquill: { scale: .9, light: L([-.5, .7, -.4], "#fff2cc", "#fff2d0", ["#7fb0d8", "#e2f4fc", "#b4def6", "#64acea", "#2a72c8"]), ground: ["#7db04a", "#8abb52", "#70a445"], shadow: [.06, .1, .03] },
  duneskate: { scale: 1.1, light: L([.6, .5, -.6], "#ffe0a8", "#ffd080", ["#d09a60", "#ffe6b4", "#fbd49a", "#e6a878", "#7a7fb8"]), ground: ["#ecd39a", "#e2c78a", "#f3dcaa"], shadow: [.25, .15, .06] },
  mirehood: { scale: 1.15, light: L([-.5, .45, -.7], "#e4ffc0", "#b8e08a", ["#2c3a2a", "#a8c08a", "#80a078", "#4f7468", "#24403f"]), ground: ["#4a5c34", "#5a4a34", "#3f5230", "#566a3a"], shadow: [.02, .03, .015] },
  lumenmoth: { scale: .95, light: L([.45, .35, -.75], "#ffe0b8", "#ffc0c8", ["#6a5a90", "#ffd6d8", "#f4b8d0", "#b498dc", "#4f56a8"]), ground: ["#8fbf5c", "#f4b4cc", "#9acb66", "#84b455"], shadow: [.1, .05, .13] }
};
const R = 5.7;

export async function viewer(canvas, base) {
  const stage = new Stage(canvas, { dpr: 1.75 }), gl = stage.gl, cache = {};
  const skyP = program(gl, "out vec2 q; void main() { q = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2) * 2. - 1.; gl_Position = vec4(q, .99999, 1.); }",
    SKY + "in vec2 q; out vec4 o; uniform vec3 X, Y, Z; void main() { vec3 d = normalize(X * q.x + Y * q.y + Z); vec3 c = skyAt(d); vec3 r = normalize(cross(sun, vec3(0., 1., 0.))), u = cross(r, sun); vec2 s = abs(vec2(dot(d, r), dot(d, u))); if (dot(d, sun) > 0. && max(s.x, s.y) < .03) c = sunCol * 3.2; o = vec4(c, 1.); }");
  const landP = program(gl, "layout(location=0) in vec3 p; layout(location=1) in vec3 n; layout(location=2) in vec3 c; uniform mat4 vp; out vec3 w; flat out vec3 nn, cc; void main() { w = p; nn = n; cc = c; gl_Position = vp * vec4(p, 1.); }",
    SKY + "in vec3 w; flat in vec3 nn, cc; out vec4 o; uniform vec3 eye; uniform vec2 fog; uniform float lit; void main() { ivec3 i = ivec3(floor((w - nn * .01) * 16.)); uint h = uint(i.x * 73856093 ^ i.y * 19349663 ^ i.z * 83492791); h = (h ^ (h >> 13)) * 1274126177u; float r = float((h ^ (h >> 16)) & 255u) / 255.; vec3 g = cc * (.86 + r * .28); float d = max(dot(nn, sun), 0.); vec3 c = g * (mix(sky0 * .7 + .05, mix(sky3, sky4, .4) + .12, nn.y * .5 + .5) * lit + sunCol * d * 1.7 + .08); vec3 v = normalize(w - eye); o = vec4(c, 1.); }");
  const land = { vao: gl.createVertexArray(), n: 0 };
  let now = null, coat = 0, doing = "idle", since = 0, turn = 215, tilt = 9, spin = 0, held = false, t = 0, airborne = 0, enter = 0, once = null, zoom = 1, clock = 0, calm = false;

  function build(id) {                                   // a bit of the ground it comes from
    const pal = PLACES[id].ground.map(hex), soil = hex("#6b4c34"), V = [];
    const rnd = (a, b) => { const s = Math.sin(a * 127.1 + b * 311.7 + id.length * 74.7) * 43758.5; return s - Math.floor(s); };
    const h = (x, z) => { const r = Math.hypot(x + .5, z + .5); return r > R ? null : r < 4.3 ? 0 : rnd(Math.floor(x / 2), Math.floor(z / 2)) > .72 ? 1 : 0; };
    const quad = (a, b, c, d, n, col) => { for (const q of [a, b, c, a, c, d]) V.push(...q, ...n, ...col); };
    for (let x = -7; x < 7; x++) for (let z = -7; z < 7; z++) {
      const y = h(x, z); if (y === null) continue;
      const col = pal[Math.floor(rnd(x * 3 + 1, z * 5) * pal.length)], low = -1 - Math.floor((1 - Math.hypot(x + .5, z + .5) / R) * 4.6 + rnd(x, z * 3) * 1.9);
      quad([x, y, z], [x, y, z + 1], [x + 1, y, z + 1], [x + 1, y, z], [0, 1, 0], col);
      for (const [dx, dz, a, b] of [[1, 0, [x + 1, z + 1], [x + 1, z]], [-1, 0, [x, z], [x, z + 1]], [0, 1, [x, z + 1], [x + 1, z + 1]], [0, -1, [x + 1, z], [x, z]]]) {
        const o = h(x + dx, z + dz), to = o === null ? low : o;
        for (let k = y; k > to; k--) quad([a[0], k, a[1]], [a[0], k - 1, a[1]], [b[0], k - 1, b[1]], [b[0], k, b[1]], [dx, 0, dz], k === y ? col.map(v => v * .85) : soil);
      }
    }
    gl.bindVertexArray(land.vao);
    if (land.b) gl.deleteBuffer(land.b);
    land.b = buffer(gl, gl.ARRAY_BUFFER, new Float32Array(V)); attrs(gl, 36, [[0, 3, 0], [1, 3, 12], [2, 3, 24]]);
    gl.bindVertexArray(null);
    land.n = V.length / 9;
  }

  function frame(dt) {
    clock += dt;
    if (calm && doing === "idle" && !once && airborne < .01) dt = 0;      // it holds still until it's asked for something
    t += dt; since += dt;
    const d = now && cache[now];
    if (!d || !d.bones) return;
    if (!held) { spin *= Math.exp(-dt * 2.4); turn += spin * dt; }
    enter = Math.min(1, enter + dt * 2.2);
    const pl = PLACES[now], air = doing === "fly";
    airborne = lerp(airborne, air ? 1 : 0, 1 - Math.exp(-dt * 3));
    const ground = doing === "fly" ? "idle" : doing, layers = [];
    if (airborne > .01) layers.push(["fly", t, airborne * .75], ["glide", t, airborne * .25]);
    if (airborne < .99) layers.push([ground === "roar" ? "idle" : ground, t, 1 - airborne]);
    if (once) { const len = d.anims[once] ? d.anims[once][0] : 1, w = Math.min(1, since * 6, (len - since) * 4); if (since > len) once = null; else layers.push([airborne > .5 && once === "roar" ? "roar_air" : once, since, Math.max(0, w)]); }
    if (doing !== "sleep") layers.push(["blink", t, 1]);
    d.pose(layers);
    const k = 1.75 / 16 * pl.scale, ease = 1 - Math.pow(1 - enter, 3), y = airborne * (3.4 + Math.sin(t * 1.4) * .35) + (1 - ease) * 1.2;
    const model = M.place([0, y, 0], turn * rad, 0, airborne * Math.sin(t * .8) * .1, k * (.9 + .1 * ease));
    const wide = canvas.clientWidth > 900, dist = (wide ? 13.8 : 15.5) * (.7 + pl.scale * .3) * (1 + airborne * .16) * zoom, a = tilt * rad, look = [0, 1.25 * pl.scale + airborne * 2.2, 0];
    const C = camera(stage, [look[0], look[1] + Math.sin(a) * dist, Math.cos(a) * dist], look, 36, 0, wide ? middle() : [0, 0]), V = C.view, tan = 1 / C.proj[5], asp = C.proj[5] / C.proj[0], light = { ...pl.light, lit: pl.lit || 1 };
    stage.begin();
    gl.useProgram(landP.p); stage.light(landP.u, light); gl.uniformMatrix4fv(landP.u.vp, false, C.vp); gl.uniform3fv(landP.u.eye, C.eye); gl.uniform1f(landP.u.lit, light.lit);
    gl.bindVertexArray(land.vao); gl.drawArrays(gl.TRIANGLES, 0, land.n);
    stage.draw(d, model, C, light, { coat, shadow: pl.shadow, shine: 1.8 });
    gl.depthFunc(gl.LEQUAL); gl.useProgram(skyP.p); stage.light(skyP.u, light);
    gl.uniform3f(skyP.u.X, V[0] * tan * asp, V[4] * tan * asp, V[8] * tan * asp); gl.uniform3f(skyP.u.Y, V[1] * tan, V[5] * tan, V[9] * tan); const [hx, hy] = wide ? mid : [0, 0]; gl.uniform3f(skyP.u.Z, -V[2] - (V[0] * hx * asp + V[1] * hy) * tan, -V[6] - (V[4] * hx * asp + V[5] * hy) * tan, -V[10] - (V[8] * hx * asp + V[9] * hy) * tan);
    gl.bindVertexArray(stage.empty); gl.drawArrays(gl.TRIANGLES, 0, 3); gl.depthFunc(gl.LESS);
    stage.end({ bloom: .6, dark: .3 });
  }

  // the middle of whatever the list and the card leave free
  let mid = [0, 0], midAt = -1;
  function middle() {
    if (clock - midAt > .5) { midAt = clock; const b = canvas.getBoundingClientRect(), l = document.querySelector(".names")?.getBoundingClientRect(), c = document.querySelector(".about")?.getBoundingClientRect(); if (l && c) mid = [((l.left + l.width + c.left) / 2 - b.left) / b.width * 2 - 1, -.06]; }
    return mid;
  }

  let x0 = 0, y0 = 0, tm = 0;
  canvas.addEventListener("pointerdown", e => { held = true; x0 = e.clientX; y0 = e.clientY; tm = e.timeStamp; spin = 0; canvas.setPointerCapture(e.pointerId); });
  canvas.addEventListener("pointermove", e => { if (!held) return; const dx = (e.clientX - x0) * .45; turn += dx; tilt = clamp(tilt + (e.clientY - y0) * (e.pointerType === "touch" ? 0 : .2), -2, 48); spin = dx / Math.max(.008, (e.timeStamp - tm) / 1000) * .5; x0 = e.clientX; y0 = e.clientY; tm = e.timeStamp; });
  for (const n of ["pointerup", "pointercancel"]) canvas.addEventListener(n, () => { held = false; spin = clamp(spin, -500, 500); });
  canvas.addEventListener("keydown", e => { const k = { ArrowLeft: -14, ArrowRight: 14 }[e.key]; if (k) { turn += k; e.preventDefault(); } });
  whileSeen(canvas, frame);

  const get = id => cache[id] || (cache[id] = loadDragon(gl, id, base).then(d => cache[id] = d));
  return {
    async show(id) { await get(id); now = id; coat = 0; build(id); enter = 0; doing = "idle"; once = null; turn = calm ? 215 : 128; spin = calm ? 0 : 34; if (calm) enter = 1; tilt = 11; },
    warm: get, coat(i) { coat = i; }, async marks(list) { const d = cache[now]; await Promise.all(d.coats.map((_, i) => dress(d, i, list))); }, calm(on) { calm = on; },
    act(a) { if (a === "roar" || a === "shake" || a === "stretch") { once = a; since = 0; if (doing === "sleep" || doing === "sit") doing = "idle"; } else { doing = a; once = null; } },
    doing: () => doing
  };
}
