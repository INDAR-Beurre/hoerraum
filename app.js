const reducedMotion = matchMedia("(prefers-reduced-motion: reduce)");

/* ============================================================
   0. Scroll progress, sticky header & sliding active nav line
   ============================================================ */

const siteHeader = document.querySelector("[data-header]");
const progressBar = document.querySelector("[data-scroll-progress]");
const mainNav = document.querySelector("[data-nav]");
const navIndicator = mainNav ? mainNav.querySelector(".nav-indicator") : null;
const navLinks = mainNav ? Array.from(mainNav.querySelectorAll("a[href^='#']")) : [];
const navSections = navLinks
  .map(link => ({ link, el: document.querySelector(link.getAttribute("href")) }))
  .filter(item => item.el);

function moveNavIndicator(activeLink) {
  if (!navIndicator || !mainNav) return;
  if (!activeLink || activeLink.offsetParent === null) {
    navIndicator.classList.remove("is-visible");
    return;
  }
  const navRect = mainNav.getBoundingClientRect();
  const linkRect = activeLink.getBoundingClientRect();
  navIndicator.style.width = `${linkRect.width}px`;
  navIndicator.style.transform = `translateX(${linkRect.left - navRect.left}px)`;
  navIndicator.classList.add("is-visible");
}

let scrollRaf = 0;
function updateScrollChrome() {
  scrollRaf = 0;
  const y = window.scrollY;
  if (siteHeader) siteHeader.dataset.scrolled = y > 12 ? "true" : "false";

  if (progressBar) {
    const maxScroll = Math.max(1, document.documentElement.scrollHeight - window.innerHeight);
    const ratio = Math.max(0, Math.min(1, y / maxScroll));
    progressBar.style.transform = `scaleX(${ratio.toFixed(4)})`;
  }

  let current = null;
  const probeY = y + window.innerHeight * 0.32;
  navSections.forEach(item => {
    const top = item.el.getBoundingClientRect().top + y;
    if (probeY >= top) current = item.link;
  });
  navLinks.forEach(link => link.classList.toggle("is-current", link === current));
  moveNavIndicator(current);
}

const scheduleScrollChrome = () => {
  if (!scrollRaf) scrollRaf = requestAnimationFrame(updateScrollChrome);
};
updateScrollChrome();
window.addEventListener("scroll", scheduleScrollChrome, { passive: true });
window.addEventListener("resize", scheduleScrollChrome, { passive: true });

/* ============================================================
   Sliding Pill Engine for all .segmented controls
   ============================================================ */

const segmentedTrackers = [];

function initSegmented(container) {
  if (!container) return () => {};
  const thumb = document.createElement("span");
  thumb.className = "seg-thumb";
  thumb.setAttribute("aria-hidden", "true");
  container.prepend(thumb);
  container.classList.add("has-thumb", "no-anim");

  const sync = (instant = false) => {
    const active = container.querySelector('[aria-pressed="true"], [aria-selected="true"]');
    if (!active) return;
    if (instant) container.classList.add("no-anim");
    thumb.style.width = `${active.offsetWidth}px`;
    thumb.style.transform = `translateX(${active.offsetLeft}px)`;
    if (instant) {
      thumb.getBoundingClientRect();
      container.classList.remove("no-anim");
    }
  };

  requestAnimationFrame(() => sync(true));
  segmentedTrackers.push(sync);
  return sync;
}

document.querySelectorAll(".segmented").forEach(initSegmented);
if (document.fonts && document.fonts.ready) {
  document.fonts.ready.then(() => segmentedTrackers.forEach(sync => sync(true)));
}
window.addEventListener("resize", () => segmentedTrackers.forEach(sync => sync(true)), { passive: true });

/* ============================================================
   0b. Interactive 3D Isometric Stage (layer focus + parallax)
   ============================================================ */

const isoStage = document.querySelector("[data-iso-stage]");
const isoScene = document.querySelector("[data-iso-scene]");
const isoLayers = isoScene ? Array.from(isoScene.querySelectorAll("[data-iso-layer]")) : [];
let isoActive = 1;

function setIsoLayer(idx) {
  if (!isoLayers.length) return;
  isoActive = (idx + isoLayers.length) % isoLayers.length;
  isoLayers.forEach((layer, i) => {
    layer.classList.toggle("is-focused", i === isoActive);
  });
}

if (isoStage && isoScene) {
  isoLayers.forEach((layer, i) => {
    layer.addEventListener("click", () => setIsoLayer(i));
    layer.addEventListener("keydown", event => {
      if (event.key === "Enter" || event.key === " ") {
        event.preventDefault();
        setIsoLayer(i);
      }
    });
  });

  document.querySelectorAll("[data-iso-dir]").forEach(btn => {
    btn.addEventListener("click", () => setIsoLayer(isoActive + Number(btn.dataset.isoDir)));
  });

  if (!reducedMotion.matches && matchMedia("(pointer: fine)").matches) {
    let targetRx = 12;
    let targetRy = -14;
    let curRx = 12;
    let curRy = -14;
    let tiltRaf = 0;

    const animateTilt = () => {
      tiltRaf = 0;
      curRx += (targetRx - curRx) * 0.12;
      curRy += (targetRy - curRy) * 0.12;
      isoScene.style.transform = `rotateX(${curRx.toFixed(2)}deg) rotateY(${curRy.toFixed(2)}deg) rotateZ(-8deg)`;
      if (Math.abs(targetRx - curRx) > 0.06 || Math.abs(targetRy - curRy) > 0.06) {
        tiltRaf = requestAnimationFrame(animateTilt);
      }
    };

    isoStage.addEventListener("pointermove", event => {
      if (window.innerWidth <= 680) return;
      const rect = isoStage.getBoundingClientRect();
      const nx = ((event.clientX - rect.left) / rect.width) - 0.5;
      const ny = ((event.clientY - rect.top) / rect.height) - 0.5;
      targetRx = 12 - ny * 10;
      targetRy = -14 + nx * 12;
      if (!tiltRaf) tiltRaf = requestAnimationFrame(animateTilt);
    });

    isoStage.addEventListener("pointerleave", () => {
      targetRx = 12;
      targetRy = -14;
      if (!tiltRaf) tiltRaf = requestAnimationFrame(animateTilt);
    });
  }
}

