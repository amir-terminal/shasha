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
      tv: "TV",
      home: "Home",
      next: "Next: {s}",
      outline: "What we'll set up",
      onTv: "On the TV",
      paste: "Paste"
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
      tv: "التلفاز",
      home: "الرئيسية",
      next: "التالي: {s}",
      outline: "ما سنُعدّه معًا",
      onTv: "على التلفاز",
      paste: "لصق"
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
    app.className = "center-screen";
    app.appendChild(el("img", { class: "brand", src: "/icon.svg", alt: "" }));
    app.appendChild(pill(false));
    app.appendChild(el("h1", { class: "center", text: t("pairTitle") }));
    var error = el("p", { class: "err", role: "alert", text: message || "" });
    if (code) {
      app.appendChild(el("p", { class: "body center", text: t("pairCheck") }));
      app.appendChild(el("div", { class: "code", role: "img", "aria-label": t("codeLabel") + " " + code.split("").join(" ") },
        // Bracketed as on the TV, so the two read the same.
        [el("b", { class: "br", "aria-hidden": "true", text: "[" })].concat(code.split("").map(function (d) { return el("span", { text: d }); }), [el("b", { class: "br", "aria-hidden": "true", text: "]" })])));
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
    app.className = "center-screen";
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
  //
  // Layout: a sticky top bar (Back · the TV · Skip), the step's content, and a sticky dock with the primary
  // button(s) in thumb reach. Step-specific buttons (Test connection, Sign in, Add a profile) sit under the
  // fields they act on, with the TV's status line right after them.

  function signature(f) {
    return JSON.stringify([f.screen, f.step, f.lang, (f.fields || []).map(function (x) {
      return [x.id, x.kind, x.label, x.group, (x.options || []).map(function (o) { return o.id + o.label + (o.sub || ""); })];
    }), (f.actions || []).map(function (a) { return [a.id, a.label]; }), f.stepLabels]);
  }

  function render(f) {
    setLang(f.lang || "en", !!f.rtl);
    if (f.tvName) tvName = f.tvName;
    var sig = signature(f);
    if (sig !== structure) {
      // A new screen or step: start fresh (local edits belonged to the old one).
      var moved = !form || form.screen !== f.screen || form.step !== f.step;
      if (moved) dirty = {};
      structure = sig;
      form = f;
      build(f, moved);
    } else {
      form = f;
      update(f);
    }
    var p = app.querySelector(".pill");
    if (p) { p.classList.remove("off"); p.lastChild.textContent = tvName || t("tv"); }
  }

  function isTextKind(k) { return k === "text" || k === "url" || k === "email" || k === "password"; }

  function build(f, moved) {
    var active = document.activeElement;
    var focusedId = active && active.dataset ? active.dataset.id : null;
    var caret = active && active.tagName === "INPUT" ? active.selectionStart : null;
    // Same step, new layout (a label changed): keep what was typed here.
    var typed = {};
    if (!moved) Array.prototype.forEach.call(app.querySelectorAll("input[data-id]"), function (i) { if (dirty[i.dataset.id]) typed[i.dataset.id] = i.value; });
    clear();
    app.className = "screen";
    var actions = f.actions || [];
    var find = function (id) { return actions.filter(function (a) { return a.id === id; })[0]; };
    var back = find("back"), skip = find("skip");
    var primary = actions.filter(function (a) { return a.primary; });
    var inline = actions.filter(function (a) { return !a.primary && a.id !== "back" && a.id !== "skip"; });
    var finished = f.steps > 0 && f.step === f.steps;

    // Top bar
    var top = el("header", { class: "top" }, [
      back ? el("button", { class: "icon-btn back-btn", "data-action": "back", "aria-label": back.label, onclick: function () { act("back"); } }, [icon("left")]) : el("span", { class: "icon-btn", "aria-hidden": "true" }),
      pill(false),
      skip ? el("button", { class: "text-btn", "data-action": "skip", text: skip.label, onclick: function () { act("skip"); } }) : el("span", { class: "icon-btn", "aria-hidden": "true" })
    ]);
    app.appendChild(top);

    var content = el("div", { class: "content" + (moved ? " enter" : "") });
    app.appendChild(content);

    if (f.screen === "remote") { buildRemote(content); return; }

    if (f.steps && !finished) content.appendChild(progress(f));
    if (f.screen === "welcome") content.appendChild(el("img", { class: "hero-icon", src: "/icon.svg", alt: "" }));
    if (finished) content.appendChild(el("div", { class: "done-badge", "aria-hidden": "true" }, [icon("check")]));
    if (f.kicker) content.appendChild(el("span", { class: "kicker", text: f.kicker }));
    if (f.title) content.appendChild(el("h1", { text: f.title }));
    if (f.body) content.appendChild(el("p", { class: "body", text: f.body }));

    if (f.screen === "welcome" && f.stepLabels && f.stepLabels.length) {
      var list = el("ol", { class: "outline", "aria-label": t("outline") });
      f.stepLabels.forEach(function (s, i) { list.appendChild(el("li", {}, [el("span", { class: "num", text: String(i + 1) }), el("span", { text: s })])); });
      content.appendChild(el("p", { class: "section", text: t("outline") }));
      content.appendChild(list);
    }

    // Fields, one card per group (fields without a group share a card).
    var card = null, cardGroup = null;
    (f.fields || []).forEach(function (x) {
      var g = x.group || "";
      if (!card || g !== cardGroup) {
        card = el("section", { class: "card" });
        if (g) card.appendChild(el("h2", { class: "card-title", text: g }));
        content.appendChild(card);
        cardGroup = g;
      }
      card.appendChild(buildField(x));
    });

    if (inline.length && !finished) {
      var box = el("div", { class: "inline-actions" });
      inline.forEach(function (a) { box.appendChild(actionButton(a, "btn")); });
      content.appendChild(box);
    }
    content.appendChild(el("div", { class: "status", id: "status", role: "status", hidden: true }));

    // Dock
    var dockItems = (finished ? inline : []).map(function (a) { return actionButton(a, "btn"); })
      .concat(primary.map(function (a) { return actionButton(a, "btn primary"); }));
    if (dockItems.length) app.appendChild(el("footer", { class: "dock" }, [el("div", { class: "dock-inner" + (dockItems.length > 1 ? " two" : "") }, dockItems)]));

    Object.keys(typed).forEach(function (id) {
      var i = app.querySelector('input[data-id="' + CSS.escape(id) + '"]');
      if (i) i.value = typed[id];
    });
    update(f);
    if (moved) window.scrollTo(0, 0);
    if (focusedId) {
      var again = app.querySelector('[data-id="' + CSS.escape(focusedId) + '"]');
      if (again) {
        again.focus({ preventScroll: true });
        if (caret !== null && again.setSelectionRange) try { again.setSelectionRange(caret, caret); } catch (e) { /* email inputs refuse */ }
      }
    }
  }

  function progress(f) {
    var names = f.stepLabels || [];
    var next = names[f.step] || "";
    var head = el("div", { class: "progress-head" }, [
      el("span", { class: "label", text: t("step", { n: f.step, m: f.steps, s: f.stepLabel || "" }) }),
      next ? el("span", { class: "next", text: t("next", { s: next }) }) : null
    ]);
    var segs = el("div", { class: "segs", role: "progressbar", "aria-valuemin": "1", "aria-valuemax": String(f.steps), "aria-valuenow": String(f.step), "aria-label": t("step", { n: f.step, m: f.steps, s: f.stepLabel || "" }) });
    for (var i = 1; i <= f.steps; i++) segs.appendChild(el("i", { class: i < f.step ? "done" : i === f.step ? "now" : "" }));
    return el("div", { class: "progress" }, [head, segs]);
  }

  function act(id) {
    send({ type: "action", id: id });
    if (navigator.vibrate) navigator.vibrate(8);
  }

  function actionButton(a, cls) {
    return el("button", { class: cls, "data-action": a.id, text: a.label, onclick: function () { act(a.id); } });
  }

  function labelRow(x, labelId, withSync) {
    return el("div", { class: "lbl-row" }, [
      el("span", { class: "lbl", id: labelId, text: x.label }),
      withSync ? el("span", { class: "sync", "data-sync": x.id, hidden: true }, [icon("check"), el("span", { text: t("onTv") })]) : null
    ]);
  }

  function buildField(x) {
    var wrap = el("div", { class: "field kind-" + x.kind, "data-field": x.id });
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
    wrap.appendChild(labelRow(x, labelId, isTextKind(kind)));
    if (x.sub) wrap.appendChild(el("span", { class: "sub", text: x.sub }));

    if (kind === "choice") {
      var opts = x.options || [];
      if (opts.length > 6) {
        var sel = el("select", { "data-id": x.id, "aria-labelledby": labelId, onchange: function () { sendField(x.id, sel.value); } });
        opts.forEach(function (o) { sel.appendChild(el("option", { value: o.id, text: o.label })); });
        wrap.appendChild(sel);
      } else {
        var rich = opts.some(function (o) { return o.sub; });
        var group = el("div", { class: "options" + (rich ? " rich" : opts.length === 3 ? " three" : ""), role: "radiogroup", "aria-labelledby": labelId });
        opts.forEach(function (o) {
          var b = el("button", { class: "opt", role: "radio", "data-opt": o.id, "aria-checked": "false", onclick: function () {
            Array.prototype.forEach.call(group.children, function (c) { c.setAttribute("aria-checked", String(c === b)); });
            sendField(x.id, o.id);
          } }, [el("span", { class: "opt-label", text: o.label }), o.sub ? el("span", { class: "opt-sub", text: o.sub }) : null, rich ? el("span", { class: "radio", "aria-hidden": "true" }) : null]);
          group.appendChild(b);
        });
        wrap.appendChild(group);
      }
      return wrap;
    }
    if (kind === "multi") {
      var chips = el("div", { class: "chips", role: "group", "aria-labelledby": labelId });
      (x.options || []).forEach(function (o) {
        var b = el("button", { class: "chip", "data-opt": o.id, "aria-pressed": "false", onclick: function () {
          b.setAttribute("aria-pressed", String(b.getAttribute("aria-pressed") !== "true"));
          sendField(x.id, o.id);
        } }, [icon("check"), el("span", { text: o.label })]);
        chips.appendChild(b);
      });
      wrap.appendChild(chips);
      return wrap;
    }
    // Text kinds
    var type = kind === "password" ? "password" : kind === "email" ? "email" : kind === "url" ? "url" : "text";
    var input = el("input", {
      type: type, "data-id": x.id, "aria-labelledby": labelId, placeholder: x.placeholder || "",
      autocomplete: kind === "password" ? "current-password" : kind === "email" ? "email" : "off",
      autocapitalize: kind === "text" ? "words" : "none", autocorrect: "off", spellcheck: "false",
      inputmode: kind === "url" ? "url" : kind === "email" ? "email" : null,
      enterkeyhint: "next",
      dir: kind === "text" ? null : "ltr"
    });
    input.addEventListener("input", function () { dirty[x.id] = true; sendFieldSoon(x.id, input.value); });
    input.addEventListener("keydown", function (e) {
      if (e.key !== "Enter") return;
      e.preventDefault();
      var all = Array.prototype.slice.call(app.querySelectorAll("input"));
      var next = all[all.indexOf(input) + 1];
      if (next) next.focus(); else input.blur();
    });
    var iw = el("div", { class: "input-wrap" }, [input]);
    var tools = el("div", { class: "input-tools" });
    if (kind !== "password" && navigator.clipboard && navigator.clipboard.readText) {
      // Links and logins usually come from a message: one tap pastes them.
      tools.appendChild(el("button", { class: "mini", type: "button", "data-paste": x.id, text: t("paste"), onclick: function () {
        navigator.clipboard.readText().then(function (v) {
          v = (v || "").trim();
          if (!v) return;
          input.value = v; dirty[x.id] = true; sendField(x.id, v); updatePaste(input);
        }).catch(function () { /* permission refused: nothing to do */ });
      } }));
    }
    if (kind === "password") {
      var rv = el("button", { class: "mini", type: "button", text: t("show"), onclick: function () {
        var hidden = input.type === "password";
        input.type = hidden ? "text" : "password";
        rv.textContent = t(hidden ? "hide" : "show");
      } });
      tools.appendChild(rv);
    }
    if (tools.firstChild) { iw.appendChild(tools); iw.classList.add("has-tools"); }
    input.addEventListener("input", function () { updatePaste(input); });
    wrap.appendChild(iw);
    return wrap;
  }

  /** Paste makes sense only while the box is empty. */
  function updatePaste(input) {
    var b = app.querySelector('[data-paste="' + CSS.escape(input.dataset.id) + '"]');
    if (b) b.hidden = !!input.value;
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
        Array.prototype.forEach.call(wrap.querySelectorAll(".chip"), function (b) { b.setAttribute("aria-pressed", String(on.indexOf(b.dataset.opt) >= 0)); });
        return;
      }
      var input = wrap.querySelector("input");
      if (!input) return;
      // Secrets never come back from the TV: say they are filled, and keep whatever the phone typed.
      if (x.filled && !input.value) input.placeholder = "•••••• " + t("filled");
      else if (!x.filled) input.placeholder = x.placeholder || "";
      if (document.activeElement !== input && !dirty[x.id] && x.value !== undefined && input.value !== x.value) input.value = x.value || "";
      var sync = wrap.querySelector(".sync");
      if (sync) sync.hidden = !(x.filled || (x.value && x.value === input.value));
      updatePaste(input);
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
      Array.prototype.forEach.call(app.querySelectorAll('[data-action="' + CSS.escape(a.id) + '"]'), function (b) {
        b.disabled = a.enabled === false;
        if (b.classList.contains("icon-btn")) b.setAttribute("aria-label", a.label); else b.textContent = a.label;
      });
    });
  }

  // ---- Remote (screens without a form of their own; 08-03) ----

  var ICONS = {
    up: "m6 15 6-6 6 6", down: "m6 9 6 6 6-6", left: "m15 6-6 6 6 6", right: "m9 6 6 6-6 6",
    back: "m15 6-6 6 6 6", home: "M4 11 12 4l8 7v9h-5v-6H9v6H4z", menu: "M4 7h16M4 12h16M4 17h16", play: "M7 5v14l11-7z",
    check: "m5 12.5 4.5 4.5L19 7.5"
  };

  function icon(name) {
    var ns = "http://www.w3.org/2000/svg";
    var svg = document.createElementNS(ns, "svg");
    svg.setAttribute("width", "24"); svg.setAttribute("height", "24"); svg.setAttribute("viewBox", "0 0 24 24"); svg.setAttribute("aria-hidden", "true");
    svg.setAttribute("class", "ic ic-" + name);
    var p = document.createElementNS(ns, "path"); p.setAttribute("d", ICONS[name]); svg.appendChild(p);
    return svg;
  }

  function key(k) { send({ type: "key", key: k }); if (navigator.vibrate) navigator.vibrate(8); }

  function buildRemote(content) {
    var pad = el("div", { class: "dpad", dir: "ltr" });
    ["up", "down", "left", "right"].forEach(function (d) {
      pad.appendChild(el("button", { class: d, "aria-label": t(d), onclick: function () { key(d); } }, [icon(d)]));
    });
    pad.appendChild(el("button", { class: "ok", text: t("ok"), onclick: function () { key("ok"); } }));
    content.appendChild(pad);
    var keys = el("div", { class: "keys" });
    [["back", "back"], ["home", "home"], ["menu", "options"], ["play", "play"]].forEach(function (k) {
      keys.appendChild(el("button", { class: "key", "aria-label": t(k[0]), onclick: function () { key(k[1]); } }, [icon(k[0]), el("span", { text: t(k[0]) })]));
    });
    content.appendChild(keys);

    var input = el("input", { type: "text", "data-id": "tv-text", "aria-label": t("typeTitle"), placeholder: t("typeHint"), autocapitalize: "none", autocorrect: "off", spellcheck: "false", enterkeyhint: "done" });
    input.addEventListener("input", function () {
      clearTimeout(timers.text);
      timers.text = setTimeout(function () { send({ type: "text", text: input.value }); }, 150);
    });
    content.appendChild(el("section", { class: "card" }, [el("h2", { class: "card-title", text: t("typeTitle") }), input]));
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
