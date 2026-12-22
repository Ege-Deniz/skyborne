import { start } from "./fly.js";
import { viewer } from "./viewer.js";

const $ = (q, e = document) => e.querySelector(q), $$ = (q, e = document) => [...e.querySelectorAll(q)];
const here = new URL(".", import.meta.url).href, still = matchMedia("(prefers-reduced-motion: reduce)");

// ---------------------------------------------------------------- sound, only once you've asked for some
const audio = (() => {
  let ctx, master, wind, windG, music, on = false; const cache = {};
  const load = n => cache[n] || (cache[n] = fetch(`${here}sound/${n}.mp3`).then(r => r.arrayBuffer()).then(b => ctx.decodeAudioData(b)));
  const init = () => {
    if (ctx) return;
    ctx = new (window.AudioContext || window.webkitAudioContext)();
    master = ctx.createGain(); master.connect(ctx.destination);
    const b = ctx.createBuffer(1, ctx.sampleRate * 3, ctx.sampleRate), d = b.getChannelData(0); let p = 0;
    for (let i = 0; i < d.length; i++) { p = p * .97 + (Math.random() * 2 - 1) * .03; d[i] = p * 6 * Math.min(1, i / 4000, (d.length - i) / 4000); }
    wind = ctx.createBufferSource(); wind.buffer = b; wind.loop = true;
    const f = ctx.createBiquadFilter(); f.type = "lowpass"; f.frequency.value = 900; wind.f = f;
    windG = ctx.createGain(); windG.gain.value = 0; wind.connect(f).connect(windG).connect(master); wind.start();
  };
  const play = async (n, vol = 1, rate = 1) => { init(); ctx.resume(); const s = ctx.createBufferSource(), g = ctx.createGain(); s.buffer = await load(n); s.playbackRate.value = rate; g.gain.value = vol; s.connect(g).connect(master); s.start(); return { s, g }; };
  return {
    play, get on() { return on; },
    async set(v) { on = v; if (v) { init(); ctx.resume(); if (!music) { music = play("high_air", .5); music.then(m => m.s.loop = true); } } if (ctx) master.gain.setTargetAtTime(v ? 1 : 0, ctx.currentTime, .15); },
    wind(k) { if (windG) { windG.gain.setTargetAtTime(on ? .04 + k * k * .5 : 0, ctx.currentTime, .1); wind.f.frequency.setTargetAtTime(400 + k * 2200, ctx.currentTime, .1); } },
    quiet() { if (ctx) windG.gain.setTargetAtTime(0, ctx.currentTime, .2); if (music) { music.then(m => { m.g.gain.setTargetAtTime(0, ctx.currentTime, .4); m.s.stop(ctx.currentTime + 2); }); music = null; } on = false; },
    one(n, v) { if (ctx) master.gain.setTargetAtTime(1, ctx.currentTime, .01); play(n, v); }
  };
})();

// ---------------------------------------------------------------- how far down you are
const fall = $(".fall"), stops = $$("[data-y]");
let flyingAt = null;
function level() {
  const mid = scrollY + innerHeight * .5, tops = stops.map(s => s.offsetTop + s.offsetHeight / 2);
  let i = 0; while (i < stops.length - 1 && tops[i + 1] < mid) i++;
  const j = Math.min(i + 1, stops.length - 1), k = j === i ? 0 : Math.max(0, Math.min(1, (mid - tops[i]) / (tops[j] - tops[i])));
  let y = +stops[i].dataset.y + (stops[j].dataset.y - stops[i].dataset.y) * k;
  if (scrollY < innerHeight * .4 && flyingAt !== null) y = 268 + flyingAt;
  fall.firstElementChild.style.setProperty("--at", (320 - y) / 384); $("p", fall).style.setProperty("--at", (320 - y) / 384);
  $("b", fall).textContent = "Y " + Math.round(y); $("span", fall).textContent = stops[k > .5 ? j : i].dataset.when;
}
addEventListener("scroll", level, { passive: true }); addEventListener("resize", level); level();

