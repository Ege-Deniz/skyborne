// Reads the part after the # and makes one dragon of it. It comes from a stranger, so nothing gets through that isn't on a list,
// and whatever this page doesn't know, it leaves out. FORMAT.md says what goes in, SendDragon.java puts it there.
export const SPECIES = ["nightglide", "cinderhorn", "tidewyrm", "rimeback", "twinstorm", "thornquill", "duneskate", "mirehood", "lumenmoth"];
export const LONGEST = 24;                                   // letters in a name
const own = (o, k) => typeof k === "string" && Object.prototype.hasOwnProperty.call(o, k);

function open(v) {                                           // %-codes back to letters, and a broken one doesn't spoil the rest
  v = v.replace(/\+/g, " ");
  try { return decodeURIComponent(v); } catch { return v.replace(/(?:%[0-9a-f]{2})+/gi, m => { try { return decodeURIComponent(m); } catch { return ""; } }).replace(/%[0-9a-f]?/gi, ""); }
}

/** A name is letters and nothing else: no colour codes, nothing invisible, nothing that writes backwards, no towers of accents. */
export function clean(name) {
  const s = name.normalize("NFC").replace(/\u00a7./gu, "").replace(/[\p{Z}\t\r\n]+/gu, " ").replace(/[\p{C}\u115f\u1160\u3164\uffa0]/gu, "").replace(/(\p{M}{2})\p{M}+/gu, "$1").trim();
  return [...s].slice(0, LONGEST).join("").trim();
}

/** @returns null for an address with nothing in it, otherwise {id, coat, marks, cloth, name, temper, growth, diary}, with anything missing left out */
export function read(hash, words) {
  let s = String(hash || "").replace(/^#+/, "").slice(0, 900); if (!s.trim()) return null;
  if (!s.includes("=") && /%3d/i.test(s)) s = open(s);         // some chats wrap up the whole address once more
  const got = {};
  for (const bit of s.split("&").slice(0, 24)) { const i = bit.indexOf("="), k = bit.slice(0, i).replace(/^(amp|#38);/, ""); if (i > 0 && /^[a-z]$/.test(k) && !(k in got)) got[k] = bit.slice(i + 1); }
  const word = v => open(v || "").toLowerCase().match(/^[a-z0-9_]*/)[0], out = { diary: [] };
  if (SPECIES.includes(word(got.d))) out.id = word(got.d);
  if (out.id && own(words.coat[out.id], word(got.c))) out.coat = word(got.c);
  out.marks = open(got.s || "").toLowerCase().split(",").slice(0, 2).map(m => m.split(".")).filter(([k, c]) => own(words.marks || {}, k) && own(words.shade || {}, c)).map(m => m.slice(0, 2));
  if (/^[0-9a-f]{6}(?![0-9a-f])/i.test(got.k || "")) out.cloth = "#" + got.k.slice(0, 6).toLowerCase();
  if (got.n) { const n = clean(open(got.n.slice(0, 400))); if (n) out.name = n; }
  if (own(words.temper, word(got.t))) out.temper = word(got.t);
  if (/^\d{1,2}(?!\d)/.test(got.g || "")) out.growth = parseInt(got.g, 10) / 100;
  for (const m of open(got.m || "").split(",").slice(0, 12)) {
    const [, key, day] = m.trim().match(/^([a-z0-9_]{1,40})(?:\.(\d{1,6}))?/) || [];
    if (out.diary.length < 3 && own(words.diary, key) && !out.diary.some(o => o.key === key)) out.diary.push({ key, day: day && +day > 0 ? +day : null });
  }
  return out;
}
