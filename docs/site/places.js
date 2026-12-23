// Where each of them comes from. A place is a shape of ground, what grows on it, what drifts through the air, and the light.
import { light, small, fbm, noise, ridge, hash, smooth, shade, blend } from "./land.js";
import { lerp, clamp } from "./engine.js";

const from = (list, r) => list[Math.floor(r * list.length) % list.length];
const hills = (x, z, s, far, big) => { const d = Math.hypot(x, z); return smooth(far * .35, far, d) * (big * ridge(x / 420, z / 420, s) - big * .32) + smooth(30, 120, d) * fbm(x / 90, z / 90, s + 9) * 14; };
const earth = (top, soil = 0x7a573a, stone = 0x85858a) => (x, y, z, down, col, r) => down < 1 ? shade(col, .86) : down < 4 ? shade(soil, .9 + r * .2) : shade(stone, .88 + r * .2);

// ---------------------------------------------------------------- the hill where you hold still
const GREEN = ["#7db04a", "#86b850", "#74a644", "#7fb34e"], HILL = 46;
export const crest = x => 8.2 + clamp(x - 6, -14, 20) * .19 - smooth(22, 60, x) * 9 - smooth(-2, -30, x) * 8;    // how high the ridge is at x
function hill(x, z) {
  const r = Math.hypot(x, z), d = -z + fbm(x / 9, z / 9, 5, 2) * 7 * smooth(7, 13, r), up = crest(x), side = smooth(-6 - Math.max(0, d) * .06, -30, x), back = smooth(-6, -60, -z);
  let y = up * smooth(9, HILL, d) * .92 + up * .08 * smooth(30, HILL, d) - 1.1 * smooth(7.5, 11, d) * (1 - smooth(13, 24, d)) + (fbm(x / 21, z / 15, 4, 3) * 3.4 + noise(x / 6, z / 5, 8) * .8) * smooth(8, 18, r) * (1 - smooth(HILL - 12, HILL, d) * .85);
  y -= Math.pow(Math.max(0, -z - HILL - 1), 1.25) * .42 + side * 40 + back * 30 + smooth(30, 90, x) * 16;
  const lake = 1 - smooth(.6, 1.15, Math.hypot((x + 185) / 165, (z + 330) / 135) + fbm(x / 60, z / 60, 13) * .5), mount = smooth(360, 760, r + fbm(x / 150, z / 150, 15) * 160);
  const far = -20 + fbm(x / 95, z / 95, 11) * 24 * (1 - lake) - lake * 16 + (mount * (250 * ridge(x / 300 + 3, z / 300, 17) - 62) + smooth(90, 260, r) * 22 * ridge(x / 130, z / 130, 29)) * (1 - lake);
  return Math.max(y, far);
}
export const HILLSIDE = {
  centre: [0, 2, -24], height: hill, tall: 1, wind: 1,
  rings: [[72, 1], [360, 4], [1080, 8], [1440, 24]], behind: 24,
  water: { level: -29, col: "#2f6f8c", calm: 26 },
  top(x, y, z, steep, r) {
    if (y > 66 + fbm(x / 40, z / 40, 2) * 44) return from(["#f3f6ff", "#e6ecfb"], r);
    if (steep > 1.15 || y > 40 + r * 16) return from(["#8b8d92", "#7f8187", "#96989c"], r);
    if (y <= -28) return "#d9cb98";
    if (z < -110 && fbm(x / 70, z / 70, 31) > .05 && y < 40) return from(["#4c7f3a", "#548840", "#447434"], r);
    const n = fbm(x / 23, z / 23, 7); return n > .22 ? from(["#93b954", "#9abf58"], r) : n < -.25 ? from(["#6a9c42", "#70a245"], r) : from(GREEN, r);
  },
  side: earth(), clouds: { cover: .43, y: 96, thick: 5, shadow: .5 },
  tree(x, z, y, r, q) {
    if (y > 38 || y < -27) return null;
    if (-z > 0 && -z < 50 && x > -30 && x < 34 - z * .2) return x > 17 && x < 23 && -z > 26 && -z < 33 && r < .9 ? "oak" : null;         // nothing in the way
    const wood = fbm(x / 70, z / 70, 31); return r < (wood > .05 ? .5 : .05) ? (y > 14 ? "plainspruce" : q < .75 ? "oak" : "birch") : null;
  },
  grass(x, z, y, r) { const d = Math.hypot(x, z); if (d < 1.6) return null; const n = fbm(x / 9, z / 9, 41, 3); const step = z > -50 && Math.round(hill(x + .5, z - .5)) > y;                    // thick along the foot of every step
    return n < -.3 && r < .7 && !step ? null : { n: (n > .12 ? 3 : 2) + (step ? 3 : 0), h: .85 + n * .8, col: n > .18 ? "#a3c45c" : from(["#86ba4e", "#90c254", "#7bb047"], r) }; },
  stand(F, land) {
    for (let i = 0; i < 260; i++) {
      const a = hash(i, 1, 50) * 6.283, d = 2.2 + hash(i, 2, 50) ** 1.4 * 40, x = Math.cos(a) * d, z = Math.sin(a) * d - 8, n = noise(x / 6, z / 6, 51); if (n < .05 || Math.hypot(x, z) < 3.4) continue;
      const k = Math.floor((n * 5 + hash(i, 3, 50)) % 3); small.flower(F, x, land.top(x, z), z, ["#f4f1e6", "#f2cf3e", "#d85a4a"][k], ["#f2c53a", "#e0a020", "#3a2a2a"][k], .3 + hash(i, 4, 50) * .3);
    }
    for (const [x, z, w, h, d] of [[9.4, -17, 2, 1, 1.6], [10.6, -16.2, 1, .6, 1], [-10, -13, 1.6, .8, 1.2], [14, -38, 3, 1.6, 2]]) small.rock(F, x, land.top(x + w / 2, z + d / 2), z, w, h, d, "#8d8f92");
  }
};
// the hour on your own clock
export const HOURS = {
  morning: light([-.66, .37, -1], "#ffdcae", "#ffb070", ["#7d86a8", "#ffd2a6", "#f4c3b0", "#a9b8e2", "#4a72c4"], { lit: .95, haze: [1300, 1.25], mist: [.75, -30, -6, 260], cloud: "#fff0e6", cloudShade: "#b9b6d8", discCol: [5, 4.2, 3], air: [{ kind: 1, n: 260, size: .016, col: "#fff2cc", box: [26, 12, 26] }] }),
  day: light([-.42, .62, -.66], "#fff3d6", "#fff0cc", ["#86aac8", "#d8ecf8", "#a8d2f4", "#62a4e8", "#2c6cc4"], { lit: 1, haze: [1700, 1.25], mist: [.2, -30, -12, 300], cloud: "#ffffff", cloudShade: "#b9cbe6", air: [{ kind: 1, n: 200, size: .015, col: "#fffbe8", box: [26, 12, 26] }] }),
  evening: light([-.4, .26, -1], "#ffb469", "#ff8648", ["#6a5578", "#ffae78", "#f59c80", "#b283b0", "#38488f"], { lit: .95, haze: [1300, 1.25], mist: [.55, -30, -8, 280], cloud: "#ffd9c4", cloudShade: "#8f7bb0", discCol: [5, 3.6, 2.2], air: [{ kind: 1, n: 320, size: .017, col: "#ffe0a8", box: [26, 12, 26] }] }),
  night: light([-.42, .44, -.82], "#6e86c4", "#4f6cc8", ["#0d1534", "#2f4486", "#1f3272", "#111c4c", "#060a24"], { lit: 1.25, night: 1, shine: 2.6, dye: [.42, .55, .95], bloom: .9, haze: [1300, 1.25], mist: [.6, -30, -10, 260], cloud: "#5b6da6", cloudShade: "#1c2650", discCol: [2.6, 2.9, 3.6], disc: .026, air: [{ kind: 6, n: 60, size: .03, col: "#c8ff6a", col2: "#ffe27a", box: [30, 5, 30], drift: [.12, 0, .05] }] })
};
export const hourOf = h => h >= 5 && h < 10 ? "morning" : h >= 10 && h < 17 ? "day" : h >= 17 && h < 21 ? "evening" : "night";

