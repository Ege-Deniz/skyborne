// A hill, a hand held out, and something at the far edge that hasn't made up its mind.
import { Wait, along } from "./wait.js";

const $ = q => document.querySelector(q), ask = new URLSearchParams(location.search), calm = matchMedia("(prefers-reduced-motion: reduce)");
const base = new URL("../site/", import.meta.url).href, clamp = (v, a, b) => Math.max(a, Math.min(b, v));
const NAMES = { nightglide: "Nightglide", cinderhorn: "Cinderhorn", tidewyrm: "Tidewyrm", rimeback: "Rimeback", twinstorm: "Twinstorm", thornquill: "Thornquill", duneskate: "Duneskate", mirehood: "Mirehood", lumenmoth: "Lumenmoth" };
const SIZE = { nightglide: 1, cinderhorn: 1.12, tidewyrm: 1.05, rimeback: 1.02, twinstorm: 1, thornquill: .95, duneskate: 1.08, mirehood: 1.08, lumenmoth: .97 };
const NECK = { nightglide: 2, cinderhorn: 1, tidewyrm: 3, rimeback: 3, twinstorm: 1, thornquill: 1, duneskate: 1, mirehood: 3, lumenmoth: 1 };        // DragonRenderer.java: how many bones share the turning
const SAY = {
  watching: "It's watching your hand.", saw: "It saw that.", back: "Further off now. It isn't offended.", put: "Put the hand somewhere and forget about it.",
  gone: "It's gone back over the hill.", other: "This one doesn't mind if you fidget.", stare: "It doesn't like being stared at. Look somewhere else.",
  tip: "It's sitting down. It comes quicker when nobody's looking.", sitting: "It's sitting down. No hurry.", closer: "Closer. Don't move."
};
const NEWS = { far: "It's still up there", coming: "It's coming down the hill", sits: "It's sitting down", closer: "It's closer. No hurry", here: "It's right here", asleep: "It fell asleep", touch: "There it is" };
const TEMPER = {                                             // story.skyborne.page.temper.* from the game
  brave: "It has never backed away from anything.", shy: "It startles easily, and forgets nothing.", playful: "Everything is a game, including you.", lazy: "It would rather be asleep, thank you.", greedy: "It has already checked your pockets."
};
const TITLE = document.title;

// ---------------------------------------------------------------- the clock on the wall decides the light, and who's awake
const part = document.body.className, night = part === "night";      // index.html has looked already, so that the sky is right from the start
const opts = { night, who: NAMES[ask.get("who")] ? ask.get("who") : undefined };
let wait = (location.hash.startsWith("#s=") && Wait.unpack(location.hash.slice(3), Date.now(), opts)) || new Wait(opts);
if (location.hash) history.replaceState(null, "", location.pathname + location.search);

// ---------------------------------------------------------------- words
const line = $("#line"); let lineT = 0;
function say(text, ms = 5200) { clearTimeout(lineT); line.classList.remove("on"); lineT = setTimeout(() => { line.textContent = text; line.classList.add("on"); lineT = setTimeout(() => line.classList.remove("on"), ms); }, 350); }
const hush = ms => setTimeout(() => $("#hold").classList.add("off"), ms);
function begin() { hush(5200); if (!lineT) lineT = setTimeout(() => line.classList.remove("on"), 4200); }      // from when there's something to look at, however long that took
const sayAll = () => { for (const k of wait.say.splice(0)) k === "touch" ? touched() : say(SAY[k], k === "tip" || k === "stare" ? 6500 : 4600); };

