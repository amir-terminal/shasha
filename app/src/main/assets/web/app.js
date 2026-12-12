/*
 * Shasha phone companion — pairing and "Set up from my phone" (docs/CASTING.md §1).
 * Served by the TV app (CastServer). Plain JS for mobile Safari and Chrome; no build step, no network but the TV.
 *
 * Flow: the QR opens /pair?code=<secret>. The phone shows the 4-digit code it should see on the TV, the user
 * confirms, and the TV returns a device token (kept here in localStorage, only its hash on the TV). Then a
 * WebSocket carries the TV's current form ({type:"form"}) one way and the phone's edits the other.
 * Text from the TV is only ever set with textContent.
 */
(function () {
  "use strict";

  var STRINGS = {
    en: {
      pairTitle: "Set up from your phone",
      pairCheck: "Check that your TV shows this code, then pair.",
      pairBtn: "Pair with the TV",
      typeCode: "Enter the 4-digit code shown on your TV.",
      codeLabel: "Code",
      wrong: "That code doesn't match the TV. Try again.",
      newCode: "Too many tries — the TV shows a new code now.",
      pairing: "Pairing…",
      connecting: "Connecting to your TV…",
      reconnecting: "Reconnecting…",
      offline: "Can't reach the TV. Make sure Shasha is open on it and your phone is on the same Wi-Fi.",
      unpaired: "This phone isn't paired with the TV any more. Scan the QR code on the TV again.",
      step: "Step {n} of {m} · {s}",
      filled: "Filled in on the TV",
      show: "Show",
      hide: "Hide",
      typeTitle: "Type on the TV",
      typeHint: "Fills the text box that is selected on the TV.",
      send: "Send to the TV",
      remote: "Remote",
      back: "Back",
      menu: "Menu",
      play: "Play",
      up: "Up", down: "Down", left: "Left", right: "Right", ok: "OK",
      tv: "TV"
    },
    ar: {
      pairTitle: "الإعداد من هاتفك",
      pairCheck: "تأكّد أن التلفاز يعرض هذا الرمز، ثم اربط.",
      pairBtn: "ربط بالتلفاز",
      typeCode: "أدخل الرمز المكوّن من 4 أرقام الظاهر على التلفاز.",
      codeLabel: "الرمز",
      wrong: "هذا الرمز لا يطابق التلفاز. حاول مجددًا.",
      newCode: "محاولات كثيرة — يعرض التلفاز رمزًا جديدًا الآن.",
      pairing: "جارٍ الربط…",
      connecting: "جارٍ الاتصال بالتلفاز…",
      reconnecting: "جارٍ إعادة الاتصال…",
      offline: "تعذّر الوصول إلى التلفاز. تأكّد أن شاشة مفتوح عليه وأن هاتفك على شبكة Wi-Fi نفسها.",
      unpaired: "لم يعد هذا الهاتف مربوطًا بالتلفاز. امسح رمز QR على التلفاز مجددًا.",
      step: "الخطوة {n} من {m} · {s}",
      filled: "تم ملؤه على التلفاز",
      show: "إظهار",
      hide: "إخفاء",
      typeTitle: "اكتب على التلفاز",
      typeHint: "يملأ مربع النص المحدد على التلفاز.",
      send: "إرسال إلى التلفاز",
      remote: "جهاز التحكم",
      back: "رجوع",
      menu: "القائمة",
      play: "تشغيل",
      up: "أعلى", down: "أسفل", left: "يسار", right: "يمين", ok: "موافق",
      tv: "التلفاز"
    }
  };

  var app = document.getElementById("app");
  var params = new URLSearchParams(location.search);
  var secret = params.get("code");
  var TOKEN_KEY = "shasha.token." + location.host;
  var lang = (navigator.language || "en").slice(0, 2) === "ar" ? "ar" : "en";
  var tvName = "";
  var ws = null;
  var retry = 0;
  var form = null;
  var structure = "";
  var timers = {};
  var dirty = {};

  function t(key, vars) {
    var s = (STRINGS[lang] || STRINGS.en)[key] || STRINGS.en[key] || key;
    if (vars) Object.keys(vars).forEach(function (k) { s = s.replace("{" + k + "}", vars[k]); });
    return s;
  }

  function setLang(l, rtl) {
    lang = STRINGS[l] ? l : "en";
    document.documentElement.lang = l || "en";
    document.documentElement.dir = rtl ? "rtl" : "ltr";
  }

  function el(tag, attrs, children) {
    var e = document.createElement(tag);
    if (attrs) Object.keys(attrs).forEach(function (k) {
      var v = attrs[k];
      if (v === undefined || v === null || v === false) return;
      if (k === "text") e.textContent = v;
      else if (k === "class") e.className = v;
      else if (k.slice(0, 2) === "on") e.addEventListener(k.slice(2), v);
      else e.setAttribute(k, v === true ? "" : v);
    });
    (children || []).forEach(function (c) { if (c) e.appendChild(c); });
    return e;
  }

  function clear() { while (app.firstChild) app.removeChild(app.firstChild); }

  function token() { try { return localStorage.getItem(TOKEN_KEY); } catch (e) { return null; } }
  function saveToken(v) { try { if (v) localStorage.setItem(TOKEN_KEY, v); else localStorage.removeItem(TOKEN_KEY); } catch (e) { /* private mode */ } }

  function deviceName() {
    var ua = navigator.userAgent || "";
    if (/iPhone/.test(ua)) return "iPhone";
    if (/iPad/.test(ua)) return "iPad";
    if (/Android/.test(ua)) return "Android phone";
    return "Browser";
  }

  function pill(off) {
    return el("div", { class: "pill" + (off ? " off" : ""), role: "status" }, [el("span", { class: "dot" }), el("span", { text: tvName || t("tv") })]);
  }

  // ---- Pairing ----

  function showPairing(message) {
    form = null; structure = "";
    fetch("/api/hello" + (secret ? "?code=" + encodeURIComponent(secret) : ""), { cache: "no-store" })
      .then(function (r) { return r.json(); })
      .then(function (info) {
        tvName = info.tv || "";
        if (info.lang) setLang(info.lang, info.lang === "ar");
        renderPairing(info.code, message);
      })
      .catch(function () { renderMessage(t("offline"), true); });
  }

  function renderPairing(code, message) {
    clear();
    app.appendChild(el("img", { class: "brand", src: "/icon.svg", alt: "" }));
    app.appendChild(pill(false));
    app.appendChild(el("h1", { class: "center", text: t("pairTitle") }));
    var error = el("p", { class: "err", role: "alert", text: message || "" });
    if (code) {
      app.appendChild(el("p", { class: "body center", text: t("pairCheck") }));
      app.appendChild(el("div", { class: "code", "aria-label": t("codeLabel") + " " + code.split("").join(" "), text: "[" + code + "]" }));
      app.appendChild(error);
      var btn = el("button", { class: "btn primary", text: t("pairBtn"), onclick: function () { pair({ secret: secret }, btn, error); } });
      app.appendChild(btn);
    } else {
      app.appendChild(el("p", { class: "body center", text: t("typeCode") }));
      var input = el("input", { class: "code-input", inputmode: "numeric", autocomplete: "one-time-code", maxlength: "4", pattern: "[0-9]*", "aria-label": t("codeLabel") });
      app.appendChild(input);
      app.appendChild(error);
      var go = el("button", { class: "btn primary", text: t("pairBtn"), onclick: function () { pair({ code: input.value }, go, error); } });
      input.addEventListener("input", function () {
        input.value = input.value.replace(/\D/g, "").slice(0, 4);
        if (input.value.length === 4) pair({ code: input.value }, go, error);
      });
      app.appendChild(go);
      setTimeout(function () { input.focus(); }, 50);
    }
  }

  function pair(body, button, error) {
    body.name = deviceName();
    button.disabled = true;
    button.textContent = t("pairing");
    fetch("/api/pair", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(body), cache: "no-store" })
      .then(function (r) { return r.json().then(function (j) { return { ok: r.ok, j: j }; }); })
      .then(function (res) {
        if (res.ok && res.j.token) {
          saveToken(res.j.token);
          tvName = res.j.tv || tvName;
          // The secret has done its job; keep it out of history and bookmarks.
          secret = null;
          history.replaceState(null, "", "/");
          connect();
        } else {
          var newCode = res.j.error === "newCode";
          if (newCode) secret = null;
          showPairing(t(newCode ? "newCode" : "wrong"));
        }
      })
      .catch(function () { button.disabled = false; button.textContent = t("pairBtn"); error.textContent = t("offline"); });
  }

  function renderMessage(text, retryButton) {
    clear();
    app.appendChild(el("img", { class: "brand", src: "/icon.svg", alt: "" }));
    if (tvName) app.appendChild(pill(true));
    app.appendChild(el("p", { class: "body center", text: text }));
    if (retryButton) app.appendChild(el("button", { class: "btn", text: "↻", "aria-label": t("reconnecting"), onclick: start }));
    else app.appendChild(el("div", { class: "spin", "aria-hidden": "true" }));
  }

  // ---- Connection ----

  function connect() {
    if (ws) { try { ws.close(); } catch (e) { /* closing anyway */ } }
    if (!form) renderMessage(t("connecting"));
    var proto = location.protocol === "https:" ? "wss://" : "ws://";
    var socket = new WebSocket(proto + location.host + "/ws");
    ws = socket;
    socket.onopen = function () {
      retry = 0;
      socket.send(JSON.stringify({ type: "hello", token: token() }));
    };
    socket.onmessage = function (m) {
      var msg;
      try { msg = JSON.parse(m.data); } catch (e) { return; }
      if (msg.type === "unpaired") { saveToken(null); ws = null; socket.onclose = null; showPairing(t("unpaired")); return; }
      if (msg.type === "form" && msg.form) render(msg.form);
    };
    socket.onclose = function () {
      if (ws !== socket) return;
      ws = null;
      retry++;
      if (form) markOffline();
      else if (retry > 3) renderMessage(t("offline"), true);
      setTimeout(function () { if (!ws) connect(); }, Math.min(8000, 500 * retry));
    };
  }

  function markOffline() {
    var p = app.querySelector(".pill");
    if (p) { p.classList.add("off"); p.lastChild.textContent = t("reconnecting"); }
  }

  function send(obj) {
    if (ws && ws.readyState === 1) ws.send(JSON.stringify(obj));
  }

  function sendField(id, value) { send({ type: "field", id: id, value: String(value) }); }

  function sendFieldSoon(id, value) {
    clearTimeout(timers[id]);
    timers[id] = setTimeout(function () { sendField(id, value); }, 150);
  }

  // ---- Forms ----

  function signature(f) {
    return JSON.stringify([f.screen, f.step, f.lang, (f.fields || []).map(function (x) {
      return [x.id, x.kind, x.label, (x.options || []).map(function (o) { return o.id + o.label; })];
    }), (f.actions || []).map(function (a) { return [a.id, a.label]; })]);
  }

  function render(f) {
    setLang(f.lang || "en", !!f.rtl);
    if (f.tvName) tvName = f.tvName;
    var sig = signature(f);
    if (sig !== structure) {
      // A new screen or step: start fresh (local edits belonged to the old one).
      if (!form || form.screen !== f.screen || form.step !== f.step) dirty = {};
      structure = sig;
      form = f;
      build(f);
    } else {
      form = f;
      update(f);
    }
    var p = app.querySelector(".pill");
    if (p) { p.classList.remove("off"); p.lastChild.textContent = tvName || t("tv"); }
  }

  function build(f) {
    var focusedId = document.activeElement && document.activeElement.dataset ? document.activeElement.dataset.id : null;
    clear();
    app.appendChild(pill(false));
    if (f.screen === "remote") { buildRemote(); return; }
    if (f.steps) {
      var bar = el("div", { class: "bar", role: "progressbar", "aria-valuemin": "1", "aria-valuemax": String(f.steps), "aria-valuenow": String(f.step) }, [el("i")]);
      bar.firstChild.style.width = Math.round(100 * f.step / f.steps) + "%";
      app.appendChild(el("div", { class: "steps" }, [el("span", { class: "label", text: t("step", { n: f.step, m: f.steps, s: f.stepLabel || "" }) }), bar]));
    }
    if (f.kicker) app.appendChild(el("span", { class: "kicker", text: f.kicker }));
    if (f.title) app.appendChild(el("h1", { text: f.title }));
    if (f.body) app.appendChild(el("p", { class: "body", text: f.body }));

    var fields = (f.fields || []);
    if (fields.length) {
      var card = el("div", { class: "card" });
      fields.forEach(function (x) { card.appendChild(buildField(x)); });
      app.appendChild(card);
    }
    app.appendChild(el("div", { class: "status", id: "status", role: "status", hidden: true }));

    var actions = f.actions || [];
    var primary = actions.filter(function (a) { return a.primary; });
    var back = actions.filter(function (a) { return a.id === "back"; });
    var others = actions.filter(function (a) { return !a.primary && a.id !== "back"; });
    var box = el("div", { class: "actions" });
    others.forEach(function (a) { box.appendChild(actionButton(a, "btn")); });
    primary.forEach(function (a) { box.appendChild(actionButton(a, "btn primary")); });
    if (back.length) box.appendChild(actionButton(back[0], "btn ghost"));
    app.appendChild(box);
    update(f);
    if (focusedId) {
      var again = app.querySelector('[data-id="' + CSS.escape(focusedId) + '"]');
      if (again) again.focus();
    }
  }

  function actionButton(a, cls) {
    return el("button", { class: cls, "data-action": a.id, text: a.label, onclick: function () { send({ type: "action", id: a.id }); } });
  }

  function buildField(x) {
    var wrap = el("div", { class: "field", "data-field": x.id });
    var kind = x.kind;
    if (kind === "note") { wrap.appendChild(el("p", { class: "note", "data-note": x.id, text: x.label })); return wrap; }
    if (kind === "toggle") {
      var tg = el("button", { class: "toggle", role: "switch", "data-id": x.id, "aria-checked": "false", onclick: function () {
        var on = tg.getAttribute("aria-checked") !== "true";
        tg.setAttribute("aria-checked", String(on));
        sendField(x.id, on);
      } }, [el("span", { class: "txt" }, [el("b", { text: x.label }), x.sub ? el("small", { text: x.sub }) : null]), el("span", { class: "switch", "aria-hidden": "true" })]);
      wrap.appendChild(tg);
      return wrap;
    }
    var labelId = "l-" + x.id.replace(/[^a-zA-Z0-9_-]/g, "_");
    wrap.appendChild(el("span", { class: "lbl", id: labelId, text: x.label }));
    if (x.sub) wrap.appendChild(el("span", { class: "sub", text: x.sub }));

    if (kind === "choice") {
      var opts = x.options || [];
      if (opts.length > 6) {
        var sel = el("select", { "data-id": x.id, "aria-label": x.label, onchange: function () { sendField(x.id, sel.value); } });
        opts.forEach(function (o) { sel.appendChild(el("option", { value: o.id, text: o.label })); });
        wrap.appendChild(sel);
      } else {
        var group = el("div", { class: "options", role: "radiogroup", "aria-labelledby": labelId });
        opts.forEach(function (o) {
          group.appendChild(el("button", { class: "opt", role: "radio", "data-opt": o.id, "aria-checked": "false", text: o.label, onclick: function () {
            Array.prototype.forEach.call(group.children, function (b) { b.setAttribute("aria-checked", String(b === this)); }, this);
            sendField(x.id, o.id);
          } }));
        });
        wrap.appendChild(group);
      }
      return wrap;
    }
    if (kind === "multi") {
      var chips = el("div", { class: "chips", role: "group", "aria-labelledby": labelId });
      (x.options || []).forEach(function (o) {
        var b = el("button", { class: "opt", "data-opt": o.id, "aria-pressed": "false", text: o.label, onclick: function () {
          b.setAttribute("aria-pressed", String(b.getAttribute("aria-pressed") !== "true"));
          sendField(x.id, o.id);
        } });
        chips.appendChild(b);
      });
      wrap.appendChild(chips);
      return wrap;
    }
    // Text kinds
    var type = kind === "password" ? "password" : kind === "email" ? "email" : kind === "url" ? "url" : "text";
    var input = el("input", {
      type: type, "data-id": x.id, "aria-label": x.label, placeholder: x.placeholder || "",
      autocomplete: kind === "password" ? "current-password" : kind === "email" ? "email" : "off",
      autocapitalize: kind === "text" ? "words" : "none", autocorrect: "off", spellcheck: "false",
      inputmode: kind === "url" ? "url" : kind === "email" ? "email" : null,
      dir: kind === "text" ? null : "ltr"
    });
    input.addEventListener("input", function () { dirty[x.id] = true; sendFieldSoon(x.id, input.value); });
    input.addEventListener("keydown", function (e) {
      if (e.key !== "Enter") return;
      var all = Array.prototype.slice.call(app.querySelectorAll("input"));
      var next = all[all.indexOf(input) + 1];
      if (next) next.focus(); else input.blur();
    });
    var iw = el("div", { class: "input-wrap" + (kind === "password" ? " has-reveal" : "") }, [input]);
    if (kind === "password") {
      var rv = el("button", { class: "reveal", type: "button", text: t("show"), onclick: function () {
        var hidden = input.type === "password";
        input.type = hidden ? "text" : "password";
        rv.textContent = t(hidden ? "hide" : "show");
      } });
      iw.appendChild(rv);
    }
    wrap.appendChild(iw);
    return wrap;
  }

  /** Puts the TV's values into the controls without disturbing what is being typed. */
  function update(f) {
    (f.fields || []).forEach(function (x) {
      var wrap = app.querySelector('[data-field="' + CSS.escape(x.id) + '"]');
      if (!wrap) return;
      if (x.kind === "note") { var n = wrap.querySelector(".note"); if (n) n.textContent = x.label; return; }
      if (x.kind === "toggle") { wrap.querySelector(".toggle").setAttribute("aria-checked", String(x.value === "true")); return; }
      if (x.kind === "choice") {
        var sel = wrap.querySelector("select");
        if (sel) { if (document.activeElement !== sel) sel.value = x.value; return; }
        Array.prototype.forEach.call(wrap.querySelectorAll(".opt"), function (b) { b.setAttribute("aria-checked", String(b.dataset.opt === x.value)); });
        return;
      }
      if (x.kind === "multi") {
        var on = x.selected || [];
        Array.prototype.forEach.call(wrap.querySelectorAll(".opt"), function (b) { b.setAttribute("aria-pressed", String(on.indexOf(b.dataset.opt) >= 0)); });
        return;
      }
      var input = wrap.querySelector("input");
      if (!input) return;
      // Secrets never come back from the TV: say they are filled, and keep whatever the phone typed.
      if (x.filled && !input.value) input.placeholder = "•••• " + t("filled");
      else if (!x.filled) input.placeholder = x.placeholder || "";
      if (document.activeElement === input || dirty[x.id]) return;
      if (x.value !== undefined && input.value !== x.value) input.value = x.value || "";
    });
    var st = document.getElementById("status");
    if (st) {
      if (f.status && f.status.text) {
        st.hidden = false;
        st.className = "status " + (f.status.tone || "info");
        st.textContent = f.status.text;
      } else st.hidden = true;
    }
    (f.actions || []).forEach(function (a) {
      var b = app.querySelector('[data-action="' + CSS.escape(a.id) + '"]');
      if (b) { b.disabled = a.enabled === false; b.textContent = a.label; }
    });
  }

  // ---- Remote (screens without a form of their own) ----

  var ICONS = {
    up: "m6 15 6-6 6 6", down: "m6 9 6 6 6-6", left: "m15 6-6 6 6 6", right: "m9 6 6 6-6 6",
    back: "m15 6-6 6 6 6", menu: "M4 7h16M4 12h16M4 17h16", play: "M7 5v14l11-7z"
  };

  function icon(name) {
    var ns = "http://www.w3.org/2000/svg";
    var svg = document.createElementNS(ns, "svg");
    svg.setAttribute("width", "24"); svg.setAttribute("height", "24"); svg.setAttribute("viewBox", "0 0 24 24"); svg.setAttribute("aria-hidden", "true");
    var p = document.createElementNS(ns, "path"); p.setAttribute("d", ICONS[name]); svg.appendChild(p);
    return svg;
  }

  function key(k) { send({ type: "key", key: k }); if (navigator.vibrate) navigator.vibrate(8); }

  function buildRemote() {
    app.appendChild(el("h1", { class: "center", text: t("remote") }));
    var pad = el("div", { class: "dpad" });
    ["up", "down", "left", "right"].forEach(function (d) {
      var b = el("button", { class: d, "aria-label": t(d), onclick: function () { key(d); } }, [icon(d)]);
      pad.appendChild(b);
    });
    pad.appendChild(el("button", { class: "ok", text: t("ok"), onclick: function () { key("ok"); } }));
    app.appendChild(pad);
    var keys = el("div", { class: "keys" });
    [["back", "back"], ["menu", "options"], ["play", "play"]].forEach(function (k) {
      keys.appendChild(el("button", { class: "key", "aria-label": t(k[0]), onclick: function () { key(k[1]); } }, [icon(k[0]), el("span", { text: t(k[0]) })]));
    });
    app.appendChild(keys);

    var input = el("input", { type: "text", "data-id": "tv-text", "aria-label": t("typeTitle"), autocapitalize: "none", autocorrect: "off", spellcheck: "false" });
    input.addEventListener("input", function () {
      clearTimeout(timers.text);
      timers.text = setTimeout(function () { send({ type: "text", text: input.value }); }, 150);
    });
    app.appendChild(el("div", { class: "card" }, [
      el("div", { class: "field" }, [el("span", { class: "lbl", text: t("typeTitle") }), el("span", { class: "sub", text: t("typeHint") }), input])
    ]));
  }

  // ---- Start ----

  function start() {
    // Already paired (even if the QR was scanned again): connect; the secret stays in memory in case the TV
    // forgot this phone, and leaves the address bar.
    if (token()) { if (secret) history.replaceState(null, "", "/"); connect(); }
    else showPairing();
  }

  document.addEventListener("visibilitychange", function () {
    if (document.visibilityState === "visible" && !ws && token()) connect();
  });

  start();
})();