/* ============================================================
   1. Interactive Hörraum Playtest (Swipe, 2-Newest Rule, Player)
   ============================================================ */

const EPISODE_SEED = [
  {
    id: "ep-1",
    show: "Podcast für Deutschland",
    title: "Wie sich die deutsche Bahn reformieren lässt",
    date: "Heute",
    durationLabel: "52 Min.",
    durationSec: 60,
    cover: "assets/images/cover-deutschland.webp",
    saved: false,
    manualHeard: null,
    wave: [22, 38, 54, 42, 68, 80, 61, 45, 72, 91, 77, 50, 34, 60, 84, 70, 52, 41, 64, 88, 94, 62, 48, 39, 55, 76, 82, 58, 44, 69, 90, 74, 53, 36, 58, 79, 85, 67, 46, 38, 63, 75, 59, 43, 66, 81, 68, 49, 37, 52, 64, 48, 33, 40],
    transcript: [
      { t: 0, text: "Warum Pünktlichkeit auf der Schiene vor allem an den überlasteten Knotenpunkten hängt." },
      { t: 14, text: "Die Generalsanierung der Hauptkorridore soll erstmals ganze Strecken am Stück erneuern." },
      { t: 30, text: "Für Pendler bedeutet das monatelange Umleitungen, bevor sich im Fahrplan etwas bessert." },
      { t: 46, text: "Im Gespräch ordnen wir ein, welche Reformen wirklich bis 2028 greifen können." }
    ]
  },
  {
    id: "ep-2",
    show: "Frühdenker",
    title: "Was der neue Bundeshaushalt für 2027 bedeutet",
    date: "Heute",
    durationLabel: "14 Min.",
    durationSec: 60,
    cover: "assets/images/cover-fruehdenker.webp",
    saved: true,
    manualHeard: null,
    wave: [30, 48, 62, 74, 56, 40, 66, 82, 71, 58, 44, 78, 88, 63, 49, 36, 52, 69, 80, 72, 51, 39, 64, 85, 76, 54, 42, 61, 73, 89, 68, 47, 35, 57, 79, 66, 50, 41, 68, 84, 72, 55, 43, 62, 74, 58, 45, 38, 53, 67, 52, 41, 32, 28],
    transcript: [
      { t: 0, text: "Guten Morgen aus Frankfurt. Drei Themen, die heute in Berlin auf der Tagesordnung stehen." },
      { t: 15, text: "Im Haushaltsausschuss geht es um die Spielräume bei Investitionen und Verteidigung." },
      { t: 31, text: "Zweitens blicken wir auf die neuen Zahlen der Industrie aus dem letzten Quartal." },
      { t: 45, text: "Zum Schluss der kurze Blick nach Brüssel und auf die Debatte um Strompreise." }
    ]
  },
  {
    id: "ep-3",
    show: "Frühdenker",
    title: "Warum die Zinsen im Euroraum langsamer sinken",
    date: "Gestern",
    durationLabel: "13 Min.",
    durationSec: 60,
    cover: "assets/images/cover-fruehdenker.webp",
    saved: false,
    manualHeard: null,
    wave: [26, 44, 59, 48, 72, 64, 52, 38, 61, 83, 69, 47, 35, 54, 76, 88, 65, 49, 41, 63, 79, 68, 51, 37, 56, 74, 81, 60, 45, 67, 86, 71, 50, 39, 58, 73, 62, 46, 34, 55, 78, 66, 49, 40, 60, 72, 57, 43, 36, 49, 58, 44, 31, 27],
    transcript: [
      { t: 0, text: "Die EZB bleibt vorsichtig, obwohl die Gesamtinflation weiter nachgibt." },
      { t: 16, text: "Vor allem bei Dienstleistungen steigen die Preise noch spürbar schneller als erhofft." },
      { t: 32, text: "Was das für Bauzinsen, Tagesgeld und die Kreditvergabe der Banken bedeutet." },
      { t: 47, text: "Unser Finanzkorrespondent erklärt die Signale aus dem EZB-Rat." }
    ]
  },
  {
    id: "ep-4",
    show: "Frühdenker",
    title: "Wie KI die Arbeit in Redaktionen verändert",
    date: "Vorgestern",
    durationLabel: "15 Min.",
    durationSec: 60,
    cover: "assets/images/cover-fruehdenker.webp",
    saved: false,
    manualHeard: null,
    wave: [24, 41, 66, 58, 45, 71, 85, 63, 47, 59, 77, 68, 43, 36, 62, 80, 74, 52, 38, 65, 89, 73, 55, 41, 58, 76, 64, 48, 37, 69, 82, 61, 45, 34, 57, 75, 83, 60, 46, 39, 64, 77, 54, 42, 61, 70, 53, 40, 35, 48, 56, 42, 30, 25],
    transcript: [
      { t: 0, text: "Transkription, Recherche und Übersetzung: Wo Sprachmodelle schon täglich mitlaufen." },
      { t: 15, text: "Entscheidend bleibt die Gegenprüfung von Quellen und Zitaten durch Redakteure." },
      { t: 31, text: "Warum offene Kennzeichnung das Vertrauen der Leser stärkt." },
      { t: 46, text: "Ein kurzer Blick in den Alltag von Audio- und Politikredaktionen." }
    ]
  },
  {
    id: "ep-5",
    show: "Wirtschaftspodcast",
    title: "Was Mittelständler für neue Investitionen brauchen",
    date: "Vor 3 Tagen",
    durationLabel: "38 Min.",
    durationSec: 60,
    cover: "assets/images/cover-wirtschaft.webp",
    saved: false,
    manualHeard: null,
    wave: [28, 46, 61, 54, 72, 86, 69, 51, 39, 64, 81, 74, 53, 42, 67, 89, 71, 56, 44, 62, 79, 66, 49, 37, 59, 82, 75, 58, 46, 65, 84, 68, 50, 38, 56, 73, 64, 48, 36, 58, 76, 62, 47, 39, 55, 68, 54, 41, 33, 46, 52, 39, 29, 24],
    transcript: [
      { t: 0, text: "Welche Hürden Familienunternehmen bei Genehmigungen und Finanzierung zuerst spüren." },
      { t: 15, text: "Im Gespräch berichten zwei Geschäftsführer aus Süddeutschland über ihre Standortpläne." },
      { t: 31, text: "Warum Fachkräftegewinnung inzwischen genauso wichtig ist wie die Energiekosten." },
      { t: 46, text: "Und welche Abschreibungsregeln kurzfristig wirklich Bewegung bringen könnten." }
    ]
  }
];