// ---------------------------------------------------------------- sound, only once somebody has asked for it
const ear = (() => {
  let ctx, out, on = false; const got = {};
  const load = n => got[n] || (got[n] = fetch(`${base}sound/${n}.mp3`).then(r => r.arrayBuffer()).then(b => ctx.decodeAudioData(b)));
  function open() {
    if (ctx) return; ctx = new (window.AudioContext || window.webkitAudioContext)(); out = ctx.createGain(); out.gain.value = 0; out.connect(ctx.destination);
    const b = ctx.createBuffer(1, ctx.sampleRate * 6, ctx.sampleRate), d = b.getChannelData(0), n = d.length, f = ctx.sampleRate / 2; let p = 0;
    for (let i = 0; i < n; i++) { p = p * .985 + (Math.random() * 2 - 1) * .015; d[i] = p * 5; } for (let i = 0; i < f; i++) d[i] = d[i] * (i / f) + d[n - f + i] * (1 - i / f);
    const s = ctx.createBufferSource(), low = ctx.createBiquadFilter(), g = ctx.createGain(), slow = ctx.createOscillator(), deep = ctx.createGain(); s.buffer = b; s.loop = true; s.loopEnd = (n - f) / ctx.sampleRate; low.type = "lowpass"; low.frequency.value = 620; g.gain.value = .34; slow.frequency.value = .09; deep.gain.value = .14; slow.connect(deep).connect(g.gain); s.connect(low).connect(g).connect(out); s.start(); slow.start();
  }
  return {
    get on() { return on; }, set(v) { on = v; if (v) { open(); ctx.resume(); } if (ctx) out.gain.setTargetAtTime(v ? 1 : 0, ctx.currentTime, .3); }, hush(v) { if (ctx && on) out.gain.setTargetAtTime(v ? 0 : 1, ctx.currentTime, .3); },
    async play(n, vol = 1, rate = 1) { if (!on || document.hidden) return; try { const b = await load(n), s = ctx.createBufferSource(), g = ctx.createGain(); s.buffer = b; s.playbackRate.value = rate; g.gain.value = vol; s.connect(g).connect(out); s.start(); } catch { /* it can do without */ } }
  };
})();
const bell = $("#sound"); bell.addEventListener("click", () => { ear.set(!ear.on); bell.textContent = ear.on ? "Sound off" : "Sound on"; });

// ---------------------------------------------------------------- looking away
let left = null, ticker = 0, drawn = null;
function leave() {
  if (left !== null) return; left = Date.now(); ear.hush(true);
  if (!wait.done) history.replaceState(null, "", location.pathname + location.search + "#s=" + wait.pack(left));
  const news = () => { document.title = NEWS[wait.news((Date.now() - left) / 1000)]; }; news(); clearInterval(ticker); ticker = setInterval(news, 1000);
}
function back() {
  if (left === null) return; clearInterval(ticker); const s = (Date.now() - left) / 1000; left = null; ear.hush(false);
  history.replaceState(null, "", location.pathname + location.search); document.title = wait.done ? NEWS.touch : TITLE;
  const was = wait.who; wait.away(s); if (wait.who !== was || wait.swapped) fetchIt(wait.who);
  if (drawn) drawn.arrive(wait.slept);
}
document.addEventListener("visibilitychange", () => document.hidden ? leave() : back());
addEventListener("pagehide", leave); addEventListener("pageshow", e => { if (e.persisted && !document.hidden) back(); });

