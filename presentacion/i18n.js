// Traduce la página. El texto del HTML está en español; las demás lenguas están en i18n/<idioma>.json,
// con el texto en español como clave. El idioma lo decide el script del <head> (window.kbLang): el elegido
// en el selector, o el primero del navegador que tengamos, o inglés.
(function () {
  var LANGS = { es: "Español", en: "English", pt: "Português", fr: "Français", de: "Deutsch", it: "Italiano" };
  var root = document.currentScript.getAttribute("data-root") || "";
  var lang = LANGS[window.kbLang] ? window.kbLang : "es";
  var dict = {};
  window.kbT = function (s) { return dict[s] || s; };

  var picker = document.getElementById("lang");
  if (picker) {
    Object.keys(LANGS).forEach(function (k) {
      var o = document.createElement("option");
      o.value = k; o.textContent = LANGS[k]; o.lang = k;
      picker.appendChild(o);
    });
    picker.value = lang;
    picker.addEventListener("change", function () {
      try { localStorage.setItem("lang", picker.value); } catch (_) {}
      location.reload();
    });
  }

  function norm(t) { return t.replace(/\s+/g, " ").trim(); }

  function apply() {
    var walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT, {
      acceptNode: function (n) {
        var p = n.parentNode.nodeName;
        return p === "SCRIPT" || p === "STYLE" || p === "OPTION" ? NodeFilter.FILTER_REJECT : NodeFilter.FILTER_ACCEPT;
      }
    });
    var nodes = [], n;
    while ((n = walker.nextNode())) nodes.push(n);
    nodes.forEach(function (n) {
      var v = n.nodeValue, k = norm(v);
      // Se conservan los espacios de alrededor, que separan el texto de los iconos y las negritas.
      if (dict[k]) n.nodeValue = v.match(/^\s*/)[0] + dict[k] + v.match(/\s*$/)[0];
    });
    ["alt", "aria-label", "title"].forEach(function (a) {
      document.querySelectorAll("[" + a + "]").forEach(function (el) {
        var k = norm(el.getAttribute(a)); if (dict[k]) el.setAttribute(a, dict[k]);
      });
    });
    document.querySelectorAll('meta[name="description"], meta[property^="og:"], meta[name^="twitter:"]').forEach(function (m) {
      var k = norm(m.getAttribute("content") || ""); if (dict[k]) m.setAttribute("content", dict[k]);
    });
    var t = norm(document.title); if (dict[t]) document.title = dict[t];
    // Capturas de la app: las que hay por idioma están en img/<idioma>/ (los widgets aún no). Si alguna
    // falla, se queda la española.
    var SHOTS = ["home_dark", "home_light", "history_dark", "friends_dark", "challenges_light", "setup_mode",
      "timer_dark", "timer_light", "success_light"];
    document.querySelectorAll('img[src^="img/"]').forEach(function (img) {
      var es = img.getAttribute("src");
      if (SHOTS.indexOf(es.slice(4, -5)) < 0) return;
      img.addEventListener("error", function () { if (img.getAttribute("src") !== es) img.setAttribute("src", es); }, { once: true });
      img.setAttribute("src", es.replace(/^img\//, "img/" + lang + "/"));
    });
  }

  function show() { document.documentElement.classList.remove("i18n-wait"); }
  document.documentElement.lang = lang;
  if (lang === "es") return show();
  fetch(root + "i18n/" + lang + ".json")
    .then(function (r) { return r.json(); })
    .then(function (d) { dict = d; apply(); })
    .catch(function () {})
    .then(show);
})();