const EXTRA_EPISODES = [
  {
    id: "ep-new-1",
    show: "Frühdenker",
    title: "Energiepreise und Stromnetze im Winter",
    date: "Gerade eben",
    durationLabel: "12 Min.",
    durationSec: 60,
    cover: "assets/images/cover-fruehdenker.webp",
    saved: false,
    manualHeard: null,
    wave: [34, 58, 72, 60, 46, 78, 90, 68, 50, 40, 66, 84, 74, 52, 38, 62, 86, 76, 54, 44, 68, 82, 64, 48, 36, 60, 78, 70, 52, 42, 64, 80, 66, 48, 38, 56, 74, 62, 46, 34, 58, 72, 56, 42, 54, 66, 52, 40, 32, 46, 54, 40, 30, 26],
    transcript: [
      { t: 0, text: "Gerade erschienen: Die Netzentgelte und Speicherfragen für die kommenden Monate." },
      { t: 14, text: "Wo neue Trassen im Plan liegen und wo es weiter Engpässe zwischen Nord und Süd gibt." },
      { t: 30, text: "Welche Entlastungen Haushalte und Betriebe auf der nächsten Abrechnung sehen." },
      { t: 46, text: "Die Einschätzung aus der Wirtschaftsredaktion in Frankfurt." }
    ]
  },
  {
    id: "ep-new-2",
    show: "Wissen",
    title: "Wie Tiefseekabel das globale Internet tragen",
    date: "Gerade eben",
    durationLabel: "34 Min.",
    durationSec: 60,
    cover: "assets/images/cover-wissen.webp",
    saved: false,
    manualHeard: null,
    wave: [28, 46, 64, 78, 62, 44, 58, 84, 92, 70, 52, 40, 62, 76, 68, 48, 36, 54, 72, 86, 74, 56, 42, 60, 80, 66, 48, 38, 64, 88, 72, 54, 40, 56, 74, 64, 46, 34, 52, 70, 58, 44, 62, 76, 60, 46, 36, 50, 60, 46, 34, 28, 24, 22],
    transcript: [
      { t: 0, text: "Fast der gesamte Datenverkehr zwischen den Kontinenten läuft über Glasfasern am Meeresboden." },
      { t: 15, text: "Spezialschiffe reparieren beschädigte Leitungen in mehreren tausend Metern Tiefe." },
      { t: 32, text: "Wie neue Sensorik Störungen frühzeitig erkennt und Umleitungen schaltet." },
      { t: 47, text: "Warum Europa gerade in zusätzliche Redundanz im Nordatlantik investiert." }
    ]
  }
];

const playtestRoot = document.querySelector("[data-playtest]");
const episodeListEl = document.querySelector("#episode-list");
const feedFootEl = document.querySelector("#feed-foot");
const ruleToggle = document.querySelector("#rule-toggle");
const simulateBtn = document.querySelector("#simulate-new");
const undoToast = document.querySelector("#undo-toast");
const undoMessage = document.querySelector("#undo-message");
const undoBtn = document.querySelector("#undo-btn");
const toastTimerEl = document.querySelector("#toast-timer");

const nowPlayingEl = document.querySelector(".now-playing");
const playerCover = document.querySelector("#player-cover");
const playerShow = document.querySelector("#player-show");
const playerTitle = document.querySelector("#player-title");
const playerSave = document.querySelector("#player-save");
const waveStage = document.querySelector("#wave-stage");
const waveCanvas = document.querySelector("#wave-canvas");
const markerLayer = document.querySelector("#marker-layer");
const waveHover = document.querySelector("#wave-hover");
const waveHoverTip = document.querySelector("#wave-hover-tip");
const timeElapsedEl = document.querySelector("#time-elapsed");
const timeRemainingEl = document.querySelector("#time-remaining");
const sleepReadout = document.querySelector("#sleep-readout");
const playToggle = document.querySelector("#play-toggle");
const skipBackBtn = document.querySelector("#skip-back");
const skipFwdBtn = document.querySelector("#skip-fwd");
const sleepSelect = document.querySelector("#sleep-select");
const addMarkerBtn = document.querySelector("#add-marker");
const markerCountEl = document.querySelector("#marker-count");
const transcriptEl = document.querySelector("#transcript-lines");

let episodes = EPISODE_SEED.map(ep => ({ ...ep }));
let extraCursor = 0;
let activeId = episodes[0].id;
let keepTwoOpen = true;
let isPlaying = false;
let currentSec = 14;
let speed = 1;
let sleepMinutes = 0;
let markersByEpisode = { "ep-1": [14] };
let lastUndo = null;
let undoTimer = null;

/* Animation loop state for smooth waveform morphing & playhead glide */
let displayWave = episodes[0].wave.slice();
let glideFrom = 0;
let glideTo = 0;
let glideStart = 0;
let glideDuration = 0;
let loopRaf = 0;
let lastFrame = 0;

function formatTime(sec) {
  const s = Math.max(0, Math.floor(sec));
  const m = Math.floor(s / 60);
  const r = s % 60;
  return `${String(m).padStart(2, "0")}:${String(r).padStart(2, "0")}`;
}

function triggerClass(el, cls) {
  if (!el || reducedMotion.matches) return;
  el.classList.remove(cls);
  void el.offsetWidth;
  el.classList.add(cls);
}