// ---------------------------------------------------------------- the ground is made of blocks, so its edges are too
function edges() {
  const list = [["#noise", "#18225f"], ["#dragons", "#2f93d0"], [".more.late", "#2b1736"], ["#hollow", "#26262d"]];
  for (const [q, c] of list) {
    const n = Math.round(Math.max(18, innerWidth / 34)), s = document.createElementNS("http://www.w3.org/2000/svg", "svg"); let d = "M0 8", h = 4, seed = q.length * 7.3;
    for (let i = 0; i < n; i++) { seed = Math.sin(seed * 12.9898 + i) * 43758.5; const r = seed - Math.floor(seed); if (r < .5) h = Math.max(0, Math.min(6, h + (r < .25 ? -1 : 1) * (r < .1 || r > .4 ? 2 : 1))); d += `V${h}H${i + 1}`; }
    s.setAttribute("viewBox", `0 0 ${n} 7`); s.setAttribute("preserveAspectRatio", "none"); s.setAttribute("class", "edge"); s.setAttribute("aria-hidden", "true");
    s.innerHTML = `<path d="${d}V8Z" fill="${c}" shape-rendering="crispEdges"/>`;
    const e = $(q); if (e) { if (getComputedStyle(e).position === "static") e.style.position = "relative"; e.append(s); }
  }
  // bedrock and deep stone, sixteen squares to a block
  const c = document.createElement("canvas"); c.width = c.height = 64; const g = c.getContext("2d");
  for (let y = 0; y < 64; y++) for (let x = 0; x < 64; x++) { const b = Math.sin((x >> 4) * 91.7 + (y >> 4) * 47.3) * 43758.5, r = Math.random(), v = 36 + (b - Math.floor(b)) * 7 + (r > .86 ? 9 : r < .14 ? -7 : r * 4); g.fillStyle = `rgb(${v},${v},${v + 6})`; g.fillRect(x, y, 1, 1); }
  document.documentElement.style.setProperty("--rock", `url(${c.toDataURL()})`);
}
edges();

// ---------------------------------------------------------------- flying
const sky = $("#sky"), reins = $(".reins"), take = $("#take"), mute = $("#mute");
let ride = null, quiet = 0;
const ui = {
  fly(s) { flyingAt = s.height; if (s.mine) audio.wind(s.wind); else if (scrollY < innerHeight * .4) level(); },
  sound(n, v = 1) { if (!audio.on) return; if (n === "flap") audio.play("flap" + (1 + Math.floor(Math.random() * 3)), .55 * v, .9 + Math.random() * .2); else audio.play("flap2", .8, 1.7); },
  stop() { ride.take(false); document.body.classList.remove("flying"); document.body.style.overflow = ""; reins.hidden = true; audio.quiet(); take.focus({ preventScroll: true }); }
};
const flat = new URLSearchParams(location.search).has("flat");      // ?flat shows the page as it is where there is no 3D
if (!still.matches && !flat) start($("#flight"), here + "dragons/", ui).then(r => {
  ride = r; sky.classList.add("live"); take.hidden = $("#takenote").hidden = false; if (new URLSearchParams(location.search).has("fly")) take.click();
}).catch(e => console.warn("No live sky here, the still picture stays:", e.message));
const sound = v => { audio.set(v); mute.textContent = v ? "Sound off" : "Sound on"; mute.setAttribute("aria-pressed", String(!v)); };
take.addEventListener("click", () => {
  scrollTo({ top: 0, behavior: "instant" }); document.body.classList.add("flying"); document.body.style.overflow = "hidden"; reins.hidden = false; reins.classList.remove("quiet"); clearTimeout(quiet); quiet = setTimeout(() => reins.classList.add("quiet"), 9000);
  ride.take(true); sound(true); $("#leave").focus({ preventScroll: true }); $("#leave").blur();
});
mute.addEventListener("click", () => { sound(!audio.on); mute.blur(); });
$("#leave").addEventListener("click", ui.stop);
for (const b of $$("[data-hold]")) { b.addEventListener("pointerdown", e => { e.preventDefault(); ride.hold(b.dataset.hold, true); }); for (const n of ["pointerup", "pointercancel", "pointerleave"]) b.addEventListener(n, () => ride && ride.hold(b.dataset.hold, false)); }
$("[data-roll]").addEventListener("click", () => ride.roll(Math.random() < .5 ? 1 : -1));

