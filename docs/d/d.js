// Somebody's dragon, on the sort of ground it comes from. Who it is comes out of the address (read.js), the words are the game's own (words.json).
// The words come first and don't wait for the picture, and if the picture never comes they're still here.
import { read, SPECIES } from "./read.js";

const $ = q => document.querySelector(q), base = new URL("../site/", import.meta.url).href, calm = matchMedia("(prefers-reduced-motion: reduce)").matches;
const SIZE = { nightglide: 1, cinderhorn: 1.25, tidewyrm: 1.1, rimeback: 1.05, twinstorm: 1, thornquill: .9, duneskate: 1.1, mirehood: 1.15, lumenmoth: .95 };      // DragonSpecies.java
const NECK = { nightglide: 2, cinderhorn: 1, tidewyrm: 3, rimeback: 3, twinstorm: 1, thornquill: 1, duneskate: 1, mirehood: 3, lumenmoth: 1 };

// ---------------------------------------------------------------- what the page says. All of it goes in as text, never as anything else
function picture() { const p = $(".photo"); p.src = base + "img/nine.jpg"; p.alt = "The nine kinds of dragon on a green hill at sunset, six on the ground and three in the air"; p.hidden = false; document.body.classList.add("flat", "read"); }
const words = await fetch(base + "words.json").then(r => { if (!r.ok) throw new Error(r.status); return r.json(); }).catch(e => { $("#line").textContent = "It's out at the moment. Try again in a bit."; picture(); throw e; });
const sent = read(location.hash, words), known = !!(sent && sent.id), it = known ? sent : { id: SPECIES[Math.floor(Math.random() * SPECIES.length)], diary: [] };
const kind = words.species[it.id], name = sent && sent.name;
addEventListener("hashchange", () => location.reload());     // another one came
function tell() {
  const h = $("#name"), title = name || (known || !sent ? "A " + kind : "Somebody's dragon"), widest = Math.max(...title.split(" ").map(w => [...w].length));
  h.textContent = title; h.classList.toggle("other", !/^[ !"&'()+,\-.\/0-9:?A-Za-z\u2013\u2014\u2018\u2019\u201c\u201d\u2026]*$/.test(title)); h.classList.toggle("long", widest > 9 && widest < 16 || title.length > 16); h.classList.toggle("huge", widest > 15);
  if (known) {
    const coat = words.coat[it.id][it.coat || Object.keys(words.coat[it.id])[0]]; const on = it.marks.map(([k, c]) => `${words.shade[c]} ${words.marks[k]}`).join(" and "); $("#kind").textContent = coat + " " + kind + (on && ", " + on);
    const say = [it.growth === undefined ? "" : words.age[Math.min(3, Math.floor(it.growth * 4))], it.temper ? words.temper[it.temper] : ""].filter(Boolean); $("#line").textContent = say.join(" "); $("#line").hidden = !say.length;
    let was = 0; for (const m of it.diary) {
      const li = document.createElement("li"), day = document.createElement("b"), [a, b] = words.diary[m.key].split("{name}"); if (m.day && m.day !== was) { was = m.day; day.textContent = "Day " + m.day; li.append(day); }
      li.append(a); if (b !== undefined) { const n = document.createElement("bdi"); n.textContent = name || "one that suits it"; li.append(n, b); } $("#diary").append(li);
    }
    $("#diary").hidden = !it.diary.length; $("#by").textContent = (name ? "Named" : "Sent") + " by somebody who plays Skyborne Dragons."; $("#by").hidden = false;
    document.title = name ? `${name}, a ${kind}` : `Somebody's ${kind}`;
  } else {
    $("#kind").hidden = true; document.title = sent ? title : "Somebody's dragon";
    $("#line").textContent = sent ? `This page hasn't learned to draw ${name ? "this one" : "that one"} yet. Here's a ${kind} in the meantime.` : `When somebody sends you their dragon, this is where it turns up. For now there's a ${kind}.`;
  }
  $("canvas").setAttribute("aria-label", `${name && known ? name + ", a" : "A"} ${kind}, standing where it comes from. The arrow keys take you round it`); document.body.classList.add("read");
}
tell();

// ---------------------------------------------------------------- one roar, and only if somebody asks
let ctx; const got = {};
async function play(n, vol, rate = 1) {
  try {
    ctx ||= new (window.AudioContext || window.webkitAudioContext)(); ctx.resume(); const b = await (got[n] ||= fetch(`${base}sound/${n}.mp3`).then(r => r.arrayBuffer()).then(b => ctx.decodeAudioData(b)));
    const s = ctx.createBufferSource(), g = ctx.createGain(); s.buffer = b; s.playbackRate.value = rate; g.gain.value = vol; s.connect(g).connect(ctx.destination); s.start();
  } catch { /* it opens its mouth, at least */ }
}

// ---------------------------------------------------------------- and there it is
async function draw() {
  const [{ Stage, loadDragon, dress, camera, M, rad, clamp, lerp, wrap, hex }, { Land, smooth }, { HOMES }] = await Promise.all(["engine", "land", "places"].map(n => import(`${base}${n}.js`)));
  const canvas = $("canvas"); canvas.hidden = false; const tiny = Math.min(innerWidth, innerHeight) < 600, stage = new Stage(canvas, { dpr: tiny ? 1.5 : 1.6 }), id = it.id, place = HOMES[id];
  const [land, d] = await Promise.all([new Promise(ok => setTimeout(() => ok(new Land(stage, place, { small: tiny })), 30)), loadDragon(stage.gl, id, base + "dragons/")]);
  const small = it.growth !== undefined, grown = small ? .32 + .6 * it.growth : 1, size = SIZE[id] * grown, look = { coat: Math.max(0, d.coats.indexOf(it.coat || "")), wear: it.cloth && !small ? 1 : 0, cloth: it.cloth ? hex(it.cloth) : undefined };
  if (it.marks && it.marks.length) await dress(d, look.coat, it.marks).catch(() => {});   // without them it's still itself
  const heads = ["head", "head2"].map(n => d.bones.findIndex(b => b[0] === n)).filter(i => i >= 0), big = small ? 1.5 - .45 * it.growth : 1; if (small) d.anims._head = [1, 1, Object.fromEntries(heads.map(i => [i, [0, 0, [0, big, big, big]]]))];
  const temper = it.temper, shy = temper === "shy", lazy = temper === "lazy", n = NECK[id] + 1, first = (place.turn || 0) * rad, home = first + 145 * rad, off = first + 20 * rad;
  const eye = { turn: 0, tilt: 11, spin: 0, held: false, moved: 0 }, me = { back: shy ? 1 : 0, face: home, walk: 0, going: 0, look: [0, 0], bother: shy ? 2.5 : 0, sleep: lazy ? 1 : 0, sit: 0, awake: 0, once: null, since: 0, hush: 1, next: 4, neck: 0, slide: null };
  // the page takes up the left of a wide window and the bottom of a tall one, and what's left over is for the dragon
  let card, beside, free, page; const measure = () => { card = $("article").getBoundingClientRect(); beside = card.width < innerWidth * .75; free = (innerWidth - card.right) / innerHeight; page = beside ? 0 : card.height / innerHeight; }; measure(); new ResizeObserver(measure).observe($("article"));
  addEventListener("resize", () => { measure(); me.slide = null; });       // a new window, so start again where it fits
  const part = new Set(heads); d.bones.forEach((b, i) => part.has(b[1]) && part.add(i)); const skull = d.cubes.filter(c => part.has(c[0]));
  function peek(cam, model) {                                // where its head is on the screen, horns and all: left, top, right, bottom
    const v = cam.vp, o = [1e9, 1e9, -1e9, -1e9];
    for (const c of skull) { const m = M.mul(model, d.mats[c[0]]); for (let i = 0; i < 8; i++) {
      const p = [-(c[3] + (i & 1 ? c[6] : 0)), c[4] + (i & 2 ? c[7] : 0), c[5] + (i & 4 ? c[8] : 0)], w = [0, 1, 2].map(k => m[k] * p[0] + m[4 + k] * p[1] + m[8 + k] * p[2] + m[12 + k]), z = v[3] * w[0] + v[7] * w[1] + v[11] * w[2] + v[15];
      const x = ((v[0] * w[0] + v[4] * w[1] + v[8] * w[2] + v[12]) / z * .5 + .5) * innerWidth, y = (.5 - (v[1] * w[0] + v[5] * w[1] + v[9] * w[2] + v[13]) / z * .5) * innerHeight; o[0] = Math.min(o[0], x); o[1] = Math.min(o[1], y); o[2] = Math.max(o[2], x); o[3] = Math.max(o[3], y);
    } } return o;
  }
  let t = calm ? 2 : 0, last = performance.now(), frames = 0, spent = 0, slowed = 0;

  function live(dt) {
    t += dt; me.since += dt; me.bother = Math.max(0, me.bother - dt); me.awake = Math.max(0, me.awake - dt);
    if (!eye.held) { eye.turn += eye.spin * dt; eye.spin *= Math.exp(-dt * 2.6); }
    // a shy one keeps to the back until it has been left alone for a bit
    const want = shy && me.bother > 0 ? 1 : 0, step = clamp((want - me.back) * 4, -1, 1) * dt * (want ? .42 : .24), was = me.back; me.back = clamp(me.back + step, 0, 1); const moving = Math.abs(me.back - was) > dt * .03; me.going += ((moving ? 1 : 0) - me.going) * (1 - Math.exp(-dt * 6)); if (moving) me.walk += dt * (want ? 1.35 : .85) / Math.max(.6, grown);
    const side = me.back > .6 && !moving ? first + 232 * rad : home, face = moving ? off + (step > 0 ? 0 : Math.PI) : side; me.face += wrap((face - me.face) / rad) * rad * (1 - Math.exp(-dt * 2.6));
    const asleep = lazy && me.awake <= 0 ? 1 : 0; me.sleep += clamp(asleep - me.sleep, -dt * .9, dt * .5); me.sit += clamp((lazy && me.awake > 0 && me.awake < 26 && !me.once ? 1 : 0) - me.sit, -dt * 1.4, dt * .7);
    if (temper === "playful" && !me.once && t > me.next) { once(["shake", "stretch", "nuzzle"][Math.floor(Math.random() * 3)], 1); me.next = t + 7 + Math.random() * 5; }
    if (!temper && !me.once && t > me.next + 6) { once("stretch", 1); me.next = t + 16; }
  }
  function once(what, hush) { me.once = what; me.since = 0; me.hush = hush; }

  function show(dt) {
    const narrow = beside ? 0 : 1, k = 1.75 / 16 * size, from = [Math.sin(off) * -5.4 * me.back, 0, -Math.cos(off) * 5.4 * me.back], at = [from[0], land.soft(from[0], from[2]), from[2]];
    // you, going round it
    const far = (beside ? Math.max(id === "rimeback" ? 10.8 : 9.4, (NECK[id] > 2 ? 9.6 : 8.4) / free) : Math.max(12.4, 6 / Math.max(.3, 1 - page))) * (.34 + .66 * size), tied = lerp(.45, .8, narrow), a = first + eye.turn * rad + (calm ? 0 : Math.sin(t * .13) * .05), e = eye.tilt * rad, mid = [at[0] * tied, at[1] * tied + 1.75 * size, at[2] * tied], p = [mid[0] + Math.sin(a) * Math.cos(e) * far, mid[1] + Math.sin(e) * far - .2, mid[2] + Math.cos(a) * Math.cos(e) * far]; p[1] = Math.max(p[1], land.soft(p[0], p[2]) + .55 + .4 * size);
    const cam = camera(stage, p, mid, lerp(42, 50, narrow), 0, beside ? [card.right / innerWidth, -.04] : [0, page * .9]);
    // it looks at you, unless there's something better to look at
    const to = [p[0] - at[0], p[1] - at[1] - 2.2 * size, p[2] - at[2]], bored = smooth(.3, .75, Math.sin(t * .31 + 2) * .6 + Math.sin(t * .73) * .5), yaw = wrap((Math.atan2(-to[0], -to[2]) - me.face) / rad), sees = Math.abs(yaw) < 118 ? 1 : 0, away = shy && me.back > .3 ? 1 : 0, still = 1 - me.sleep, q = calm ? 1 : 1 - Math.exp(-dt * 2.4);
    const l = [clamp(yaw, -74, 74) * sees * (1 - bored * .8) * (1 - away * .85) + Math.sin(t * .21 + 1) * 34 * bored, { brave: 7, greedy: -20, shy: -4 }[temper] || 0].map(v => v * still * (1 - me.going * .7)); me.look = me.look.map((v, i) => lerp(v, l[i], q));
    const turn = [-me.look[1] / n, -me.look[0] / n, 0], tw = { head: turn, head2: turn }; ["neck", "neck2", "neck3"].slice(0, id === "twinstorm" ? 2 : NECK[id]).forEach(b => tw[b] = turn);
    const up = 1 - me.sleep, layers = [["idle", t, up * (1 - Math.max(me.sit, me.going))], ["walk", me.walk, up * me.going * (1 - me.sit)], ["sit", t, up * me.sit], ["sleep", t, me.sleep]]; if (me.sleep < .5) layers.push(["blink", t, 1]);
    if (me.once) { const len = d.anims[me.once][0], w = Math.min(1, me.since * 6, (len - me.since) * 4); if (me.since > len) me.once = null; else layers.push([me.once, me.since, Math.max(0, w) * me.hush]); }
    if (small) layers.push(["_head", 0, 1]);
    d.pose(layers, tw); const model = M.place(at, me.face, 0, 0, k), h = peek(cam, model);
    // whatever it does with that neck, its head stays out from behind the page. The picture moves over at once, and takes its time going back
    const least = (a, b, lo, hi) => a < lo ? Math.min(lo - a, Math.max(0, hi - b)) : b > hi ? -Math.min(b - hi, Math.max(0, a - lo)) : 0;      // the smallest step that puts a to b between lo and hi
    const need = [least(h[0], h[2], beside ? card.right + 32 : 12, innerWidth - 12) / innerWidth * 2, -least(h[1], h[3], 16, beside ? innerHeight - 16 : card.top - 14) / innerHeight * 2];
    me.slide = me.slide && !calm ? me.slide.map((v, i) => lerp(v, need[i], 1 - Math.exp(-dt * (v * need[i] >= 0 && Math.abs(need[i]) < Math.abs(v) ? .1 : 8)))) : need;
    cam.proj[8] -= me.slide[0]; cam.proj[9] -= me.slide[1]; cam.vp = M.mul(cam.proj, cam.view);
    land.t = t; me.at = at; me.cam = cam;
    land.draw(cam, [{ d, model, at, size, ...look }]);
  }
  function frame() {
    const now = performance.now(), real = Math.min(.5, (now - last) / 1000), dt = Math.min(.05, real); last = now; if (document.hidden) { setTimeout(frame, 400); return; }
    live(dt); show(dt); frames++; spent += real; if (spent > 1.5) { if (spent / frames > 1 / 38 && slowed < 3 && t > 3) { slowed++; stage.max = Math.max(.7, stage.max * .8); } frames = spent = 0; }
    requestAnimationFrame(frame);
  }
  const again = () => { if (calm) for (let i = 0; i < 2; i++) show(0); };      // for people who'd rather things didn't move: a new picture when they ask for one

  // round it goes
  const drag = { x: 0, y: 0, t: 0 }; const poke = s => { if (shy) me.bother = Math.max(me.bother, s); };
  canvas.addEventListener("pointerdown", e => { eye.held = true; eye.moved = 0; Object.assign(drag, { x: e.clientX, y: e.clientY, t: performance.now() }); canvas.setPointerCapture(e.pointerId); canvas.classList.add("held"); });
  canvas.addEventListener("pointermove", e => { if (!eye.held) return; const dx = e.clientX - drag.x, dy = e.clientY - drag.y, now = performance.now(), one = 200 / Math.min(innerWidth, 900); eye.turn -= dx * one; eye.tilt = clamp(eye.tilt + dy * .16, 3, 42); eye.spin = lerp(eye.spin, -dx * one / Math.max(.008, (now - drag.t) / 1000), .4); eye.moved += Math.abs(dx) + Math.abs(dy); Object.assign(drag, { x: e.clientX, y: e.clientY, t: now }); again(); });
  const drop = e => { if (!eye.held) return; eye.held = false; canvas.classList.remove("held"); if (performance.now() - drag.t > 90 || calm) eye.spin = 0; if (e.type === "pointerup" && eye.moved < 8) touch(e); }; canvas.addEventListener("pointerup", drop); canvas.addEventListener("pointercancel", drop);
  addEventListener("keydown", e => { const by = { ArrowLeft: [-9, 0], ArrowRight: [9, 0], ArrowUp: [0, 4], ArrowDown: [0, -4] }[e.key]; if (!by || e.metaKey || e.ctrlKey || e.altKey || $("article").contains(document.activeElement) && by[1]) return; e.preventDefault(); if (calm) eye.turn += by[0]; else eye.spin = clamp(eye.spin + by[0] * 5, -80, 80); eye.tilt = clamp(eye.tilt + by[1], 3, 42); again(); });
  function touch(e) {                                        // a hand on it, if that's where you put it
    const v = me.cam.vp, a = [me.at[0], me.at[1] + 1.5 * size, me.at[2]], w = v[3] * a[0] + v[7] * a[1] + v[11] * a[2] + v[15], x = (v[0] * a[0] + v[4] * a[1] + v[8] * a[2] + v[12]) / w, y = (v[1] * a[0] + v[5] * a[1] + v[9] * a[2] + v[13]) / w;
    if (Math.hypot(e.clientX - (x * .5 + .5) * innerWidth, e.clientY - (.5 - y * .5) * innerHeight) > 2.6 * size / w * innerHeight) return; poke(6); if (lazy && me.sleep > .4) me.awake = 14; else if (!me.once && !shy) once("nuzzle", 1);
    if (calm && !shy) { me.sleep = 0; me.once = "nuzzle"; me.since = .9; again(); me.once = null; }
  }
  $("#roar").addEventListener("click", () => {
    if (me.once === "roar") return; const tone = small ? 1.7 - .5 * it.growth : 1;
    if (shy) { poke(7); once("shake", .7); play(id + "_call", .4, tone); }      // that's as loud as it gets
    else if (lazy && me.sleep > .4) { me.awake = 28; setTimeout(() => { once("roar", .4); play(id + "_call", .45, tone * .9); }, calm ? 0 : 1500); }
    else { if (lazy) me.awake = 28; once("roar", 1); play(id + (small ? "_call" : "_roar"), .7, tone); }
    if (calm) { if (!shy) { me.sleep = 0; me.once = "roar"; me.since = .9; } again(); me.once = null; }
  });

  if (calm) { Object.assign(me, { back: shy ? .75 : 0, bother: 0 }); if (shy) me.face = first + 232 * rad; again(); addEventListener("resize", again); } else frame();
  requestAnimationFrame(() => requestAnimationFrame(() => document.body.classList.add("live")));
}
await draw().catch(e => { console.warn("Can't draw it here, there's a picture instead:", e.message); picture(); });