function getEffectiveHeard(ep) {
  if (ep.manualHeard !== null) return ep.manualHeard;
  if (!keepTwoOpen) return false;
  const sameShow = episodes.filter(item => item.show === ep.show);
  const indexInShow = sameShow.findIndex(item => item.id === ep.id);
  return indexInShow >= 2;
}

function getActiveEpisode() {
  return episodes.find(ep => ep.id === activeId) || episodes[0];
}

function showUndo(message, restoreFn) {
  lastUndo = restoreFn;
  undoMessage.textContent = message;
  undoToast.hidden = false;
  if (toastTimerEl) {
    toastTimerEl.classList.remove("is-running");
    void toastTimerEl.offsetWidth;
    toastTimerEl.classList.add("is-running");
  }
  clearTimeout(undoTimer);
  undoTimer = setTimeout(() => {
    undoToast.hidden = true;
    lastUndo = null;
  }, 4500);
}

if (undoBtn) {
  undoBtn.addEventListener("click", () => {
    if (lastUndo) lastUndo();
    undoToast.hidden = true;
    lastUndo = null;
    clearTimeout(undoTimer);
  });
}

function toggleHeard(epId, targetHeard, triggerBtn) {
  const ep = episodes.find(item => item.id === epId);
  if (!ep) return;
  const prevManual = ep.manualHeard;
  const currentHeard = getEffectiveHeard(ep);
  const nextHeard = targetHeard === undefined ? !currentHeard : targetHeard;
  ep.manualHeard = nextHeard;
  renderEpisodes();
  if (triggerBtn) {
    const newBtn = episodeListEl.querySelector(`[data-heard-id="${epId}"]`);
    triggerClass(newBtn, "is-pop");
  }
  showUndo(nextHeard ? "Als gehört markiert" : "Wieder als ungehört markiert", () => {
    ep.manualHeard = prevManual;
    renderEpisodes();
  });
}

function toggleSaved(epId) {
  const ep = episodes.find(item => item.id === epId);
  if (!ep) return;
  ep.saved = !ep.saved;
  renderEpisodes();
  syncPlayerHeader();
  const rowBtn = episodeListEl.querySelector(`[data-save-id="${epId}"]`);
  triggerClass(rowBtn, "is-pop");
  if (epId === activeId) triggerClass(playerSave, "is-pop");
}

function selectEpisode(epId, autoPlay = false) {
  const ep = episodes.find(item => item.id === epId);
  if (!ep) return;
  const changed = activeId !== ep.id;
  activeId = ep.id;
  if (changed) {
    glideDuration = 0;
    currentSec = 0;
    triggerClass(nowPlayingEl, "is-swapping");
  }
  if (autoPlay) setPlaying(true);
  renderEpisodes();
  syncPlayerHeader();
  renderTranscript();
  renderMarkers();
  updateTimeUI();
  ensureLoop();
}

function bindSwipe(rowEl, bgEl, epId) {
  let startX = 0;
  let startY = 0;
  let dx = 0;
  let tracking = false;
  let horizontal = false;

  const checkSvg = `<svg viewBox="0 0 20 20" aria-hidden="true"><path d="M4.5 10.5 8 14l7.5-8" /></svg>`;
  const undoSvg = `<svg viewBox="0 0 20 20" aria-hidden="true"><path d="M7 7 4 10l3 3M5 10h7a3.5 3.5 0 1 1 0 7h-2" /></svg>`;

  rowEl.addEventListener("pointerdown", event => {
    if (event.target.closest("button")) return;
    startX = event.clientX;
    startY = event.clientY;
    dx = 0;
    tracking = true;
    horizontal = false;
    rowEl.setPointerCapture(event.pointerId);
  });

  rowEl.addEventListener("pointermove", event => {
    if (!tracking) return;
    const moveX = event.clientX - startX;
    const moveY = event.clientY - startY;
    if (!horizontal) {
      if (Math.abs(moveX) > 9 && Math.abs(moveX) > Math.abs(moveY)) {
        horizontal = true;
        rowEl.classList.add("is-dragging");
      } else if (Math.abs(moveY) > 10) {
        tracking = false;
        return;
      } else {
        return;
      }
    }
    const sign = Math.sign(moveX);
    const abs = Math.abs(moveX);
    const damped = abs <= 68 ? abs : 68 + (abs - 68) * 0.32;
    dx = sign * Math.min(108, damped);
    rowEl.style.transform = `translateX(${dx}px)`;

    const armed = Math.abs(dx) >= 56;
    if (dx > 12) {
      bgEl.className = `swipe-bg dir-right${armed ? " is-armed" : ""}`;
      bgEl.innerHTML = `<span class="swipe-pill">${checkSvg}Gehört</span>`;
    } else if (dx < -12) {
      bgEl.className = `swipe-bg dir-left${armed ? " is-armed" : ""}`;
      bgEl.innerHTML = `<span class="swipe-pill">${undoSvg}Ungehört</span>`;
    } else {
      bgEl.className = "swipe-bg";
      bgEl.innerHTML = "";
    }
  });

  const finish = () => {
    if (!tracking) return;
    tracking = false;
    rowEl.classList.remove("is-dragging");
    rowEl.style.transform = "";
    bgEl.className = "swipe-bg";
    bgEl.innerHTML = "";
    if (horizontal && dx >= 56) {
      toggleHeard(epId, true, true);
    } else if (horizontal && dx <= -56) {
      toggleHeard(epId, false, true);
    }
  };

  rowEl.addEventListener("pointerup", finish);
  rowEl.addEventListener("pointercancel", finish);
}