// ---------------------------------------------------------------- your hand. It goes where the pointer goes, a bit
const hand = { x: 0, y: 0, tx: 0, ty: 0, px: null, py: null, travel: 0, since: 0, down: false };
function stir(e, extra = 0) {
  const now = performance.now(), one = Math.max(46, Math.min(innerWidth, innerHeight) * .09);
  if (now - hand.since > 380) { hand.travel = 0; hand.since = now; }
  if (e.clientX !== undefined) { if (hand.px !== null) hand.travel += Math.hypot(e.clientX - hand.px, e.clientY - hand.py) / one; hand.px = e.clientX; hand.py = e.clientY; hand.tx = clamp(e.clientX / innerWidth * 2 - 1, -1, 1); hand.ty = clamp(1 - e.clientY / innerHeight * 2, -1, 1); }
  hand.travel += extra; if (hand.travel > .12) { const n = wait.scares; wait.moved(hand.travel); if (wait.scares > n || wait.gone >= 0) drawn && drawn.startle(); }
}
addEventListener("pointermove", stir, { passive: true });
addEventListener("pointerdown", e => { hand.down = true; if (e.pointerType !== "mouse") { hand.px = e.clientX; hand.py = e.clientY; stir(e, e.target.closest("button, a") ? 0 : 1.1); } }, { passive: true });
for (const n of ["pointerup", "pointercancel"]) addEventListener(n, e => { hand.down = false; if (e.pointerType !== "mouse") { hand.tx = hand.ty = 0; hand.px = null; } }, { passive: true });
document.documentElement.addEventListener("pointerleave", () => { hand.px = null; });
addEventListener("wheel", e => stir({}, Math.min(.5, Math.abs(e.deltaY) / 200)), { passive: true });
addEventListener("keydown", e => { if (e.metaKey || e.ctrlKey || e.altKey || ["Tab", "Shift", "Enter", "Escape", "Meta", "Control", "Alt"].includes(e.key) || e.target.closest?.("button, a")) return; stir({}, .6); });

// ---------------------------------------------------------------- there it is
function touched() {
  clearTimeout(lineT); line.classList.remove("on"); $("#hold").classList.add("off");
  $("#who").textContent = "A " + NAMES[wait.who]; $("#temper").textContent = TEMPER[wait.temper()];
  $("#how").textContent = wait.slept ? "It got tired of waiting, and lay down next to you." : wait.cameAway ? "It came over while you were looking at something else. They do that." : ""; $("#how").hidden = !$("#how").textContent;
  document.title = NEWS.touch; ear.play("purr", .8); setTimeout(() => { $("#end").hidden = false; requestAnimationFrame(() => $("#end").classList.add("on")); }, calm.matches ? 0 : 1700);
}
const send = $("#send"); send.addEventListener("click", async () => {
  const url = location.origin + location.pathname, words = "Hold still.";
  try { if (navigator.share && matchMedia("(hover: none)").matches) await navigator.share({ text: words, url }); else { await navigator.clipboard.writeText(words + " " + url); send.textContent = "Copied. Don't tell them how"; } } catch (e) { if (e.name !== "AbortError") send.textContent = url; }
});
$("#again").addEventListener("click", () => {                // somebody else comes over the hill
  const was = wait.who; let w; do w = new Wait({ night: false }); while (w.who === was); if (night && was !== "lumenmoth") w = new Wait({ night }); wait = w; hand.px = null;
  $("#end").classList.remove("on"); $("#end").hidden = true; document.title = TITLE; $("#hold").classList.remove("off"); hush(6000); $("#hold").focus({ preventScroll: true });
  drawn ? fetchIt(wait.who).then(() => drawn.restart()) : 0;
});

