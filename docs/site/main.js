// Everything on the page is there without this file. This adds the falling, the flying and the nine you can turn round.
const $ = (q, e = document) => e.querySelector(q), $$ = (q, e = document) => [...e.querySelectorAll(q)];
const here = new URL(".", import.meta.url).href, still = matchMedia("(prefers-reduced-motion: reduce)");
const calm = still.matches || !!navigator.connection?.saveData;       // somebody who asked for less moving about, or for less to download
const flat = new URLSearchParams(location.search).has("flat");      // ?flat shows the page as it is where there is no 3D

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
    play, get on() { return on; }, wake() { init(); ctx.resume(); },
    async set(v) { on = v; if (v) { init(); ctx.resume(); if (!music) { music = play("high_air", .5); music.then(m => m.s.loop = true); } } if (ctx) master.gain.setTargetAtTime(v ? 1 : 0, ctx.currentTime, .15); },
    wind(k) { if (windG) { windG.gain.setTargetAtTime(on ? .04 + k * k * .5 : 0, ctx.currentTime, .1); wind.f.frequency.setTargetAtTime(400 + k * 2200, ctx.currentTime, .1); } },
    quiet() { if (ctx) windG.gain.setTargetAtTime(0, ctx.currentTime, .2); if (music) { music.then(m => { m.g.gain.setTargetAtTime(0, ctx.currentTime, .4); m.s.stop(ctx.currentTime + 2); }); music = null; } on = false; },
    one(n, v) { if (ctx) master.gain.setTargetAtTime(1, ctx.currentTime, .01); play(n, v); }
  };
})();

// ---------------------------------------------------------------- how far down you are
const fall = $(".fall"), stops = $$("[data-y]");
let flyingAt = null; fall.hidden = false;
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
const sky = $("#sky"), flight = $("#flight"), reins = $(".reins"), take = $("#take"), note = $("#takenote"), hush = $("#hush"), mute = $("#mute");
let ride = null, coming = null, quiet = 0, rest = calm;                // rest: when nobody's flying it, there's only the picture
const ui = {
  fly(s) { flyingAt = s.height; if (s.mine) audio.wind(s.wind); else if (scrollY < innerHeight * .4) level(); },
  sound(n, v = 1) { if (!audio.on) return; if (n === "flap") audio.play("flap" + (1 + Math.floor(Math.random() * 3)), .55 * v, .9 + Math.random() * .2); else audio.play("flap2", .8, 1.7); },
  stop() { ride.take(false); ride.pause(rest); aloft(false); audio.quiet(); show(!rest); take.focus({ preventScroll: true }); }
};
const show = on => { flight.hidden = !on; sky.classList.toggle("live", on); if (!on) { flyingAt = null; level(); } };
const aloft = on => { document.body.classList.toggle("flying", on); document.body.style.overflow = on ? "hidden" : ""; reins.hidden = !on; for (const e of $$(".skip, .bar, .hello, main > :not(#sky), footer")) e.inert = on; };   // while you're up there, Tab only finds the reins
const boot = () => coming ||= (flight.hidden = false, import("./fly.js").then(m => m.start(flight, here + "dragons/", ui)).then(r => { ride = r; show(true); }).catch(e => { flight.hidden = true; throw e; }));
const sound = v => { audio.set(v); mute.textContent = v ? "Sound off" : "Sound on"; };
take.addEventListener("click", async () => {
  audio.wake();
  if (!ride) {
    const words = take.textContent; take.textContent = "On its way"; take.setAttribute("aria-busy", "true");
    try { await boot(); } catch { take.hidden = true; note.textContent = "It can't fly here, sorry. The trailer's the next best thing."; $("#watch").focus({ preventScroll: true }); return; }
    finally { take.textContent = words; take.removeAttribute("aria-busy"); }
  }
  scrollTo({ top: 0, behavior: "instant" }); show(true); aloft(true); reins.classList.remove("quiet"); clearTimeout(quiet); quiet = setTimeout(() => reins.classList.add("quiet"), 9000);
  ride.pause(false); ride.take(true); sound(true); reins.focus({ preventScroll: true });
});
hush.addEventListener("click", () => { rest = !rest; ride.pause(rest); if (!rest) show(true); if (view) view.calm(rest); hush.textContent = rest ? "Let it fly on" : "Pause the picture"; });      // it stops where it is, wings and all
if (calm && !flat) { note.firstChild.data += "It stays where it is until you press."; take.hidden = note.hidden = false; }
else if (!flat) {
  take.hidden = note.hidden = hush.hidden = false; hush.style.visibility = "hidden";      // there from the start, so the title doesn't jump when the sky's ready. Press it early and it says it's on its way
  boot().then(() => { hush.style.visibility = ""; if (new URLSearchParams(location.search).has("fly")) take.click(); })
    .catch(e => { if (!take.hasAttribute("aria-busy")) take.hidden = note.hidden = true; hush.hidden = true; console.warn("No live sky here, the still picture stays:", e.message); });
}
mute.addEventListener("click", () => { sound(!audio.on); reins.focus({ preventScroll: true }); });      // back to the reins, or the next Space would press it again
$("#leave").addEventListener("click", ui.stop);
for (const b of $$("[data-hold]")) { b.addEventListener("pointerdown", e => { e.preventDefault(); ride.hold(b.dataset.hold, true); }); for (const n of ["pointerup", "pointercancel", "pointerleave"]) b.addEventListener(n, () => ride && ride.hold(b.dataset.hold, false)); }
$("[data-roll]").addEventListener("click", () => ride.roll(Math.random() < .5 ? 1 : -1));