function renderEpisodes(enterId = null) {
  if (!episodeListEl) return;
  episodeListEl.innerHTML = "";
  episodes.forEach(ep => {
    const heard = getEffectiveHeard(ep);
    const li = document.createElement("li");
    li.className = "episode-item";
    if (ep.id === enterId) li.classList.add("ep-enter");

    const bg = document.createElement("div");
    bg.className = "swipe-bg";
    bg.setAttribute("aria-hidden", "true");

    const row = document.createElement("div");
    row.className = "episode-row";
    if (ep.id === activeId) row.classList.add("is-selected");
    if (heard) row.classList.add("is-heard");

    const img = document.createElement("img");
    img.className = "ep-cover";
    img.src = ep.cover;
    img.alt = ep.show;
    img.width = 52;
    img.height = 52;
    img.addEventListener("click", () => selectEpisode(ep.id, true));

    const body = document.createElement("div");
    body.className = "ep-body";
    body.addEventListener("click", () => selectEpisode(ep.id, false));

    const title = document.createElement("span");
    title.className = "ep-title";
    title.textContent = ep.title;

    const meta = document.createElement("span");
    meta.className = "ep-meta";
    meta.appendChild(document.createTextNode(`${ep.show} · ${ep.date} · ${ep.durationLabel}`));
    if (heard) {
      const state = document.createElement("span");
      state.className = "ep-state";
      state.textContent = "· Gehört";
      meta.appendChild(state);
    }

    body.append(title, meta);

    const actions = document.createElement("div");
    actions.className = "ep-actions";

    const heardBtn = document.createElement("button");
    heardBtn.type = "button";
    heardBtn.className = "row-icon-btn";
    heardBtn.dataset.heardId = ep.id;
    heardBtn.setAttribute("aria-label", heard ? "Als ungehört markieren" : "Als gehört markieren");
    heardBtn.setAttribute("aria-pressed", String(heard));
    heardBtn.innerHTML = `<svg viewBox="0 0 20 20" aria-hidden="true"><path d="M4.5 10.5 8 14l7.5-8" /></svg>`;
    heardBtn.addEventListener("click", () => toggleHeard(ep.id, undefined, true));

    const saveBtn = document.createElement("button");
    saveBtn.type = "button";
    saveBtn.className = "row-icon-btn";
    saveBtn.dataset.saveId = ep.id;
    saveBtn.setAttribute("aria-label", ep.saved ? "Von Merkliste entfernen" : "Folge merken");
    saveBtn.setAttribute("aria-pressed", String(ep.saved));
    saveBtn.innerHTML = `<svg class="bookmark-svg" viewBox="0 0 20 20" aria-hidden="true"><path d="M5 3.5h10v13l-5-3.4-5 3.4v-13Z" /></svg>`;
    saveBtn.addEventListener("click", () => toggleSaved(ep.id));

    actions.append(heardBtn, saveBtn);
    row.append(img, body, actions);
    li.append(bg, row);
    episodeListEl.appendChild(li);

    bindSwipe(row, bg, ep.id);
  });

  if (feedFootEl) {
    const heardCount = episodes.filter(ep => getEffectiveHeard(ep)).length;
    const openCount = episodes.length - heardCount;
    const savedCount = episodes.filter(ep => ep.saved).length;
    feedFootEl.textContent = `${openCount} offen · ${heardCount} gehört · ${savedCount} gemerkt`;
  }
}

function syncPlayerHeader() {
  const ep = getActiveEpisode();
  playerCover.src = ep.cover;
  playerCover.alt = ep.show;
  playerShow.textContent = ep.show;
  playerTitle.textContent = ep.title;
  playerSave.setAttribute("aria-pressed", String(ep.saved));
}

function renderTranscript() {
  const ep = getActiveEpisode();
  transcriptEl.innerHTML = "";
  ep.transcript.forEach((line, idx) => {
    const li = document.createElement("li");
    const btn = document.createElement("button");
    btn.type = "button";
    btn.className = "transcript-line";
    btn.dataset.t = String(line.t);
    btn.dataset.idx = String(idx);
    btn.innerHTML = `<span class="transcript-time">${formatTime(line.t)}</span><span>${line.text}</span>`;
    btn.addEventListener("click", () => {
      glideToSec(line.t);
      setPlaying(true);
    });
    li.appendChild(btn);
    transcriptEl.appendChild(li);
  });
  highlightTranscript();
}

function highlightTranscript() {
  const ep = getActiveEpisode();
  let activeIdx = 0;
  ep.transcript.forEach((line, idx) => {
    if (currentSec >= line.t - 0.15) activeIdx = idx;
  });
  transcriptEl.querySelectorAll(".transcript-line").forEach((btn, idx) => {
    btn.classList.toggle("is-active", idx === activeIdx);
  });
}

function renderMarkers(newStamp = null) {
  const ep = getActiveEpisode();
  const list = markersByEpisode[ep.id] || [];
  markerLayer.innerHTML = "";
  list.forEach(sec => {
    const pin = document.createElement("button");
    pin.type = "button";
    pin.className = "marker-pin";
    if (sec === newStamp) pin.classList.add("is-new");
    pin.style.left = `${(sec / ep.durationSec) * 100}%`;
    pin.setAttribute("aria-label", `Zu Zeitmarke ${formatTime(sec)} springen`);
    pin.title = `Zeitmarke ${formatTime(sec)}`;
    pin.addEventListener("click", event => {
      event.stopPropagation();
      glideToSec(sec);
    });
    markerLayer.appendChild(pin);
  });
  markerCountEl.textContent = list.length === 1 ? "1 Zeitmarke" : list.length > 1 ? `${list.length} Zeitmarken` : "";
}

