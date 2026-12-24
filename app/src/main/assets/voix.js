// Branche l'écoute et la voix d'Android sur l'interface de Bae. Sur http://, le navigateur intégré n'a ni la
// reconnaissance vocale ni la lecture à voix haute ; Bae les cherche sous leurs noms standard : on les lui fournit.
(function () {
  if (window.__baeVoix || !window.BaeVoix) return;
  window.__baeVoix = true;
  try { Object.defineProperty(window, "isSecureContext", { value: true, configurable: true }); } catch (_) {}

  let current = null;
  function Recognition() { this.lang = "fr-FR"; this.continuous = false; this.interimResults = false; this.onresult = null; this.onend = null; }
  Recognition.prototype.start = function () { current = this; window.BaeVoix.ecouter(String(this.lang || "fr-FR")); };
  Recognition.prototype.stop = Recognition.prototype.abort = function () { if (current === this) current = null; window.BaeVoix.arreter(); };
  window.SpeechRecognition = window.webkitSpeechRecognition = Recognition;
  // appelé par l'appli : une phrase entendue
  const lireEtat = async () => { try { return await (await fetch("/api/state", { cache: "no-store" })).json(); } catch (_) { return null; } };
  const commander = async (action) => {
    const jeton = localStorage.getItem("toque.token");
    try {
      return (await fetch("/api/control", { method: "POST", headers: Object.assign({ "Content-Type": "application/json" }, jeton ? { Authorization: "Bearer " + jeton } : {}), body: JSON.stringify({ action }) })).ok;
    } catch (_) { return false; }
  };
  // L'annulation ne suffit pas toujours : au début d'un programme, Bae relance aussitôt le compte à rebours. On
  // surveille, et on met en pause dès que le moteur part. Le message ne dit « annulé » que si c'est vérifié.
  const annulerDepart = async () => {
    await commander("wait");
    const fin = Date.now() + 9000;
    while (Date.now() < fin) {
      const e = await lireEtat(), phase = e && e.run && e.run.phase;
      if (e && phase !== "countdown" && phase !== "cooking") { window.BaeVoix.message(phase === "paused" ? "En pause" : "Départ annulé"); return; }
      if (phase === "cooking") await commander("pause");
      await new Promise((r) => setTimeout(r, 250));
    }
    window.BaeVoix.message("Attention : pause impossible, utilisez l'écran du robot");
  };
  const passer = (text) => { if (current && current.onresult) current.onresult({ resultIndex: 0, results: [[{ transcript: text, confidence: 1 }]] }); };
  window.__baeEntendu = async (text) => {
    text = String(text);
    const mots = text.toLowerCase().normalize("NFD").replace(/[\u0300-\u036f]/g, "");
    const pause = /\bpause\b/.test(mots), reprise = /reprend|continue|resume/.test(mots);
    if (!pause && !reprise) return passer(text);
    const etat = await lireEtat();
    const run = etat && etat.run, machine = etat && etat.machine;
    // « pause » pendant les 5 s avant un départ : Bae la refuse à ce moment-là, on annule donc la reprise
    if (pause && run && run.phase === "countdown") return annulerDepart();
    // « reprends » vaut accord pour mixer un contenu chaud : jamais à la voix. Dans le doute, on demande l'écran.
    if (!pause && !(run && run.phase === "paused" && /^(en pause|paused?|pausiert)\b/i.test(run.message || "") && machine && machine.tempC < 60)) {
      if (run) window.BaeVoix.message("Pour reprendre, touchez « Reprendre » à l'écran");
      return;
    }
    passer(text);
  };
  // appelé par l'appli : le micro écoute-t-il vraiment ? Sinon (lecture à voix haute, courte reprise entre deux phrases)
  // le bouton « Commandes » pâlit. La règle vaut aussi pour les boutons redessinés à chaque étape.
  window.__baeOreille = (ouverte) => {
    if (!document.getElementById("bae-oreille")) {
      const s = document.createElement("style"); s.id = "bae-oreille";
      s.textContent = "html.bae-sourd .vrow .vbtn.on:nth-child(2){opacity:.4}";
      document.head.appendChild(s);
    }
    document.documentElement.classList.toggle("bae-sourd", !ouverte);
  };
  // appelé par l'appli : l'écoute ne peut pas continuer, le bouton « Commandes » repasse à l'arrêt
  window.__baeEcouteFinie = () => {
    const mic = document.querySelectorAll(".vrow .vbtn")[1];
    if (mic && mic.classList.contains("on")) mic.click(); else current = null;
  };

  // toujours la voix de l'appli, même si le navigateur a la sienne : elle coupe le micro pendant qu'elle parle,
  // sinon le téléphone s'entendrait lire « suivant » ou « continue » et obéirait
  window.SpeechSynthesisUtterance = function (text) { this.text = text; this.lang = ""; this.rate = 1; this.voice = null; };
  Object.defineProperty(window, "speechSynthesis", { configurable: true, value: {
    speak: (u) => window.BaeVoix.dire(String(u.text || ""), String(u.lang || "fr-FR")),
    cancel: () => window.BaeVoix.taire(),
    getVoices: () => [],
  } });

  // page déjà dessinée avant l'arrivée de ce script : ses boutons ne connaissent pas encore le micro
  if (document.querySelector(".vrow")) window.dispatchEvent(new HashChangeEvent("hashchange"));
})();