// ---------------------------------------------------------------- the picture
let fetchIt = async () => {};
async function draw() {
  const [{ Stage, loadDragon, camera, M, rad, lerp, wrap, add, sub }, { Land, Faces, smooth }, { HILLSIDE, HOURS }] = await Promise.all(["engine", "land", "places"].map(n => import(`${base}${n}.js`)));
  const canvas = $("canvas"), tiny = Math.min(innerWidth, innerHeight) < 600, stage = new Stage(canvas, { dpr: tiny ? 1.5 : 1.6 }), gl = stage.gl, L = HOURS[part];
  const got = {}; let d = null, id = null, tip = null, shape = null;
  fetchIt = async who => { const x = await (got[who] || (got[who] = loadDragon(gl, who, base + "dragons/"))); if (wait.who !== who) return; d = x; id = who; wait.swapped = false; measure(); };
  function measure() {                                       // where its nose is, in its own sixteenths
    const h = d.bones.findIndex(b => b[0] === "head"), c = d.cubes.filter(c => c[0] === h).sort((a, b) => a[5] - a[2] - b[5] + b[2])[0];
    shape = { head: h, nose: [-(c[3] + c[6] / 2), c[4] + c[7] * .35, c[5]], k: 1.5 / 16 * SIZE[id], off: [-1, 2.2] };
  }
  const [land] = await Promise.all([new Promise(ok => setTimeout(() => ok(new Land(stage, HILLSIDE, { small: tiny, light: L })), 30)), fetchIt(wait.who)]);
  const glove = arm(gl, Faces), eye = [0, land.soft(0, 0) + 1.42, 0];
  const now = { u: 54, walk: 0, v: 0, sit: 0, sleep: 0, start: 0, look: [0, 0], neck: 0, touch: -1, wake: 0, at: [0, 0, 0], stand: 0, view: null, tilt: 0, lift: 0 };
  let t = 0, last = performance.now(), slowed = 0, frames = 0, spent = 0;

  function pose(dt) {
    const s = shape, target = along(wait.c), fast = wait.gone >= 0 ? 4.2 : wait.easy ? 4.4 : 3, narrow = clamp((1.15 - innerWidth / innerHeight) / .5, 0, 1);
    const want = wait.gone >= 0 ? 58 : target, v = clamp((want - now.u) * 3, -fast, now.start > .2 || wait.gone >= 0 ? fast : 2.2); now.v = lerp(now.v, v, 1 - Math.exp(-dt * 5)); now.u = Math.max(0, now.u + now.v * dt);
    const pace = Math.abs(now.v) / (2.6 * SIZE[id]), going = smooth(.06, .3, pace); now.walk -= Math.sign(now.v) * dt * clamp(pace, .5, 1.7);
    const sitting = wait.c > 24 && wait.c < 37.4 && Math.abs(now.v) < .3 && now.u > 15 && now.start < .1; now.sit += clamp((sitting ? 1 : 0) - now.sit, -dt * 1.6, dt * .8); now.sleep += clamp((now.wake > 1.6 ? 1 : 0) - now.sleep, -dt * .55, dt * 9); now.wake = Math.max(0, now.wake - dt); now.start = Math.max(0, now.start - dt * .8);
    // the end of the path is your hand, and it comes in a little from the side
    const aim = [hold.at[0], 0, hold.at[2] - .05], az = lerp(lerp(33, 20, narrow), lerp(8.5, 3.5, narrow), smooth(0, 15, now.u)) * rad, far = now.u + 2.6, near = smooth(6, .5, now.u), o = s.off, x = aim[0] + lerp(Math.sin(az) * far, Math.sin(az) * now.u - o[0], near), z = aim[2] + lerp(-Math.cos(az) * far, -Math.cos(az) * now.u - o[1], near);     // for the last few steps it's the nose that has to arrive
    now.stand = lerp(now.stand || land.soft(x, z), land.soft(x, z), 1 - Math.exp(-dt * 7)); now.at = [x, now.stand, z];
    now.side = lerp(now.side ?? .9, now.wake > 0 || now.u < 5 ? 0 : wait.c < 11 && !wait.easy ? .95 : now.sit > .2 ? .42 : going > .3 ? 0 : .3, 1 - Math.exp(-dt * 1.5));
    const face = Math.PI - az + now.side;                // side on while it isn't sure
    // where it's looking: mostly at you, sometimes at anything else, and always at a hand that moves
    const jumpy = clamp(1.4 - (wait.t - wait.lastMove), 0, 1), bored = smooth(.25, .7, Math.sin(t * .37 + 1) * .6 + Math.sin(t * .83) * .5) * (1 - jumpy) * smooth(3, 9, now.u) * (1 - going);
    const to = sub(eye, now.at), yaw = wrap((Math.atan2(-to[0], -to[2]) - face) / rad), close = smooth(2.2, 0, now.u), n = NECK[id] + 1, q = 1 - Math.exp(-dt * (jumpy > .5 ? 9 : 2.6));
    now.look[0] = lerp(now.look[0], clamp(yaw, -72, 72) * (1 - bored) * (1 - close) + Math.sin(t * .23 + 2) * 46 * bored + close * (narrow > .5 ? -24 : -12), q);
    now.look[1] = lerp(now.look[1], -4 * jumpy - now.start * 16 + bored * 14 * Math.sin(t * .31) + now.neck * n, q);
    const tw = {}, turn = [-now.look[1] / n, -now.look[0] / n, 0]; ["neck", "neck2", "neck3"].slice(0, id === "twinstorm" ? 2 : NECK[id]).forEach(b => tw[b] = turn); tw.head = turn; tw.head2 = turn;
    const up = 1 - now.sleep, still = 1 - Math.max(now.sit, going * (1 - now.sit)), layers = [["idle", t, still * up], ["walk", 1000 + now.walk, going * (1 - now.sit) * up], ["sit", t, now.sit * up], ["sleep", t, now.sleep]];
    if (now.touch >= 0) { now.touch += dt; if (now.touch < 3.2) layers.push(["nuzzle", now.touch, 1]); }
    if (now.sleep < .5) layers.push(["blink", t, 1]);
    d.pose(layers, tw);
    const model = M.place(now.at, face, 0, 0, s.k), p = through(model, through(d.mats[s.head], s.nose)), ease = 1 - Math.exp(-dt * 5);
    s.off = [lerp(o[0], p[0] - now.at[0], ease), lerp(o[1], p[2] - now.at[2], ease)]; s.at = p; s.model = model;
    // close to, it brings its nose to the height of your hand, and your hand comes up to meet it
    const off = p[1] - (hold.at[1] + .09) - now.u * .16; now.neck = clamp(now.neck - (now.u < 6 && now.sleep < .5 ? off * dt * 40 * smooth(6.5, 1, now.u) : now.neck * dt * 2), -26, 12);
    return model;
  }
  const hold = { at: [.27, 1, -1.4] };
  function reach(dt) {
    const narrow = clamp((1.15 - innerWidth / innerHeight) / .5, 0, 1), k = 1 - Math.exp(-dt * 11), near = smooth(3, .2, now.u); hand.x = lerp(hand.x, hand.tx, k); hand.y = lerp(hand.y, hand.ty, k);
    now.lift = lerp(now.lift, near * clamp((shape.at ? shape.at[1] - .1 : 0) - (eye[1] - .34), -.42, .16), 1 - Math.exp(-dt * 2));
    const amt = lerp(1, .35, near), wrist = [lerp(.31, .15, narrow) + hand.x * .1 * amt, eye[1] - .47 + hand.y * .06 * amt + Math.sin(t * 1.5) * .006 + now.lift, -1.16 + Math.sin(t * .9) * .004];
    hold.palm = M.place(wrist, (3 - hand.x * 9) * rad, (27 + hand.y * 6 - near * 5) * rad, (-4 + hand.x * 5) * rad, .044); hold.arm = M.place(wrist, (12 - hand.x * 5) * rad, (40 + hand.y * 3) * rad, 0, .044);
    hold.at = through(hold.palm, [0, .8, -6.6]);
  }
  function view(dt) {
    const wide = innerWidth / innerHeight, narrow = clamp((1.15 - wide) / .5, 0, 1), fov = lerp(43, 58, narrow), near = smooth(9, 0, now.u), h = add(now.at, [0, 1.5 * SIZE[id], 0]), a = Math.atan2(h[0], -h[2]);
    const mid = shape.at ? add(through(shape.model, through(d.mats[shape.head], [0, shape.nose[1] + 2, shape.nose[2] + 9])), [0, 0, 0]) : h, face = [lerp(hold.at[0], mid[0], .72), lerp(hold.at[1], mid[1], .62), lerp(hold.at[2], mid[2], .72)], off = sub(face, eye);     // its face, and a bit of your hand
    const yaw = lerp(lerp(.2 * rad, a * .75, narrow), Math.atan2(off[0], -off[2]) - lerp(15, 0, narrow) * rad, near) + hand.x * .012, pitch = lerp(lerp(5.4, 4, narrow) * rad, Math.min(Math.atan2(off[1], Math.hypot(off[0], off[2])) + lerp(1, 5, narrow) * rad, Math.atan2(hold.at[1] - eye[1], 1.5) + fov * .38 * rad), near) + hand.y * .006;
    now.low = lerp(now.low || 0, narrow * (now.touch >= 0 ? -.2 : 0), calm.matches ? 1 : 1 - Math.exp(-dt * 1.2)); const w = [yaw, pitch]; now.view = now.view ? now.view.map((q, i) => lerp(q, w[i], 1 - Math.exp(-dt * 1.7))) : w; const [y, p] = now.view, bob = calm.matches ? 0 : Math.sin(t * 1.5) * .005;
    return camera(stage, add(eye, [0, bob, 0]), add(eye, [Math.sin(y) * Math.cos(p), Math.sin(p) + bob, -Math.cos(y) * Math.cos(p)]), fov, 0, [0, now.low]);
  }
  function show(dt) {
    reach(dt); const model = pose(dt), cam = view(dt); land.t = t;
    land.draw(cam, [{ d, model, at: now.at, size: SIZE[id] }], [{ mesh: glove.palm, model: hold.palm }, { mesh: glove.arm, model: hold.arm }]);
    const c = (q => { const w = cam.vp[3] * q[0] + cam.vp[7] * q[1] + cam.vp[11] * q[2] + cam.vp[15]; return [(cam.vp[0] * q[0] + cam.vp[4] * q[1] + cam.vp[8] * q[2] + cam.vp[12]) / w, (cam.vp[1] * q[0] + cam.vp[5] * q[1] + cam.vp[9] * q[2] + cam.vp[13]) / w, w]; })(add(now.at, [0, 1.3 * SIZE[id], 0]));
    hand.on = hand.px !== null && Math.hypot(hand.px - (c[0] * .5 + .5) * innerWidth, hand.py - (.5 - c[1] * .5) * innerHeight) < Math.max(34, 1.5 * SIZE[id] / c[2] * innerHeight * 1.2);
  }
  function frame() {
    if (left !== null) { last = performance.now(); requestAnimationFrame(frame); return; }
    const n = performance.now(), real = Math.min(.5, (n - last) / 1000), dt = Math.min(.05, real); last = n; t += dt;
    if (d && wait.who === id) { if (now.wake <= 0) wait.tick(real, hand.on); if (wait.gone < 0 && wait.swapped) fetchIt(wait.who); if (wait.done && now.touch < 0) now.touch = 0; } else if (wait.who !== id) fetchIt(wait.who);
    sayAll(); show(dt);
    frames++; spent += real; if (spent > 1.5) { if (spent / frames > 1 / 38 && slowed < 3 && t > 3) { slowed++; stage.max = Math.max(.7, stage.max * .8); } frames = spent = 0; }      // an old laptop gets a smaller picture rather than a slow one
    requestAnimationFrame(frame);
  }
  // four pictures, for people who'd rather things didn't move
  let stageWas = -1;
  function still() {
    if (left !== null) return; const n = performance.now(); if (d && wait.who === id) wait.tick(Math.min(.5, (n - last) / 1000), false); else fetchIt(wait.who).then(() => stageWas = -1); last = n; sayAll();
    const c = wait.c, k = wait.done ? 3 : c < 22 ? 0 : c < 40 ? 1 : 2; if (k === stageWas && !still.again) return; stageWas = k; still.again = false; if (!d) return;
    t = [2.2, 2, 3, 3][k]; Object.assign(now, { u: [37.5, 21, 3.6, 0][k], v: 0, sit: k === 1 ? 1 : 0, view: null, wake: 0, sleep: 0, start: 0, look: [0, 0], neck: 0, touch: -1, stand: 0, lift: 0 });
    const c0 = wait.c, l = [wait.lastMove]; wait.c = [8, 30, 48, 56][k]; for (let i = 0; i < 40; i++) { now.sit = k === 1 ? 1 : 0; reach(.05); pose(.05); t = [2.2, 2, 3, 3][k]; } wait.c = c0; wait.lastMove = l[0]; if (k === 3) now.touch = 1; now.view = null; show(0);
  }
  drawn = {
    startle() { now.start = Math.min(1, now.start + 1); if (wait.scares === 1) ear.play(wait.who + "_call", .22, 1.12); },
    arrive(slept) { now.u = wait.gone >= 0 ? 58 : along(wait.c); now.v = 0; now.stand = 0; now.view = null; now.sit = wait.c > 24 && wait.c < 37 ? 1 : 0; now.wake = slept && !wait.done ? 4.2 : 0; now.sleep = now.wake ? 1 : 0; now.start = 0; if (slept) ear.play("snore", .5); last = performance.now(); stageWas = -1; },
    restart() { Object.assign(now, { u: 54, v: 0, touch: -1, sit: 0, sleep: 0, neck: 0, stand: 0 }); stageWas = -1; }
  };
  if (wait.c > 0) drawn.arrive(wait.slept);
  if (calm.matches) { still(); setInterval(still, 250); addEventListener("resize", () => still.again = true); } else requestAnimationFrame(frame);
  requestAnimationFrame(() => requestAnimationFrame(() => { document.body.classList.add("live"); begin(); }));
}