function drawWaveform(now = performance.now()) {
  if (!waveCanvas || !playtestRoot) return false;
  const ep = getActiveEpisode();
  const rect = waveCanvas.getBoundingClientRect();
  const dpr = Math.min(window.devicePixelRatio || 1, 2);
  const w = Math.max(240, Math.round(rect.width || 420));
  const h = Math.max(44, Math.round(rect.height || 52));
  if (waveCanvas.width !== w * dpr || waveCanvas.height !== h * dpr) {
    waveCanvas.width = w * dpr;
    waveCanvas.height = h * dpr;
  }
  const ctx = waveCanvas.getContext("2d");
  ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
  ctx.clearRect(0, 0, w, h);

  const styles = getComputedStyle(playtestRoot);
  const activeColor = styles.getPropertyValue("--pt-accent").trim() || "#6b35d8";
  const idleColor = styles.getPropertyValue("--pt-bar-idle").trim() || "#d9d0e8";

  const targetBars = ep.wave;
  let morphing = false;
  if (displayWave.length !== targetBars.length) {
    displayWave = targetBars.slice();
  } else if (!reducedMotion.matches) {
    for (let i = 0; i < targetBars.length; i++) {
      const diff = targetBars[i] - displayWave[i];
      if (Math.abs(diff) > 0.35) {
        displayWave[i] += diff * 0.2;
        morphing = true;
      } else {
        displayWave[i] = targetBars[i];
      }
    }
  } else {
    displayWave = targetBars.slice();
  }

  const progress = currentSec / ep.durationSec;
  const gap = 3;
  const barW = Math.max(2, (w - gap * (displayWave.length - 1)) / displayWave.length);
  const midY = h / 2;
  const phase = isPlaying && !reducedMotion.matches ? now * 0.0065 * speed : 0;

  displayWave.forEach((val, i) => {
    const ratio = i / displayWave.length;
    const isPlayed = ratio <= progress;
    const dist = Math.abs(ratio - progress);
    const wavePulse = isPlaying && dist < 0.09 && !reducedMotion.matches
      ? Math.sin(phase - i * 0.55) * (1 - dist / 0.09) * 11
      : 0;
    const barH = Math.max(5, ((val + wavePulse) / 100) * (h - 6));
    const x = i * (barW + gap);
    const y = midY - barH / 2;
    ctx.fillStyle = isPlayed ? activeColor : idleColor;
    ctx.beginPath();
    ctx.roundRect(x, y, barW, barH, 2);
    ctx.fill();
  });

  return morphing;
}

function updateTimeUI() {
  const ep = getActiveEpisode();
  timeElapsedEl.textContent = formatTime(currentSec);
  timeRemainingEl.textContent = `-${formatTime(Math.max(0, ep.durationSec - currentSec))}`;
  waveStage.setAttribute("aria-valuenow", String(Math.floor(currentSec)));
  highlightTranscript();
}

function seekTo(sec) {
  const ep = getActiveEpisode();
  glideDuration = 0;
  currentSec = Math.max(0, Math.min(ep.durationSec, sec));
  updateTimeUI();
  drawWaveform();
}

function glideToSec(sec) {
  const ep = getActiveEpisode();
  const clamped = Math.max(0, Math.min(ep.durationSec, sec));
  if (reducedMotion.matches || Math.abs(clamped - currentSec) < 0.5) {
    seekTo(clamped);
    return;
  }
  glideFrom = currentSec;
  glideTo = clamped;
  glideStart = performance.now();
  glideDuration = 260;
  ensureLoop();
}

function setPlaying(next) {
  isPlaying = next;
  playToggle.setAttribute("aria-pressed", String(isPlaying));
  playToggle.setAttribute("aria-label", isPlaying ? "Pausieren" : "Abspielen");
  if (isPlaying) {
    lastFrame = performance.now();
    ensureLoop();
  } else {
    drawWaveform();
  }
}

function ensureLoop() {
  if (!loopRaf) {
    lastFrame = performance.now();
    loopRaf = requestAnimationFrame(frame);
  }
}

function frame(now) {
  loopRaf = 0;
  const dt = Math.min(0.1, (now - lastFrame) / 1000);
  lastFrame = now;
  const ep = getActiveEpisode();
  let keepGoing = false;

  if (glideDuration > 0) {
    const t = Math.min(1, (now - glideStart) / glideDuration);
    const eased = 1 - Math.pow(1 - t, 3);
    currentSec = glideFrom + (glideTo - glideFrom) * eased;
    if (t >= 1) {
      currentSec = glideTo;
      glideDuration = 0;
    } else {
      keepGoing = true;
    }
    updateTimeUI();
  } else if (isPlaying) {
    currentSec += dt * speed;
    if (currentSec >= ep.durationSec) {
      currentSec = 0;
      setPlaying(false);
    } else {
      keepGoing = true;
    }
    updateTimeUI();
  }

  const morphing = drawWaveform(now);
  if (keepGoing || morphing || isPlaying) {
    loopRaf = requestAnimationFrame(frame);
  }
}

