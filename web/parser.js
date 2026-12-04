/* Port of parser.py + cards.py helpers: natural callout -> list of actions. Needs cards.js (window.CR_CARDS). */
"use strict";
(function () {
  const CARDS = window.CR_CARDS, SLOT_PHRASES = window.CR_SLOTS;
  const SPLIT = /\b(?:then|and then|and|after that|also|next)\b|[,;.]/;
  const FILLER = new Set(["drop", "play", "put", "place", "deploy", "send", "use", "cast", "throw", "in", "the",
    "on", "at", "to", "a", "of", "it", "please", "now", "go", "my", "our"]);
  const ENEMY_WORDS = ["enemy", "enemies", "enemys", "their", "theirs", "opponent", "opponents", "opposite", "his",
    "them", "rival", "attack"];
  const OWN_WORDS = ["my", "our", "own", "mine"];
  const CENTRE_WORDS = ["middle", "center", "centre", "mid", "central", "main"];
  const MODIFIER_WORDS = new Set([...ENEMY_WORDS, ...OWN_WORDS]);
  const POS_WORDS = new Set(["left", "right", "bridge", "middle", "center", "centre", "mid", "central", "main", "king",
    "tower", "towers", "behind", "back", "front", "lane", "enemy", "enemies", "enemys", "their", "theirs", "opponent",
    "opponents", "opposite", "them", "rival", "attack", "own", "mine"]);
  const has = (w, list) => list.some(x => w.has(x));
  const wordRe = p => new RegExp("\\b" + p.replace(/[.*+?^${}()|[\]\\]/g, "\\$&") + "\\b");

  const cost = n => (CARDS[n] || [0])[0];
  const ctype = n => (CARDS[n] || [0, "T"])[1];
  const canGoAnywhere = n => ctype(n) === "S" || ctype(n) === "A";

  let PHRASES = null;
  function allPhrases() {                       // [[phrase, card]] longest first, incl. plural/singular variants
    if (PHRASES) return PHRASES;
    const out = [], owner = {};
    for (const [name, [, , aliases]] of Object.entries(CARDS))
      for (const p of [name, ...aliases]) if (!(p in owner)) { owner[p] = name; out.push([p, name]); }
    for (const [p, name] of out.slice()) {
      const v = p.endsWith("s") ? p.slice(0, -1) : p + "s";
      if (v.length > 2 && !(v in owner)) { owner[v] = name; out.push([v, name]); }
    }
    out.sort((a, b) => b[0].length - a[0].length);
    return (PHRASES = out);
  }

  // rapidfuzz-style partial_ratio: best Indel similarity of the shorter string against windows of the longer
  function lcs(a, b) {
    let prev = new Array(b.length + 1).fill(0);
    for (let i = 1; i <= a.length; i++) {
      const cur = [0];
      for (let j = 1; j <= b.length; j++) cur[j] = a[i - 1] === b[j - 1] ? prev[j - 1] + 1 : Math.max(prev[j], cur[j - 1]);
      prev = cur;
    }
    return prev[b.length];
  }
  function partialRatio(s1, s2) {
    if (!s1 || !s2) return 0;
    if (s1.length > s2.length) [s1, s2] = [s2, s1];
    const m = s1.length, n = s2.length;
    const score = sub => 200 * lcs(s1, sub) / (m + sub.length);
    let best = 0;
    for (let i = 1; i < m; i++) best = Math.max(best, score(s2.slice(0, i)), score(s2.slice(n - i)));
    for (let i = 0; i + m <= n; i++) { best = Math.max(best, score(s2.slice(i, i + m))); if (best === 100) break; }
    return best;
  }

  function findCard(seg, deck) {
    const allowed = deck ? new Set(deck) : null;
    const phrases = allPhrases().filter(([, c]) => !allowed || allowed.has(c));
    for (const [p, c] of phrases) if (wordRe(p).test(seg)) return [c, p];
    const words = seg.split(" ").filter(w => w && !FILLER.has(w) && !POS_WORDS.has(w));
    if (!words.length) return [null, null];
    const q = words.join(" ");
    let best = null, bs = -1;
    for (const [p, c] of phrases) if (p.length >= 4) { const s = partialRatio(q, p); if (s > bs) { bs = s; best = [c, p]; } }
    return bs >= 80 ? best : [null, null];
  }

  function findPosition(seg, card) {
    const w = new Set(seg.split(" ").filter(Boolean));
    const spell = card != null && canGoAnywhere(card);
    const own = has(w, OWN_WORDS);
    const enemy = !own && has(w, ENEMY_WORDS);
    const centre = has(w, CENTRE_WORDS), tower = has(w, ["tower", "towers"]), attack = enemy || (spell && !own);
    let side = w.has("left") ? "left" : w.has("right") ? "right" : null;
    if (w.has("bridge")) return `${side || "left"} bridge`;
    if (has(w, ["behind", "back"])) {
      if (w.has("king")) return "behind king";
      if (tower && side) return `behind ${side} tower`;
      return side ? `back ${side}` : "behind king";
    }
    if (w.has("king") || (tower && !side && centre)) return attack ? "enemy king" : "front king";   // centre tower = king tower
    if (tower) { side = side || "left"; return attack ? `enemy ${side} tower` : `${side} tower`; }
    if (side) return !enemy ? side : spell ? `enemy ${side} tower` : `enemy ${side}`;
    if (enemy) return spell ? "enemy king" : "enemy middle";
    return "middle";
  }

  // a full command: a play with a place word; strict = not ending on "enemy" / "their" / "my" ... (keep listening)
  function isComplete(text, deck, strict) {
    const a = parse(text, deck);
    if (!a.length) return false;
    if (a[a.length - 1].kind !== "play") return true;
    const ws = normalize(text).trim().split(/[\s,;.]+/);
    if (strict && ws.length && (MODIFIER_WORDS.has(ws[ws.length - 1]) || FILLER.has(ws[ws.length - 1]))) return false;
    return ws.some(x => POS_WORDS.has(x));
  }

  function normalize(t) {
    t = t.toLowerCase().replace(/-/g, " ").replace(/p\.e\.k\.k\.a/g, "pekka");
    return t.replace(/[^a-z ,;.]/g, " ");
  }

  function parse(text, deck) {
    const actions = [];
    for (let seg of normalize(text).split(SPLIT)) {
      seg = (seg || "").split(/\s+/).filter(Boolean).join(" ");
      if (!seg) continue;
      const w = new Set(seg.split(" "));
      if (has(w, ["cancel", "stop", "clear"])) { actions.push({ kind: "cancel" }); continue; }
      if (has(w, ["again", "repeat"]) || seg === "same") { actions.push({ kind: "repeat" }); continue; }
      if (w.has("cycle")) { actions.push({ kind: "cycle" }); continue; }
      const slot = Object.entries(SLOT_PHRASES).find(([p]) => wordRe(p).test(seg));
      if (slot) { actions.push({ kind: "play", card: null, slot: slot[1], pos: findPosition(seg.replace(slot[0], " "), null) }); continue; }
      const [card, phrase] = findCard(seg, deck);
      if (card == null) {
        const last = actions[actions.length - 1];
        if (last && last.kind === "play" && [...w].some(x => POS_WORDS.has(x)))
          actions.push({ kind: "play", card: last.card, pos: findPosition(seg, last.card) });
        continue;
      }
      actions.push({ kind: "play", card, pos: findPosition(seg.replace(new RegExp(wordRe(phrase).source, "g"), " "), card) });
    }
    return actions;
  }

  function describe(acts) {
    return acts.map(a => a.kind !== "play" ? a.kind.toUpperCase()
      : `${(a.card || (a.slot != null ? "card " + (a.slot + 1) : "?")).toUpperCase()} @ ${a.pos}`).join("  →  ") || "(no command understood)";
  }

  window.CRParser = { parse, describe, isComplete, cost, ctype, canGoAnywhere, allPhrases, partialRatio };
})();