const through = (m, p) => [0, 1, 2].map(i => m[i] * p[0] + m[4 + i] * p[1] + m[8 + i] * p[2] + m[12 + i]);
function arm(gl, Faces) {                                         // an open hand, palm up, and a sleeve. Nothing in it
  const P = new Faces(1 << 10), A = new Faces(1 << 8), skin = 0xb57d58, palm = 0xcf9b74, b = (x0, y0, z0, x1, y1, z1, c) => P.box(x0, y0, z0, x1, y1, z1, c);
  b(-2.5, -1.5, -4.4, 2.5, 0, .4, palm); b(-2.5, -1.4, -4, -1.5, .4, 0, skin); b(1.6, -1.4, -3, 2.5, .5, .2, skin);
  [[-2.45, 2.8], [-1.2, 3.6], [.05, 3.4], [1.3, 2.7]].forEach(([x, l], i) => { b(x, -1.35, -4.4 - l * .55, x + 1.1, -.2, -4.4, i % 2 ? skin : 0xc28d68); b(x + .04, -1.05, -4.4 - l, x + 1.06, .15, -4.4 - l * .55, palm); });
  b(2.3, -1.2, -2.7, 3.5, .15, -.5, skin); b(3, -.9, -4.5, 4.1, .4, -2.4, palm);
  A.box(-1.9, -1.9, -.4, 1.9, 1.5, 3, skin); A.box(-2.9, -2.9, 2.4, 2.9, 2.5, 4.2, 0x4a3829); A.box(-2.7, -2.7, 4.2, 2.7, 2.3, 22, 0x66755a);
  return { palm: P.send(gl), arm: A.send(gl) };
}

if (ask.has("flat")) document.body.classList.add("flat");
else await draw().catch(e => { console.warn("No live hill here, there's a picture instead:", e.message); document.body.classList.add("flat"); });
if (document.body.classList.contains("flat")) { const p = $(".photo"); p.src = base + "img/hand.jpg"; p.alt = "In the snow, someone holds out an empty hand and looks away while an ice dragon with antlers leans its head down towards them"; p.hidden = false; $("#again").hidden = true; begin(); let last = performance.now(); setInterval(() => { const n = performance.now(); if (left === null) { wait.tick(Math.min(.5, (n - last) / 1000)); sayAll(); } last = n; }, 250); wait.who = "rimeback"; }      // that's who's in the picture
if (document.hidden) leave();