/* Playtest controls */
if (playtestRoot) {
  const themeGroup = playtestRoot.querySelector('[aria-label="Darstellung der Vorschau"]');
  const speedGroup = playtestRoot.querySelector('[aria-label="Wiedergabetempo"]');

  document.querySelectorAll("[data-theme-btn]").forEach(btn => {
    btn.addEventListener("click", () => {
      playtestRoot.dataset.theme = btn.dataset.themeBtn;
      document.querySelectorAll("[data-theme-btn]").forEach(b => {
        b.setAttribute("aria-pressed", String(b === btn));
      });
      segmentedTrackers.forEach(sync => sync(false));
      requestAnimationFrame(() => drawWaveform());
    });
  });

  ruleToggle.addEventListener("change", () => {
    keepTwoOpen = ruleToggle.checked;
    renderEpisodes();
  });

  simulateBtn.addEventListener("click", () => {
    const nextEp = { ...EXTRA_EPISODES[extraCursor % EXTRA_EPISODES.length] };
    extraCursor += 1;
    nextEp.id = `ep-sim-${extraCursor}`;
    episodes = [nextEp, ...episodes.slice(0, 5)];
    renderEpisodes(nextEp.id);
    showUndo("Neue Folge geladen", () => {
      episodes = episodes.filter(e => e.id !== nextEp.id);
      renderEpisodes();
    });
  });

  playToggle.addEventListener("click", () => setPlaying(!isPlaying));
  skipBackBtn.addEventListener("click", () => {
    triggerClass(skipBackBtn, "nudge-back");
    glideToSec(currentSec - 10);
  });
  skipFwdBtn.addEventListener("click", () => {
    triggerClass(skipFwdBtn, "nudge-fwd");
    glideToSec(currentSec + 30);
  });
  playerSave.addEventListener("click", () => toggleSaved(activeId));

  document.querySelectorAll("[data-speed]").forEach(btn => {
    btn.addEventListener("click", () => {
      speed = Number(btn.dataset.speed);
      document.querySelectorAll("[data-speed]").forEach(b => {
        b.setAttribute("aria-pressed", String(b === btn));
      });
      if (speedGroup) segmentedTrackers.forEach(sync => sync(false));
    });
  });

  sleepSelect.addEventListener("change", () => {
    sleepMinutes = Number(sleepSelect.value);
    if (sleepMinutes > 0) {
      sleepReadout.textContent = `Timer: ${sleepMinutes} Min.`;
      sleepReadout.hidden = false;
    } else {
      sleepReadout.hidden = true;
    }
  });

  addMarkerBtn.addEventListener("click", () => {
    const list = markersByEpisode[activeId] || [];
    const stamp = Math.round(currentSec);
    if (!list.includes(stamp)) {
      markersByEpisode[activeId] = [...list, stamp].sort((a, b) => a - b);
      renderMarkers(stamp);
    } else {
      renderMarkers(stamp);
    }
    triggerClass(addMarkerBtn, "is-pop");
  });

  const ratioFromPointer = event => {
    const rect = waveStage.getBoundingClientRect();
    const innerX = Math.max(0, Math.min(rect.width - 20, event.clientX - rect.left - 10));
    const pct = innerX / Math.max(1, rect.width - 20);
    return { pct, innerX };
  };

  let scrubbing = false;
  waveStage.addEventListener("pointerdown", event => {
    if (event.target.closest(".marker-pin")) return;
    scrubbing = true;
    waveStage.setPointerCapture(event.pointerId);
    const { pct } = ratioFromPointer(event);
    seekTo(pct * getActiveEpisode().durationSec);
  });
  waveStage.addEventListener("pointermove", event => {
    const { pct, innerX } = ratioFromPointer(event);
    if (waveHover && waveHoverTip && event.pointerType === "mouse") {
      waveHover.style.transform = `translateX(${innerX}px)`;
      waveHoverTip.textContent = formatTime(pct * getActiveEpisode().durationSec);
      waveHover.classList.add("is-visible");
    }
    if (scrubbing) seekTo(pct * getActiveEpisode().durationSec);
  });
  waveStage.addEventListener("pointerleave", () => {
    if (waveHover) waveHover.classList.remove("is-visible");
  });
  waveStage.addEventListener("pointerup", () => { scrubbing = false; });
  waveStage.addEventListener("pointercancel", () => { scrubbing = false; });
  waveStage.addEventListener("keydown", event => {
    if (event.key === "ArrowRight") { event.preventDefault(); glideToSec(currentSec + 5); }
    if (event.key === "ArrowLeft") { event.preventDefault(); glideToSec(currentSec - 5); }
  });

  window.addEventListener("resize", () => drawWaveform(), { passive: true });
  void themeGroup;

  renderEpisodes();
  syncPlayerHeader();
  renderTranscript();
  renderMarkers();
  updateTimeUI();
  drawWaveform();
}

/* ============================================================
   2. Fluid Real Android 14 Screenshots Gallery
   ============================================================ */

const SCREENS = [
  {
    key: "heute",
    img: "assets/images/01-heute.webp",
    alt: "Hörraum 1.7.1 auf Android 14: Ansicht Heute mit aktueller Folge, Sendungen und neuen Episoden",
    desc: "Die aktuelle Folge steht ganz oben, darunter deine Sendungen und neue Episoden. Mit „Alle herunterladen“ kommen alle sichtbaren Folgen auf einmal aufs Gerät."
  },
  {
    key: "suche",
    img: "assets/images/02-suche.webp",
    alt: "Suche in Hörraum mit Filtern und Übersicht der Podcast-Cover",
    desc: "Suche nach Sendungen oder einzelnen Folgen und filtere direkt nach Transkript, kurzen Episoden bis 15 Minuten oder Offline-Downloads."
  },
  {
    key: "player",
    img: "assets/images/07-player.webp",
    alt: "Hörraum Player mit Cover, Tempo, Zeitmarken, Schlaftimer, Warteschlange und Transkript",
    desc: "Voice Boost hebt Stimmen im Mix deutlicher hervor. Tempo, Schlaftimer, Zeitmarken, Warteschlange und das komplette Transkript liegen direkt unter dem Cover."
  },
  {
    key: "shownotes",
    img: "assets/images/08-shownotes.webp",
    alt: "Shownotes in Hörraum mit formatiertem Text und antippbaren Zeitstempeln",
    desc: "Formatierte Shownotes bleiben offline lesbar. Ein Tipp auf einen Zeitstempel springt direkt zur passenden Stelle der Folge."
  },
  {
    key: "mediathek",
    img: "assets/images/04-mediathek.webp",
    alt: "Mediathek in Hörraum mit Gemerkt, Downloads, Verlauf, Zeitmarken, Abos und RSS-Import",
    desc: "Hier liegen gemerkte Folgen, Downloads, Verlauf, Zeitmarken und deine Abos. Außerdem fügst du hier eigene RSS-Feeds hinzu oder importierst lokale Audiodateien."
  },
  {
    key: "faz",
    img: "assets/images/03-faz-plus.webp",
    alt: "FAZ+ in Hörraum mit geschützten Podcast-Folgen nach Sendung sortiert",
    desc: "Alle geschützten F.A.Z.-Folgen getrennt nach Sendung. Über das Konto-Symbol oben rechts meldest du dich direkt bei FAZ.NET an."
  }
];

const gTabs = Array.from(document.querySelectorAll(".gallery-tabs [role='tab']"));
const gPanel = document.querySelector("#gallery-panel");
const gMainSlot = document.querySelector('[data-slot="current"]');
const gMainImg = document.querySelector("#gallery-main-img");
const gPrevSlot = document.querySelector('[data-slot="prev"]');
const gNextSlot = document.querySelector('[data-slot="next"]');
const gDesc = document.querySelector("#gallery-desc");
const gCounter = document.querySelector("[data-gallery-index]");
const gDeck = document.querySelector("[data-deck]");
let gIndex = 0;

