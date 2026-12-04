/*
 * Laptop side of the QR remote (arena page). Shows a QR code for mic.html?room=CODE; any phone that scans it - on any
 * network - speaks commands that are played here in the arena, and gets the result back (relay.js).
 */
"use strict";
(function () {
  const Q = new URLSearchParams(location.search);
  if (Q.has("embed") || !window.CRRelay || !window.CRSim) return;
  const $ = (s, el = document) => el.querySelector(s);
  let room = CRRelay.clean(Q.get("room"));
  if (!room) { try { room = CRRelay.clean(sessionStorage.getItem("crv-room")); } catch (e) { } }
  if (!room) room = CRRelay.newRoom();
  try { sessionStorage.setItem("crv-room", room); } catch (e) { }
  const me = "laptop-" + CRRelay.uid();
  const micUrl = new URL("mic.html?room=" + room, location.href).href;
  const phones = new Map();                      // phone id -> last seen
  let net = "connecting";

  const st = document.createElement("style");
  st.textContent = `
    #qrp{position:fixed;right:10px;top:58px;z-index:20;width:184px;padding:10px 10px 9px;border-radius:16px;
      background:rgba(10,12,34,.92);border:1px solid rgba(120,140,255,.45);box-shadow:0 0 24px rgba(110,90,255,.35);
      color:#dfe5ff;font:13px/1.35 "Segoe UI",system-ui,sans-serif;text-align:center;backdrop-filter:blur(6px)}
    #qrp.hide{display:none}
    #qrp h4{margin:0 0 8px;font-size:11px;letter-spacing:.12em;color:#9fb0ff;display:flex;justify-content:space-between;align-items:center}
    #qrp h4 button{background:none;border:0;color:#9fb0ff;cursor:pointer;font-size:14px;padding:0 2px}
    #qrp .qr{display:block;background:#fff;border-radius:10px;padding:6px;line-height:0}
    #qrp .qr svg{width:100%;height:auto}
    #qrp .tip{margin:8px 0 4px;font-size:12px;color:#c9d4ff}
    #qrp .code{font:700 1.45em/1.2 Consolas,monospace;letter-spacing:.12em;color:#fff;text-shadow:0 0 10px #7c5cff}
    #qrp .tip{font-size:.92em}
    #qrp .st{margin-top:6px;font-size:12px;display:flex;gap:6px;justify-content:center;align-items:center}
    #qrp .st i{width:8px;height:8px;border-radius:50%;background:#ffb347;box-shadow:0 0 8px #ffb347}
    #qrp.on .st i{background:#22e6a0;box-shadow:0 0 8px #22e6a0}
    #qrp.flash{animation:qrf .9s ease-out}
    @keyframes qrf{0%{box-shadow:0 0 0 rgba(34,230,160,0)}30%{box-shadow:0 0 34px rgba(34,230,160,.9)}100%{box-shadow:0 0 24px rgba(110,90,255,.35)}}
    #qrp a.lnk{display:block;margin-top:4px;font-size:10.5px;color:#8f9cd8;word-break:break-all;text-decoration:none}`;
  document.head.appendChild(st);

  const p = document.createElement("div");
  p.id = "qrp";
  p.innerHTML = `<h4><span>📱 PHONE MIC</span><button title="Hide (the 📱 button brings it back)">✕</button></h4>
    <a class="qr" href="${micUrl}" target="_blank" rel="noopener" title="Open the phone page"></a>
    <div class="tip">Scan with your phone camera<br>works on <b>any</b> Wi-Fi or mobile data</div>
    <div>room <span class="code">${room}</span></div>
    <div class="st"><i></i><span>connecting…</span></div>
    <a class="lnk" href="${micUrl}" target="_blank" rel="noopener">${micUrl.replace(/^https?:\/\//, "")}</a>`;
  document.body.appendChild(p);
  try {
    const qr = qrcode(0, "M"); qr.addData(micUrl); qr.make();
    $(".qr", p).innerHTML = qr.createSvgTag({ cellSize: 4, margin: 0, scalable: true, alt: "QR code: " + micUrl });
  } catch (e) { $(".qr", p).textContent = "open " + micUrl; $(".qr", p).style.lineHeight = "1.3"; }

  // 📱 toggle in the window bar
  const tog = document.createElement("button");
  tog.className = "wb"; tog.textContent = "📱 Phone mic"; tog.title = "Use your phone as the microphone (QR code)";
  const show = on => { p.classList.toggle("hide", !on); try { localStorage.setItem("crv-qr", on ? "1" : "0"); } catch (e) { } };
  tog.onclick = () => show(p.classList.contains("hide"));
  $("h4 button", p).onclick = () => show(false);
  let pref = "1"; try { pref = localStorage.getItem("crv-qr") || "1"; } catch (e) { }
  show(pref === "1");
  const addTog = () => { const w = document.getElementById("win"); if (w && !w.contains(tog)) w.prepend(tog); else if (!w) setTimeout(addTog, 300); };
  addTog();
  // fit the panel into the free strip right of the command panel (the neon layout scales with the window)
  function place() {
    const pan = document.getElementById("panel");
    const free = pan ? innerWidth - pan.getBoundingClientRect().right - 22 : 184;
    const w = Math.max(132, Math.min(184, free));
    p.style.width = w + "px";
    p.style.fontSize = w < 160 ? "11.5px" : "";
    const win = document.getElementById("win");
    p.style.top = Math.round((win ? win.getBoundingClientRect().bottom : 40) + 12) + "px";
  }
  addEventListener("resize", () => setTimeout(place, 200));
  setTimeout(place, 300); setTimeout(place, 1500);

  function paint() {
    const now = Date.now();
    for (const [k, t] of phones) if (now - t > 10 * 60e3) phones.delete(k);
    const n = phones.size;
    p.classList.toggle("on", n > 0);
    $(".st span", p).textContent = n ? `${n} phone${n > 1 ? "s" : ""} connected` : net === "online" ? "waiting for a phone…" : net + "…";
    tog.textContent = n ? `📱 Phone mic · ${n}` : "📱 Phone mic";
  }
  const flash = () => { p.classList.remove("flash"); void p.offsetWidth; p.classList.add("flash"); };
  const brief = s => ({ hand: s.hand, next: s.next, elixir: s.elixir, enemy: s.towers.enemy, crowns: s.crowns });

  const relay = CRRelay.connect(room, me, async m => {
    if (!m.from || !/^phone-/.test(m.from)) return;
    const seenBefore = phones.has(m.from);
    phones.set(m.from, Date.now()); paint();
    if (m.t === "join" || m.t === "ping") {
      if (!seenBefore) { CRSim.log("📱 phone connected (room " + room + ")"); flash(); }
      relay.send(Object.assign({ t: "hello", to: m.from, deck: CRSim.state().deck }, brief(CRSim.state())));
    } else if (m.t === "cmd" && m.text) {
      flash();
      const r = await CRSim.run(String(m.text).slice(0, 200), "📱 phone");
      relay.send(Object.assign({
        t: "res", to: m.from, cid: m.cid, command: r.command, understood: r.understood, ok: r.ok,
        results: r.results.map(x => ({ action: x.action, status: x.status, deployed: x.deployed })),
      }, brief(r.state)));
    }
  }, s => { net = s; paint(); });
  paint();
  window.CRRemote = { room, micUrl, relay };
})();