// ---------------------------------------------------------------- the trailer. Without this the link simply opens the film
const film = $("#film"), reel = $("video", film);
$("#watch").addEventListener("click", e => { if (!film.showModal) return; e.preventDefault(); reel.poster = reel.dataset.poster; film.showModal(); reel.play().catch(() => {}); });
$(".shut", film).addEventListener("click", () => film.close());
film.addEventListener("click", e => { if (e.target === film) film.close(); });
film.addEventListener("close", () => { reel.pause(); $("#watch").focus({ preventScroll: true }); });

// ---------------------------------------------------------------- the nine. The words are in the page; this makes tabs of them, and puts the dragon in
const nine = $("#dragons"), herd = $("#herd"), stand = $("#dragon"), names = $(".names"), about = $(".about"), acts = $(".acts"), kinds = $$("article", about);
const title = i => $("h3", kinds[i]).textContent;
let view = null, sel = 0;
kinds.forEach((k, i) => {
  const b = document.createElement("button"); b.textContent = title(i); b.id = "tab-" + k.id;
  for (const [n, v] of [["role", "tab"], ["aria-controls", k.id], ["aria-selected", "false"]]) b.setAttribute(n, v);
  k.setAttribute("role", "tabpanel"); k.setAttribute("aria-labelledby", b.id);
  b.addEventListener("click", () => pick(i, true)); names.append(b);
});
names.addEventListener("keydown", e => {
  const k = { ArrowDown: sel + 1, ArrowRight: sel + 1, ArrowUp: sel - 1, ArrowLeft: sel - 1, Home: 0, End: kinds.length - 1 }[e.key];
  if (k !== undefined) { e.preventDefault(); pick((k + kinds.length) % kinds.length, true); names.children[sel].focus(); }
});
const press = a => $$("button", acts).forEach(b => b.setAttribute("aria-pressed", String(b.dataset.act === a)));
const reach = soft => { const b = names.children[sel]; names.scrollTo({ left: b.offsetLeft - (names.clientWidth - b.offsetWidth) / 2, behavior: soft && !still.matches ? "smooth" : "instant" }); };      // on a phone the names are a row, and the one you chose might be off the end of it
// no two alike: each time you ask, it has something else on top of its coat
let words; const marks = document.createElement("p"), other = document.createElement("button"), called = document.createElement("span"), any = a => a[Math.floor(Math.random() * a.length)];
marks.className = "marks"; other.textContent = "Give it markings"; called.setAttribute("role", "status"); marks.append(other, called);
other.addEventListener("click", async () => {
  const [e, w] = await Promise.all([import("./engine.js"), words ||= fetch(here + "words.json").then(r => r.json())]), one = any(e.MARKS), two = any(e.MARKS.filter(m => m !== one)), list = [[one, any(e.SHADES)]];
  if (Math.random() < .6) list.push([two, any(e.SHADES)]);
  await view.marks(list); called.textContent = e.marksName(list, w); other.textContent = "Another one";
});
async function pick(i, asked) {
  sel = i; const kind = kinds[i];
  [...names.children].forEach((b, j) => { b.setAttribute("aria-selected", String(j === i)); b.tabIndex = j === i ? 0 : -1; });
  kinds.forEach((k, j) => k.hidden = j !== i); press(""); reach(asked);
  if (asked) $("#whonow").textContent = title(i);
  if (!view) return;
  const d = await view.warm(kind.id), coats = $$(".coats li", kind);
  if (sel !== i) return;
  coats.forEach((li, j) => {                                 // now that there's a dragon to put it on, a coat is something you can try
    let b = $("button", li);
    if (!b) {
      b = document.createElement("button"); b.textContent = li.textContent; li.replaceChildren(b);
      b.addEventListener("click", () => { view.coat(d.coats.indexOf(li.dataset.coat)); coats.forEach(x => $("button", x).setAttribute("aria-pressed", String(x === li))); });
    }
    b.setAttribute("aria-pressed", String(!j));
  });
  $(".coats", kind).after(marks); other.textContent = "Give it markings"; called.textContent = "";
  await view.show(kind.id); view.marks([]);
  if (sel !== i) return;
  stand.setAttribute("aria-label", title(i) + ". Turn it round with the left and right arrow keys, or by dragging.");
  if (asked) view.warm(kinds[(i + 1) % kinds.length].id);
}
acts.addEventListener("click", e => { const a = e.target.dataset.act; if (!a || !view) return; const id = kinds[sel].id; if (a === "roar") { view.act("roar"); audio.one(id + "_roar", .8); press(view.doing()); } else { const now = view.doing() === a ? "idle" : a; view.act(now); press(now); if (now === "fly") audio.one(id + "_call", .7); } });

const meant = kinds.findIndex(k => "#" + k.id === location.hash);     // underwing/#rimeback goes straight to it
nine.classList.add("stage"); names.hidden = false; herd.hidden = true;
pick(Math.max(0, meant));
if (meant >= 0) { const go = () => { nine.scrollIntoView({ behavior: "instant" }); reach(); }; go(); if (document.readyState !== "complete") addEventListener("load", () => requestAnimationFrame(go)); }
new IntersectionObserver((e, o) => {
  if (!e.some(x => x.isIntersecting)) return;
  o.disconnect();
  if (!flat) stand.hidden = acts.hidden = false;
  (flat ? Promise.reject(new Error("flat")) : import("./viewer.js").then(m => m.viewer(stand, here + "dragons/"))).then(v => { view = v; v.calm(rest); pick(sel); })
    .catch(err => { console.warn(err.message); herd.hidden = false; stand.remove(); acts.hidden = true; });
}, { rootMargin: "900px" }).observe(nine);