function selectGallery(nextIndex, focusTab = false, explicitDir = null) {
  const prevIndex = gIndex;
  const dir = explicitDir !== null ? explicitDir : (nextIndex >= prevIndex ? 1 : -1);
  gIndex = (nextIndex + SCREENS.length) % SCREENS.length;
  const prevIdx = (gIndex - 1 + SCREENS.length) % SCREENS.length;
  const nextIdx = (gIndex + 1) % SCREENS.length;
  const currentScreen = SCREENS[gIndex];

  gTabs.forEach((tab, i) => {
    const active = i === gIndex;
    tab.setAttribute("aria-selected", String(active));
    tab.tabIndex = active ? 0 : -1;
  });
  segmentedTrackers.forEach(sync => sync(false));

  gMainImg.src = currentScreen.img;
  gMainImg.alt = currentScreen.alt;
  gPrevSlot.querySelector("img").src = SCREENS[prevIdx].img;
  gNextSlot.querySelector("img").src = SCREENS[nextIdx].img;
  gDesc.textContent = currentScreen.desc;
  gCounter.textContent = String(gIndex + 1);
  gPanel.setAttribute("aria-labelledby", gTabs[gIndex].id);

  if (prevIndex !== gIndex) {
    triggerClass(gMainSlot, dir >= 0 ? "slide-next" : "slide-prev");
    triggerClass(gDesc, "is-fading");
  }
  if (focusTab) gTabs[gIndex].focus();
}

gTabs.forEach((tab, i) => {
  tab.addEventListener("click", () => selectGallery(i));
  tab.addEventListener("keydown", event => {
    if (event.key === "ArrowRight") { event.preventDefault(); selectGallery(gIndex + 1, true, 1); }
    if (event.key === "ArrowLeft") { event.preventDefault(); selectGallery(gIndex - 1, true, -1); }
    if (event.key === "Home") { event.preventDefault(); selectGallery(0, true, -1); }
    if (event.key === "End") { event.preventDefault(); selectGallery(SCREENS.length - 1, true, 1); }
  });
});

document.querySelectorAll("[data-dir]").forEach(btn => {
  const d = Number(btn.dataset.dir);
  btn.addEventListener("click", () => selectGallery(gIndex + d, false, d));
});

if (gPrevSlot) gPrevSlot.addEventListener("click", () => selectGallery(gIndex - 1, false, -1));
if (gNextSlot) gNextSlot.addEventListener("click", () => selectGallery(gIndex + 1, false, 1));

/* Live touch-follow drag on Android gallery */
if (gDeck && gMainSlot) {
  let startX = null;
  let startY = null;
  let dragX = 0;
  let horizontal = false;

  gDeck.addEventListener("pointerdown", event => {
    if (event.pointerType === "mouse") return;
    startX = event.clientX;
    startY = event.clientY;
    dragX = 0;
    horizontal = false;
  });

  gDeck.addEventListener("pointermove", event => {
    if (startX === null) return;
    const mx = event.clientX - startX;
    const my = event.clientY - startY;
    if (!horizontal) {
      if (Math.abs(mx) > 10 && Math.abs(mx) > Math.abs(my)) {
        horizontal = true;
        gMainSlot.classList.add("is-dragging");
      } else if (Math.abs(my) > 12) {
        startX = null;
        return;
      } else {
        return;
      }
    }
    dragX = Math.max(-110, Math.min(110, mx * 0.5));
    gMainSlot.style.transform = `translateX(${dragX}px) rotate(${(dragX * 0.025).toFixed(2)}deg)`;
  });

  const endDeckDrag = () => {
    if (startX === null) return;
    startX = null;
    gMainSlot.classList.remove("is-dragging");
    gMainSlot.style.transform = "";
    if (horizontal && Math.abs(dragX) > 26) {
      const dir = dragX < 0 ? 1 : -1;
      selectGallery(gIndex + dir, false, dir);
    }
    horizontal = false;
    dragX = 0;
  };

  gDeck.addEventListener("pointerup", endDeckDrag);
  gDeck.addEventListener("pointercancel", endDeckDrag);
}

/* ============================================================
   3. Subtle Scroll Choreography (never blocks visibility)
   ============================================================ */

if ("IntersectionObserver" in window && !reducedMotion.matches) {
  const targets = [
    ...document.querySelectorAll(".playtest-section .section-head, .playtest"),
    ...document.querySelectorAll(".gallery-section .section-head, .gallery-stage"),
    ...document.querySelectorAll(".privacy-section .section-head, .flow-node, .flow-device"),
    ...document.querySelectorAll(".pillar"),
    ...document.querySelectorAll(".download-main, .release-details")
  ];

  const reveal = el => el.classList.add("is-in");
  const io = new IntersectionObserver(entries => {
    entries.forEach(entry => {
      if (!entry.isIntersecting) return;
      reveal(entry.target);
      io.unobserve(entry.target);
    });
  }, { threshold: 0.05, rootMargin: "0px 0px 40px 0px" });

  targets.forEach((el, idx) => {
    const siblingIndex = Array.from(el.parentElement ? el.parentElement.children : []).indexOf(el);
    el.style.setProperty("--stagger", `${Math.min(siblingIndex, 3) * 65}ms`);
    el.classList.add("reveal-item");
    if (el.getBoundingClientRect().top <= window.innerHeight * 1.05) {
      reveal(el);
    } else {
      io.observe(el);
    }
    void idx;
  });
}

/* ============================================================
   4. Checksum copy button
   ============================================================ */

const copyButton = document.querySelector(".copy-button");
const copyStatus = document.querySelector(".copy-status");
if (copyButton && copyStatus) {
  copyButton.addEventListener("click", async () => {
    try {
      await navigator.clipboard.writeText(copyButton.dataset.copy);
    } catch {
      const range = document.createRange();
      range.selectNodeContents(copyButton.closest("details").querySelector(".checksum-hash"));
      const selection = window.getSelection();
      selection.removeAllRanges();
      selection.addRange(range);
      document.execCommand("copy");
    }
    triggerClass(copyButton, "is-pop");
    copyButton.textContent = "Kopiert";
    copyStatus.textContent = "Prüfsumme kopiert.";
    setTimeout(() => {
      copyButton.textContent = "Kopieren";
      copyStatus.textContent = "";
    }, 2400);
  });
}