// ---------------------------------------------------------------- the trailer. Without this the link simply opens the film
const film = $("#film"), reel = $("video", film);
$("#watch").addEventListener("click", e => { if (!film.showModal) return; e.preventDefault(); film.showModal(); reel.play().catch(() => {}); });
$(".shut", film).addEventListener("click", () => film.close());
film.addEventListener("click", e => { if (e.target === film) film.close(); });
film.addEventListener("close", () => { reel.pause(); $("#watch").focus({ preventScroll: true }); });

// ---------------------------------------------------------------- the nine
const SPECIES = [
  ["nightglide", "Nightglide", "A curious cat with bat wings. The fastest of them, and you rarely hear it coming.", "a bolt of plasma that bursts", "forests and the open night", "can't stand a mess, and puts what's lying about into the nearest chest", { "": "Midnight", ashwing: "Ashwing", duskrose: "Duskrose", mosslight: "Mosslight", moonpale: "Moonpale" }],
  ["cinderhorn", "Cinderhorn", "A walking boulder, and a grump. Slow, heavy and very hard to upset, except that it's always upset.", "lava", "badlands, savanna and the Nether", "breathes on the furnace; it's quicker", { "": "Basalt", ochre: "Ochre", rust: "Rust", slate: "Slate", soulfire: "Soulfire" }],
  ["tidewyrm", "Tidewyrm", "A sea serpent that never quite stops swaying. It doesn't stop at the water, either: it flies on underneath.", "scalding steam", "oceans, beaches and rivers", "waters the garden", { "": "Lagoon", coral: "Coral", kelp: "Kelp", abyss: "Abyss", pearl: "Pearl" }],
  ["rimeback", "Rimeback", "An old king with antlers. Slow, calm, head held high, and the widest wings of the nine.", "frost", "snowy plains and cold forests", "goes fishing, and keeps the trough full", { "": "Snowfall", stormcloud: "Stormcloud", fawn: "Fawn", glacier: "Glacier", aurora: "Aurora" }],
  ["twinstorm", "Twinstorm", "Two heads and one long argument. Flies fastest in the middle of a thunderstorm.", "lightning that jumps from one to the next", "windswept hills and mountains", "sleeps one head at a time; the other one's on guard", { "": "Thunderhead", verdigris: "Verdigris", dustdevil: "Dustdevil", nightstorm: "Nightstorm", sunstorm: "Sunstorm" }],
  ["thornquill", "Thornquill", "A puppy with a back full of needles. Small, round, delighted to see you, and it bounces.", "a fan of spines", "plains and open hills", "rolls in the vegetables, which seems to help", { "": "Meadow", autumn: "Autumn", berry: "Berry", cactus: "Cactus", blossom: "Blossom" }],
  ["duneskate", "Duneskate", "A shadow over the dunes. At rest it's only two eyes in the sand, and the ones on its wings aren't real.", "a blast of sand", "deserts", "digs, looks at what it found, and brings you some of it", { "": "Dune", redrock: "Redrock", saltpan: "Saltpan", oasis: "Oasis", mirage: "Mirage" }],
  ["mirehood", "Mirehood", "A swamp crocodile with a cobra's hood and a small garden on its back. The hood goes up when it's cross, when it's pleased, and when it rains.", "a cloud of spores", "swamps and jungles", "sits somewhere damp until there are mushrooms", { "": "Bog", peat: "Peat", lily: "Lily", blackwater: "Blackwater", wisp: "Wisp" }],
  ["lumenmoth", "Lumenmoth", "Four painted wings, a fur collar and a lantern for a tail. It weighs about as much as a good idea.", "too much light", "cherry groves, meadows and birch woods", "does the flowers, and looks in on the bees", { "": "Luna", rosy: "Rosy", bark: "Bark", bluebell: "Bluebell", midnight_sun: "Midnight Sun" }]
];
const DOT = { nightglide: ["#2a2d44", "#8d8f98", "#a5627c", "#4a6a4c", "#dfe3f0"], cinderhorn: ["#4c3a34", "#c08a3a", "#9a4a2c", "#59626c", "#2f6d74"], tidewyrm: ["#1f7f8c", "#e2846c", "#5f7f3a", "#1c2c5c", "#e8e2ea"], rimeback: ["#e8eefa", "#6c7690", "#b48a62", "#8cc4ea", "#8adfc0"], twinstorm: ["#3c3a5c", "#4c8c7c", "#b88c54", "#1c1c34", "#eec04c"], thornquill: ["#6ca43c", "#c4702c", "#8c3464", "#3c7c5c", "#f0a4c0"], duneskate: ["#d8a468", "#b4553a", "#e8e0d4", "#4ca094", "#a88cc8"], mirehood: ["#56682f", "#5c4430", "#7ca870", "#262c30", "#9cd0a4"], lumenmoth: ["#b8dca4", "#f0a0b0", "#8c7050", "#6c7cd0", "#f0b440"] };
const names = $(".names"), about = $(".about"), acts = $(".acts");
let view = null, sel = 0;
SPECIES.forEach(([id, name], i) => { const b = document.createElement("button"); b.textContent = name; b.role = "tab"; b.setAttribute("aria-selected", "false"); b.tabIndex = i ? -1 : 0; b.addEventListener("click", () => pick(i, true)); names.append(b); });
names.addEventListener("keydown", e => { const k = { ArrowDown: 1, ArrowRight: 1, ArrowUp: -1, ArrowLeft: -1 }[e.key]; if (k) { e.preventDefault(); pick((sel + k + 9) % 9, true); names.children[sel].focus(); } });
const press = a => $$("button", acts).forEach(b => b.setAttribute("aria-pressed", String(b.dataset.act === a)));
async function pick(i, asked) {
  sel = i; const [id, name, who, breath, home, job, coats] = SPECIES[i];
  [...names.children].forEach((b, j) => { b.setAttribute("aria-selected", String(j === i)); b.tabIndex = j === i ? 0 : -1; });
  $("h3", about).textContent = name; $(".who", about).textContent = who;
  $("dl", about).innerHTML = [["Breathes", breath], ["Lives in", home], ["At home it", job]].map(([a, b]) => `<div><dt>${a}</dt><dd>${b}</dd></div>`).join("");
  const box = $(".coats", about); box.replaceChildren(); press("");
  if (!view) return;
  const d = await view.warm(id), order = Object.keys(coats);
  if (sel !== i) return;
  order.forEach((c, j) => { const b = document.createElement("button"); b.innerHTML = `<i style="--c:${DOT[id][j]}"></i>${coats[c]}`; b.setAttribute("aria-pressed", String(!j)); b.addEventListener("click", () => { view.coat(d.coats.indexOf(c)); $$("button", box).forEach(x => x.setAttribute("aria-pressed", String(x === b))); }); box.append(b); });
  await view.show(id);
  if (asked) view.warm(SPECIES[(i + 1) % 9][0]);
}
acts.addEventListener("click", e => { const a = e.target.dataset.act; if (!a || !view) return; const id = SPECIES[sel][0]; if (a === "roar") { view.act("roar"); audio.one(id + "_roar", .8); press(view.doing()); } else { const now = view.doing() === a ? "idle" : a; view.act(now); press(now); if (now === "fly") audio.one(id + "_call", .7); } });
pick(0);
new IntersectionObserver((e, o) => { if (e.some(x => x.isIntersecting)) { o.disconnect(); (flat ? Promise.reject(new Error("flat")) : viewer($("#dragon"), here + "dragons/")).then(v => { view = v; pick(sel); }).catch(err => { console.warn(err.message); $("#dragon").replaceWith(Object.assign(new Image(), { id: "dragon", src: here + "img/nine.jpg", alt: "All nine dragons on a hillside at dusk", style: "object-fit:cover" })); acts.hidden = true; }); } }, { rootMargin: "900px" }).observe($("#dragons"));
