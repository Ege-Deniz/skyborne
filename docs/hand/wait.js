// How it makes up its mind. The rules are the mod's (DragonEntity.tickHand): hold still and it comes, stare and it stops, move and
// it backs off. Here, being on another page counts as looking away, and looking away counts double.
// Nothing in here knows about pictures, so it can be tried out with a made-up clock.

export const NEED = 56;                                      // calm seconds, start to nose
const SHOWN = 3, COMES = 12, SITS = 24, UP = 38, NEAR = 50, HERE = 54.5;
export const STEPS = [[0, 54], [SHOWN, 37.5], [COMES, 37.5], [22.5, 21], [UP, 21], [47, 3.6], [NEAR, 3.6], [NEED, 0]];     // how far off it is, in blocks, at each
export const along = c => { let i = 0; while (i < STEPS.length - 2 && STEPS[i + 1][0] <= c) i++; const [a, x] = STEPS[i], [b, y] = STEPS[i + 1], t = Math.max(0, Math.min(1, (c - a) / (b - a))); return x + (y - x) * t; };
const DAY = ["nightglide", "cinderhorn", "tidewyrm", "twinstorm", "duneskate", "mirehood"];

export class Wait {
  constructor({ who, night = false, random = Math.random } = {}) {
    this.random = random; this.night = night;
    this.who = who || (night ? "lumenmoth" : DAY[Math.floor(random() * DAY.length)]);
    this.c = 0; this.t = 0; this.scares = 0; this.stared = this.stareAll = 0; this.lastMove = -99; this.lastScare = -99; this.quiet = 0; this.told = new Set(); this.gone = -1; this.awayFor = 0; this.leftAt = null; this.cameAway = false; this.slept = false; this.easy = false; this.say = []; this.done = false;
  }
  line(key) { if (this.told.has(key)) return;                    // everything is said once at most
    this.told.add(key); this.say.push(key); }

  // the hand jerked. A twitch is forgiven; it takes a real wave to put it off
  moved(size) {
    if (this.done || this.t < 2.5) return;
    this.lastMove = this.t; if (size < 1) return;
    if (this.easy || this.gone >= 0 || this.t - this.lastScare < 2.6) return;
    this.lastScare = this.t; if (this.c < SHOWN) return;
    this.scares++;
    if (this.scares >= 4 && this.c < SITS + 4) { this.gone = this.t; this.line("gone"); return; }        // that one has had enough. Not everybody is so careful
    this.c = Math.max(SHOWN + .5, this.c > NEAR ? NEAR - 6 : this.c - 7);
    this.line(["saw", "back", "put"][Math.min(this.scares, 3) - 1]);
    if (this.scares > 5) this.easy = true;                   // and nobody is kept waiting for ever
  }

  // dt seconds with the page in front of somebody
  tick(dt, staring = false) {
    this.t += dt; if (this.done) return;
    if (this.gone >= 0) { if (this.t - this.gone > 5) { this.other("thornquill"); this.c = 0; this.line("other"); } return; }
    const since = this.t - this.lastMove, still = since > 1.1;
    if (staring && still && !this.easy && this.c > SHOWN && this.c < UP) { this.stared += dt; this.stareAll += dt; if (this.stared > 1.6) this.line("stare"); } else this.stared = Math.max(0, this.stared - dt * 2);
    const slow = this.stared > 1.6 && this.stareAll < 18 ? .4 : 1;      // after a while it decides that's just your face
    this.c = Math.min(NEED, this.c + dt * (this.easy ? 1.2 : still ? slow : this.c < SHOWN ? 1 : 0));
    const c = this.c;
    if (c > 7) this.line("watching");
    if (c > SITS + 2.5 && c < UP) this.line(this.awayFor > 3 ? "sitting" : "tip");
    if (c > UP + 5 && c < NEAR) this.line("closer");
    if (c >= NEED) { this.done = true; this.say.push("touch"); }
  }

  // seconds with nobody looking, by the clock: timers sleep when a page is out of sight
  away(sec) {
    this.t += sec; if (this.done) return;
    this.awayFor += sec; this.lastMove = -99; this.stared = 0;
    if (this.gone >= 0) this.other("thornquill");
    if (sec > 2 && this.c < COMES && !this.night && !this.easy) this.other("rimeback");       // the one that only comes when nobody is looking
    const before = this.c; this.c = Math.max(this.c, Math.min(HERE, this.c + sec * 2));
    if (before < HERE && this.c >= HERE) this.cameAway = true;
    if (sec > 200 && this.c >= HERE) this.slept = true;
  }
  // what the tab says after that long, without anything having happened yet
  news(sec) {
    if (this.done) return "touch"; const c = Math.min(HERE, this.c + sec * 2);
    return c < COMES ? "far" : c < SITS ? "coming" : c < UP ? "sits" : c < NEAR ? "closer" : c < HERE || sec < 200 ? "here" : "asleep";
  }
  other(who) { this.who = who; this.gone = -1; this.easy = who === "thornquill"; }

  // what it turns out to be like, going by how the two of you got on
  temper() { return this.slept ? "lazy" : this.who === "thornquill" ? "playful" : this.awayFor > 4 ? "shy" : this.told.has("stare") ? "brave" : this.scares ? "greedy" : ["brave", "shy", "greedy", "lazy", "playful"][Math.floor(this.random() * 5)]; }

  // on some phones a page out of sight is thrown away and loaded again, so what matters goes into the address while you're gone
  pack(now) { return [1, now.toString(36), Math.round(this.c * 10).toString(36), this.who, this.scares, this.easy ? 1 : 0].join("."); }
  static unpack(s, now, opts) {
    const p = String(s).split("."); if (p.length !== 6 || p[0] !== "1") return null;
    const at = parseInt(p[1], 36), c = parseInt(p[2], 36) / 10, gone = (now - at) / 1000;
    if (!(gone >= 0 && gone < 6 * 3600) || !(c >= 0 && c < NEED) || ![...DAY, "rimeback", "thornquill", "lumenmoth"].includes(p[3])) return null;
    const w = new Wait({ ...opts, who: p[3] }); w.c = c; w.t = 5 + c; w.scares = Math.min(9, +p[4] || 0); w.easy = p[5] === "1"; w.told = new Set(["watching"]); w.away(gone); return w;
  }
}