// ---------------------------------------------------------------- and home, for each of the nine. The dragon stands in the middle of it
const level = (r, y, a = 7, b = 16) => lerp(0, y, smooth(a, b, r));
const scatter = (n, s, near, far, f) => { for (let i = 0; i < n; i++) { const a = hash(i, 1, s) * 6.283, d = near + Math.pow(hash(i, 2, s), 1.4) * (far - near); f(Math.cos(a) * d, Math.sin(a) * d, hash(i, 3, s), hash(i, 4, s)); } };
const BANDS = ["#b56e4a", "#c4865c", "#a86242", "#d9bb98", "#a86242", "#925544", "#c58560", "#e3d0b2", "#b56e4a", "#9d5f45", "#cb9670", "#8c5042"];

export const HOMES = {
  nightglide: { turn: 130,                                   // which side to start from. A clearing, well after midnight
    height(x, z) { const r = Math.hypot(x, z); return level(r, fbm(x / 34, z / 34, 3) * 11 + 2.2 * smooth(12, 40, r)) + hills(x, z, 3, 420, 150); },
    top: (x, y, z, steep, r) => y > 78 ? "#c9d4ee" : steep > 1.2 ? "#5c6472" : from(["#3f6b45", "#36603f", "#4b7a4c", "#3b6641"], r), side: earth(),
    tree(x, z, y, r, q) { const d = Math.hypot(x, z); return d > 15 && d < 90 && r < .5 || d >= 90 && r < .4 && y < 40 ? (q < .55 ? "dark" : "oak") : null; }, clouds: { cover: .3, y: 104, shadow: .35 },
    grass: (x, z, y, r) => r < .72 ? { n: 2, h: .8, col: from(["#4b7d50", "#427048", "#578a58"], r * 7) } : null,
    stand(F, land) { scatter(46, 3, 3.4, 18, (x, z, r, q) => q < .5 ? small.mushroom(F, x, land.top(x, z), z, r < .5 ? "#b8433a" : "#9a7658", .8 + r * .5) : small.flower(F, x, land.top(x, z), z, "#6d8be0", "#c9d6ff", .3)); },
    light: light([-.55, .5, -.7], "#8ba4e0", "#5f7ce0", ["#0b1236", "#33468f", "#26367c", "#161f58", "#080d2e"], { lit: 1.7, night: 1, shine: 2.4, bloom: .85, haze: [520, 1.2], mist: [.5, -6, 14, 60], cloud: "#5b6da6", cloudShade: "#1c2650", discCol: [2.4, 2.7, 3.4], disc: .028, air: [{ kind: 6, n: 90, size: .032, col: "#c8ff6a", col2: "#ffe98a", box: [30, 7, 30], drift: [.12, 0, .05] }] })
  },
  cinderhorn: {                                              // the badlands, late
    height(x, z) { const r = Math.hypot(x, z), m = ridge(x / 95 + 4, z / 95, 8), t = smooth(.6, .86, m + smooth(40, 120, r) * .1), s = Math.floor(t * 4) / 4 + smooth(.72, 1, t * 4 % 1) * .25; return level(r, fbm(x / 26, z / 26, 5) * 4) + s * 34 * smooth(26, 60, r) + hills(x, z, 8, 500, 60) * .5; },
    top: (x, y, z, steep, r) => steep > 1 || y > 6 ? BANDS[((y % 12) + 12) % 12] : fbm(x / 20, z / 20, 12) > .16 ? from(["#a7994a", "#b3a252"], r) : from(["#b8764e", "#c08057", "#b06d47"], r), side: (x, y) => BANDS[((y % 12) + 12) % 12],
    tree: (x, z, y, r) => Math.hypot(x, z) > 17 && y < 5 && r < .05 ? (r < .012 ? "dead" : "acacia") : null, clouds: { cover: .3, y: 110, shadow: .4 }, tall: .8,
    grass: (x, z, y, r) => y < 5 && fbm(x / 20, z / 20, 12) > .1 && r < .75 ? { n: 2, h: .9, col: from(["#c2ac58", "#b59f4c", "#cdb866"], r * 7) } : null,
    stand(F, land) { scatter(34, 9, 4, 30, (x, z, r) => small.bush(F, x, land.top(x, z), z, r)); scatter(9, 10, 6, 26, (x, z, r, q) => small.rock(F, x, land.top(x, z), z, 1 + r, .5 + q * .8, 1 + q, "#8e4a35")); },
    light: light([.6, .3, -.72], "#ffb46a", "#ff7a3a", ["#5c2a20", "#ff9a5c", "#f58a55", "#c4605a", "#5a3358"], { lit: 1.1, haze: [560, 1.25], mist: [.4, -20, 6, 220], cloud: "#ffc89c", cloudShade: "#9a5870", air: [{ kind: 5, n: 70, size: .012, col: "#ff8a3a", col2: "#ffc060", box: [24, 9, 24], drift: [.5, .35, .1] }, { kind: 1, n: 160, size: .016, col: "#ffcf9a", box: [26, 10, 26] }] })
  },
  tidewyrm: {                                                // where the river gets to the sea
    water: { level: -1, col: "#2a93a6", calm: 13 },
    height(x, z) { const r = Math.hypot(x, z), s = z + 6 + fbm(x / 30, 3, 6) * 9 + noise(x / 9, z / 9, 7) * 1.6, sea = s < 0 ? s * .22 : 0, land = s > 0 ? smooth(6, 60, s) * (5 + fbm(x / 40, z / 40, 9) * 12) : 0; return (r < 6 ? 0 : Math.max(sea, -9) + land) + (z > 30 ? hills(x, z, 6, 480, 90) : -Math.max(0, -z - 200) * .01 + smooth(420, 900, r) * smooth(.62, .9, ridge(x / 330, z / 330, 44)) * 95); },
    top: (x, y, z, steep, r) => y > 60 ? "#eef3ff" : y > 5 && steep < 1 ? from(["#7fae52", "#8ab95a", "#74a24a"], r) : steep > 1 ? "#a99f86" : y < 0 ? "#cdbf8e" : from(["#e6d9aa", "#dccfa0", "#efe3b8"], r), side: (x, y, z, d, col) => shade(y > 5 ? 0x7a573a : 0xd2c393, .94),
    tree: (x, z, y, r, q) => y > 4 && r < .16 ? (q < .5 ? "oak" : "birch") : null, clouds: { cover: .4, y: 108, shadow: .4 },
    grass: (x, z, y, r) => y > 3 ? { n: 2, h: 1, col: from(["#8dbb58", "#9bc662"], r) } : y >= 0 && z > 3 && r < .1 ? { n: 2, h: 1.5, col: "#b9bd7a" } : null,
    stand(F, land) { scatter(40, 12, 3.6, 20, (x, z, r, q) => { const y = land.top(x, z), s = .09 + r * .1; if (y >= 0) F.box(x, y, z, x + s, y + .06, z + s, q < .4 ? 0xf3d9d0 : q < .7 ? 0xb98d6c : 0xfff6ea); }); for (const [x, z, w, h, d] of [[-9, -7.4, 2, .9, 1.4], [8, -10, 1.4, .6, 2.2], [12.5, -4, 2.4, 1.2, 2]]) small.rock(F, x, Math.max(-1, land.top(x, z)), z, w, h, d, "#83867f"); },
    light: light([-.5, .5, -.6], "#fff0cf", "#a9f0ff", ["#5fa8c8", "#d8f4fa", "#a9e2f2", "#59b4dc", "#1f6fb0"], { haze: [820, 1.3], air: [{ kind: 1, n: 120, size: .013, col: "#ffffff", box: [26, 9, 26], drift: [1.4, 0, .6] }] })
  },
  rimeback: {                                                // snow, at the pink end of the day
    height(x, z) { const r = Math.hypot(x, z); return level(r, fbm(x / 40, z / 40, 7) * 9) + hills(x, z, 7, 380, 230); },
    top: (x, y, z, steep, r) => steep > 1.5 ? from(["#8d97b4", "#9aa3bf"], r) : from(["#f4f7ff", "#e9effc", "#ffffff"], r), side: (x, y, z, d, col, r) => d < 2 ? 0xe4ebfa : shade(0x8a93ad, .9 + r * .2),
    tree: (x, z, y, r) => { const d = Math.hypot(x, z); return y < 60 && d > 15 && r < (fbm(x / 50, z / 50, 19) > -.02 ? .42 : .03) ? "spruce" : null; }, clouds: { cover: .46, y: 112, shadow: .35 },
    grass: (x, z, y, r) => r < .05 ? { n: 1, h: .55, col: "#b9c0a8" } : null, stand(F, land) { scatter(8, 15, 6, 26, (x, z, r, q) => small.rock(F, x, land.top(x, z), z, 1 + r, .4 + q * .6, 1 + q, "#dfe7f8")); },
    light: light([.5, .3, -.75], "#ffd2b0", "#ffb0a0", ["#8a90c0", "#ffd9cc", "#ecc0d0", "#a4a6dc", "#4f63ae"], { lit: .92, haze: [560, 1.2], mist: [.5, -20, 12, 160], cloud: "#fff0ee", cloudShade: "#a9a4d0", air: [{ kind: 3, n: 700, size: .026, col: "#ffffff", col2: "#f0ecff", box: [30, 16, 30], drift: [.5, -.9, .25] }] })
  },
  twinstorm: {                                               // high up, with weather coming
    height(x, z) { const r = Math.hypot(x, z); return level(r, ridge(x / 44, z / 44, 9) * 17 - 7 + noise(x / 6, z / 6, 5) * 1.4) + hills(x, z, 9, 260, 260) - smooth(40, 140, r) * 18; },
    top: (x, y, z, steep, r) => steep > .9 || fbm(x / 14, z / 14, 8) > .2 ? from(["#7f8a88", "#8d9693", "#747d7c", "#99a19c"], r) : y > 70 ? "#e4e9f2" : from(["#7c8f68", "#74865f", "#869a70"], r), side: earth(0x8f9a7a, 0x7c6a52, 0x7d8586),
    tree: (x, z, y, r) => Math.hypot(x, z) > 18 && y < 40 && r < .035 ? (r < .012 ? "dead" : "plainspruce") : null, clouds: { cover: .68, y: 78, thick: 8, shadow: .32, solid: .94 }, wind: 2.1,
    grass: (x, z, y, r) => fbm(x / 14, z / 14, 8) < .16 && r < .85 ? { n: 2, h: 1, col: from(["#93a578", "#88996c", "#9fb184"], r * 7) } : null,
    stand(F, land) { scatter(26, 18, 4.5, 30, (x, z, r, q) => small.rock(F, x, land.top(x, z), z, .5 + r * 1.6, .25 + q * .9, .5 + q * 1.3, from(["#7f8a88", "#99a19c"], q * 9))); },
    light: light([-.4, .5, -.7], "#dfe6d0", "#c8d0a0", ["#3c4650", "#a9b2ae", "#7f8b94", "#515f70", "#29323f"], { lit: 1.15, haze: [300, 1.2], mist: [.55, 6, 60, 140], cloud: "#9aa4ae", cloudShade: "#4b5663", disc: 0, air: [{ kind: 7, n: 620, size: .034, col: "#cfdbe6", box: [26, 18, 26], drift: [3.2, -17, 1.2] }] })
  },
  thornquill: {                                              // plains, midday, everything out
    height(x, z) { const r = Math.hypot(x, z); return level(r, fbm(x / 60, z / 60, 21) * 10) + hills(x, z, 21, 520, 110); },
    top: (x, y, z, steep, r) => y > 74 ? "#eef3ff" : steep > 1.2 ? "#8b8d92" : from(["#7db04a", "#8abb52", "#70a445", "#83b64e"], r), side: earth(),
    tree: (x, z, y, r, q) => Math.hypot(x, z) > 18 && y < 50 && r < (fbm(x / 60, z / 60, 24) > .16 ? .34 : .012) ? (q < .7 ? "oak" : "birch") : null, clouds: { cover: .42, y: 104, shadow: .5 },
    grass: (x, z, y, r) => { const n = fbm(x / 9, z / 9, 41, 3); return n < -.28 && r < .7 ? null : { n: n > .1 ? 3 : 2, h: .85 + n * .7, col: n > .18 ? "#a6c65e" : from(["#86ba4e", "#90c254", "#7bb047"], r) }; },
    stand(F, land) { scatter(420, 22, 3, 34, (x, z, r) => { const n = noise(x / 6, z / 6, 23); if (n < -.05) return; const k = Math.floor((n + 1) * 6 + r) % 4; small.flower(F, x, land.top(x, z), z, ["#f4f1e6", "#f2cf3e", "#d85a4a", "#6f8fe0"][k], ["#f2c53a", "#e0a020", "#3a2a2a", "#e8ecff"][k], .28 + r * .3); }); },
    light: light([-.5, .7, -.4], "#fff2cc", "#fff2d0", ["#7fb0d8", "#e2f4fc", "#b4def6", "#64acea", "#2a72c8"], { haze: [900, 1.3], cloudShade: "#c0d2ea", air: [{ kind: 1, n: 220, size: .015, col: "#fffbe8", box: [26, 12, 26] }] })
  },
  duneskate: {                                               // sand, and more sand
    height(x, z) { const r = Math.hypot(x, z), w = x * .8 + z * .6 + fbm(x / 60, z / 60, 4) * 40, p = ((w / 46) % 1 + 1) % 1, dune = (p < .72 ? smooth(0, .72, p) : 1 - smooth(.72, 1, p)) * (7 + 7 * noise(x / 80, z / 80, 6)); return level(r, dune - 3 + fbm(x / 20, z / 20, 5), 6, 20) + smooth(260, 700, r) * 16 * noise(x / 150, z / 150, 8) + smooth(330, 460, r) * smooth(.66, .74, ridge(x / 260, z / 260, 31)) * 62; },
    top: (x, y, z, steep, r) => steep > 1.4 && Math.hypot(x, z) > 200 ? "#c98a5c" : from(["#ecd39a", "#e2c78a", "#f3dcaa", "#e8cd92"], r), side: (x, y, z, d, col, r) => Math.hypot(x, z) > 200 ? BANDS[((y % 12) + 12) % 12] : shade(0xdcbf84, .95 + r * .08),
    clouds: { cover: .2, y: 118, shadow: .35 }, wind: 1.2, tall: .9, grass: (x, z, y, r) => r < .012 ? { n: 2, h: .9, col: "#b8a468" } : null,
    stand(F, land) { scatter(16, 26, 9, 44, (x, z, r) => { x = Math.floor(x); z = Math.floor(z); small.cactus(F, x, land.top(x + .5, z + .5), z, 1 + Math.floor(r * 3)); }); scatter(18, 27, 5, 34, (x, z, r) => small.bush(F, x, land.top(x, z), z, r)); },
    light: light([.6, .42, -.62], "#ffe0a8", "#ffd080", ["#d09a60", "#ffe6b4", "#fbd49a", "#e6a878", "#7a7fb8"], { lit: .95, haze: [620, 1.25], mist: [.35, -8, 8, 260], cloud: "#fff0dc", cloudShade: "#d4a8a0", air: [{ kind: 4, n: 240, size: .016, col: "#ffe9c0", box: [28, 3.6, 28], drift: [4.6, .02, 1.4] }, { kind: 1, n: 160, size: .014, col: "#ffe9c0", drift: [2, 0, .7] }] })
  },
  mirehood: {                                                // the swamp, warm and in no hurry
    water: { level: -1, col: "#4a6238", calm: 40 }, wet: true,
    height(x, z) { const r = Math.hypot(x, z), n = fbm(x / 19, z / 19, 13, 3); return level(r, n > -.04 ? n * 5 : -2 + n * 3, 5, 10) + hills(x, z, 13, 520, 60) * .6 - smooth(30, 90, r) * .6; },
    top: (x, y, z, steep, r) => y < 0 ? "#5a4a34" : from(["#5a7038", "#52683a", "#647a40", "#5a4e34"], r), side: (x, y, z, d) => d < 1 ? 0x5a5a34 : 0x4e3f2c,
    tree: (x, z, y, r) => Math.hypot(x, z) > 13 && y > -4 && r < .36 ? "swamp" : null, clouds: { cover: .5, y: 104, shadow: .3 }, wind: .5,
    grass: (x, z, y, r) => y >= 0 && r < .8 ? { n: 2, h: 1.05, col: from(["#6f8a42", "#7c9649", "#647d3b"], r * 7) } : null,
    stand(F, land) {
      scatter(170, 30, 5, 34, (x, z, r, q) => { const y = land.top(x, z); if (y < -1) q < .8 ? small.pad(F, x, -1.1, z, from(["#5e8a3e", "#6b9846", "#527a36"], r * 7)) : 0; else if (y === -1) small.reeds(F, x, -1.2, z, r); else if (q < .35) small.mushroom(F, x, y, z, r < .5 ? "#a8463a" : "#a88a62", .8 + r * .8); });
      scatter(12, 31, 6, 22, (x, z, r) => { if (land.top(x, z) < -1) { small.pad(F, x, -1.1, z, "#6b9846"); F.box(x + .25, -1.04, z + .25, x + .6, -.86, z + .6, 0xf2c4d8); F.box(x + .34, -.86, z + .34, x + .5, -.78, z + .5, 0xffe89a); } });
    },
    light: light([-.5, .45, -.7], "#e4ffc0", "#b8e08a", ["#2c3a2a", "#a8c08a", "#80a078", "#4f7468", "#24403f"], { lit: 1.2, haze: [150, 1.25], mist: [.4, -3, 6, 60], cloud: "#c8d8a8", cloudShade: "#6a8470", disc: .026, air: [{ kind: 1, n: 420, size: .02, col: "#d8ff9a", col2: "#f0ffc8", box: [26, 8, 26], drift: [.15, .06, .1] }, { kind: 6, n: 24, size: .026, col: "#b8ff7a", box: [26, 5, 26], drift: [.1, 0, .05] }] })
  },
  lumenmoth: { turn: 270,                                    // a cherry grove, dropping everything it has
    height(x, z) { const r = Math.hypot(x, z); return level(r, fbm(x / 44, z / 44, 27) * 9) + hills(x, z, 27, 420, 190); },
    top: (x, y, z, steep, r) => y > 84 ? "#f6eef8" : steep > 1.3 ? "#a39cae" : fbm(x / 11, z / 11, 28) + r * .3 > .32 ? from(["#f4b4cc", "#f9c6d9"], r * 7) : from(["#8fbf5c", "#9acb66", "#84b455"], r), side: earth(),
    tree: (x, z, y, r, q) => { const d = Math.hypot(x, z); return d > 13 && y < 60 && r < (d < 60 ? .2 : fbm(x / 70, z / 70, 29) > 0 ? .4 : .05) ? (q < .86 ? "cherry" : "birch") : null; }, clouds: { cover: .36, y: 108, shadow: .4 }, wind: .8,
    grass: (x, z, y, r) => r < .7 ? { n: 2, h: .8, col: from(["#9ccc68", "#a8d574", "#8fc05e"], r * 7) } : null,
    stand(F, land) { scatter(150, 33, 3, 26, (x, z, r, q) => small.flower(F, x, land.top(x, z), z, from(["#ffd6e4", "#fff4fa", "#e58ab0"], r * 7), "#ffe08a", .2 + q * .2)); },
    light: light([.45, .35, -.75], "#ffe0b8", "#ffc0c8", ["#6a5a90", "#ffd6d8", "#f4b8d0", "#b498dc", "#4f56a8"], { lit: 1, shine: 2.1, haze: [620, 1.2], mist: [.4, -20, 8, 200], cloud: "#fff2f2", cloudShade: "#bfa6d6", air: [{ kind: 2, n: 420, size: .05, col: "#ffc4da", col2: "#fff0f6", box: [32, 15, 32], drift: [.6, -.5, .25] }, { kind: 1, n: 140, size: .015, col: "#fff0d8" }] })
  }
};
for (const h of Object.values(HOMES)) { const g = h.grass; h.grass = (x, z, y, r) => { const o = g(x, z, y, r); if (o) o.h *= lerp(.42, 1, smooth(3, 17, Math.hypot(x, z))); return o; }; }      // it's been lying there, and it's a big thing to lie on grass
