const reducedMotion = matchMedia("(prefers-reduced-motion: reduce)");

/* Sticky header scroll separation */
const siteHeader = document.querySelector("[data-header]");
if (siteHeader) {
  const onScroll = () => {
    siteHeader.dataset.scrolled = window.scrollY > 12 ? "true" : "false";
  };
  onScroll();
  window.addEventListener("scroll", onScroll, { passive: true });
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

const playerCover = document.querySelector("#player-cover");
const playerShow = document.querySelector("#player-show");
const playerTitle = document.querySelector("#player-title");
const playerSave = document.querySelector("#player-save");
const waveStage = document.querySelector("#wave-stage");
const waveCanvas = document.querySelector("#wave-canvas");
const markerLayer = document.querySelector("#marker-layer");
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
let rafId = null;
let lastFrame = 0;

function formatTime(sec) {
  const s = Math.max(0, Math.floor(sec));
  const m = Math.floor(s / 60);
  const r = s % 60;
  return `${String(m).padStart(2, "0")}:${String(r).padStart(2, "0")}`;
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

function toggleHeard(epId, targetHeard) {
  const ep = episodes.find(item => item.id === epId);
  if (!ep) return;
  const prevManual = ep.manualHeard;
  const currentHeard = getEffectiveHeard(ep);
  const nextHeard = targetHeard === undefined ? !currentHeard : targetHeard;
  ep.manualHeard = nextHeard;
  renderEpisodes();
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
}

function selectEpisode(epId, autoPlay = false) {
  const ep = episodes.find(item => item.id === epId);
  if (!ep) return;
  const changed = activeId !== ep.id;
  activeId = ep.id;
  if (changed) currentSec = 0;
  if (autoPlay) setPlaying(true);
  renderEpisodes();
  syncPlayerHeader();
  renderTranscript();
  renderMarkers();
  drawWaveform();
  updateTimeUI();
}

function bindSwipe(rowEl, bgEl, epId) {
  let startX = 0;
  let startY = 0;
  let dx = 0;
  let tracking = false;
  let horizontal = false;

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
      if (Math.abs(moveX) > 10 && Math.abs(moveX) > Math.abs(moveY)) {
        horizontal = true;
        rowEl.classList.add("is-dragging");
      } else if (Math.abs(moveY) > 10) {
        tracking = false;
        return;
      } else {
        return;
      }
    }
    dx = Math.max(-108, Math.min(108, moveX));
    rowEl.style.transform = `translateX(${dx}px)`;
    if (dx > 14) {
      bgEl.className = "swipe-bg dir-right";
      bgEl.textContent = "Gehört";
    } else if (dx < -14) {
      bgEl.className = "swipe-bg dir-left";
      bgEl.textContent = "Ungehört";
    } else {
      bgEl.className = "swipe-bg";
      bgEl.textContent = "";
    }
  });

  const finish = () => {
    if (!tracking) return;
    tracking = false;
    rowEl.classList.remove("is-dragging");
    rowEl.style.transform = "";
    bgEl.className = "swipe-bg";
    bgEl.textContent = "";
    if (horizontal && dx > 56) {
      toggleHeard(epId, true);
    } else if (horizontal && dx < -56) {
      toggleHeard(epId, false);
    }
  };

  rowEl.addEventListener("pointerup", finish);
  rowEl.addEventListener("pointercancel", finish);
}

function renderEpisodes() {
  if (!episodeListEl) return;
  episodeListEl.innerHTML = "";
  episodes.forEach(ep => {
    const heard = getEffectiveHeard(ep);
    const li = document.createElement("li");
    li.className = "episode-item";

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
    const baseText = document.createTextNode(`${ep.show} · ${ep.date} · ${ep.durationLabel}`);
    meta.appendChild(baseText);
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
    heardBtn.setAttribute("aria-label", heard ? "Als ungehört markieren" : "Als gehört markieren");
    heardBtn.setAttribute("aria-pressed", String(heard));
    heardBtn.innerHTML = `<svg viewBox="0 0 20 20" aria-hidden="true"><path d="M4.5 10.5 8 14l7.5-8" /></svg>`;
    heardBtn.addEventListener("click", () => toggleHeard(ep.id));

    const saveBtn = document.createElement("button");
    saveBtn.type = "button";
    saveBtn.className = "row-icon-btn";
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
      seekTo(line.t);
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
    if (currentSec >= line.t) activeIdx = idx;
  });
  transcriptEl.querySelectorAll(".transcript-line").forEach((btn, idx) => {
    btn.classList.toggle("is-active", idx === activeIdx);
  });
}

function renderMarkers() {
  const ep = getActiveEpisode();
  const list = markersByEpisode[ep.id] || [];
  markerLayer.innerHTML = "";
  list.forEach(sec => {
    const pin = document.createElement("span");
    pin.className = "marker-pin";
    pin.style.left = `${(sec / ep.durationSec) * 100}%`;
    markerLayer.appendChild(pin);
  });
  markerCountEl.textContent = list.length === 1 ? "1 Zeitmarke" : list.length > 1 ? `${list.length} Zeitmarken` : "";
}

function drawWaveform() {
  if (!waveCanvas || !playtestRoot) return;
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

  const bars = ep.wave;
  const progress = currentSec / ep.durationSec;
  const gap = 3;
  const barW = Math.max(2, (w - gap * (bars.length - 1)) / bars.length);
  const midY = h / 2;
  const pulsePhase = isPlaying && !reducedMotion.matches ? performance.now() * 0.006 * speed : 0;

  bars.forEach((val, i) => {
    const ratio = i / bars.length;
    const isPlayed = ratio <= progress;
    const nearHead = Math.abs(ratio - progress) < 0.045;
    const wobble = isPlaying && nearHead && !reducedMotion.matches ? Math.sin(pulsePhase + i) * 7 : 0;
    const barH = Math.max(5, ((val + wobble) / 100) * (h - 6));
    const x = i * (barW + gap);
    const y = midY - barH / 2;
    ctx.fillStyle = isPlayed ? activeColor : idleColor;
    ctx.beginPath();
    ctx.roundRect(x, y, barW, barH, 2);
    ctx.fill();
  });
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
  currentSec = Math.max(0, Math.min(ep.durationSec, sec));
  updateTimeUI();
  drawWaveform();
}

function setPlaying(next) {
  isPlaying = next;
  playToggle.setAttribute("aria-pressed", String(isPlaying));
  playToggle.setAttribute("aria-label", isPlaying ? "Pausieren" : "Abspielen");
  if (isPlaying) {
    lastFrame = performance.now();
    if (!rafId) rafId = requestAnimationFrame(tick);
  } else if (rafId) {
    cancelAnimationFrame(rafId);
    rafId = null;
    drawWaveform();
  }
}

function tick(now) {
  if (!isPlaying) {
    rafId = null;
    return;
  }
  const dt = Math.min(0.1, (now - lastFrame) / 1000);
  lastFrame = now;
  const ep = getActiveEpisode();
  currentSec += dt * speed;
  if (currentSec >= ep.durationSec) {
    currentSec = 0;
    setPlaying(false);
  }
  updateTimeUI();
  drawWaveform();
  if (isPlaying) rafId = requestAnimationFrame(tick);
}

/* Playtest controls */
if (playtestRoot) {
  document.querySelectorAll("[data-theme-btn]").forEach(btn => {
    btn.addEventListener("click", () => {
      const theme = btn.dataset.themeBtn;
      playtestRoot.dataset.theme = theme;
      document.querySelectorAll("[data-theme-btn]").forEach(b => {
        b.setAttribute("aria-pressed", String(b === btn));
      });
      requestAnimationFrame(drawWaveform);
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
    renderEpisodes();
    showUndo("Neue Folge geladen", () => {
      episodes = episodes.filter(e => e.id !== nextEp.id);
      renderEpisodes();
    });
  });

  playToggle.addEventListener("click", () => setPlaying(!isPlaying));
  skipBackBtn.addEventListener("click", () => seekTo(currentSec - 10));
  skipFwdBtn.addEventListener("click", () => seekTo(currentSec + 30));
  playerSave.addEventListener("click", () => toggleSaved(activeId));

  document.querySelectorAll("[data-speed]").forEach(btn => {
    btn.addEventListener("click", () => {
      speed = Number(btn.dataset.speed);
      document.querySelectorAll("[data-speed]").forEach(b => {
        b.setAttribute("aria-pressed", String(b === btn));
      });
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
    }
    renderMarkers();
  });

  const scrubFromPointer = event => {
    const rect = waveStage.getBoundingClientRect();
    const pct = Math.max(0, Math.min(1, (event.clientX - rect.left) / rect.width));
    seekTo(pct * getActiveEpisode().durationSec);
  };

  let scrubbing = false;
  waveStage.addEventListener("pointerdown", event => {
    scrubbing = true;
    waveStage.setPointerCapture(event.pointerId);
    scrubFromPointer(event);
  });
  waveStage.addEventListener("pointermove", event => {
    if (scrubbing) scrubFromPointer(event);
  });
  waveStage.addEventListener("pointerup", () => { scrubbing = false; });
  waveStage.addEventListener("pointercancel", () => { scrubbing = false; });
  waveStage.addEventListener("keydown", event => {
    if (event.key === "ArrowRight") { event.preventDefault(); seekTo(currentSec + 5); }
    if (event.key === "ArrowLeft") { event.preventDefault(); seekTo(currentSec - 5); }
  });

  window.addEventListener("resize", drawWaveform, { passive: true });

  renderEpisodes();
  syncPlayerHeader();
  renderTranscript();
  renderMarkers();
  updateTimeUI();
  drawWaveform();
}

/* ============================================================
   2. Real Android 14 Screenshots Gallery
   ============================================================ */

const SCREENS = [
  {
    key: "heute",
    img: "assets/images/01-heute.webp",
    alt: "Hörraum 1.6.1 auf Android 14: Ansicht Heute mit aktueller Folge, Sendungen und neuen Episoden",
    desc: "Die aktuelle Folge steht ganz oben, darunter deine Sendungen und neue Episoden. Ältere Folgen markiert Hörraum auf Wunsch automatisch als gehört."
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
    desc: "Tempo von 0,75× bis 2×, Schlaftimer, Zeitmarken, Warteschlange und das komplette Transkript liegen direkt unter dem Cover."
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
const gMainImg = document.querySelector("#gallery-main-img");
const gPrevSlot = document.querySelector('[data-slot="prev"]');
const gNextSlot = document.querySelector('[data-slot="next"]');
const gDesc = document.querySelector("#gallery-desc");
const gCounter = document.querySelector("[data-gallery-index]");
const gDeck = document.querySelector("[data-deck]");
let gIndex = 0;

function selectGallery(nextIndex, focusTab = false) {
  gIndex = (nextIndex + SCREENS.length) % SCREENS.length;
  const prevIdx = (gIndex - 1 + SCREENS.length) % SCREENS.length;
  const nextIdx = (gIndex + 1) % SCREENS.length;
  const currentScreen = SCREENS[gIndex];

  gTabs.forEach((tab, i) => {
    const active = i === gIndex;
    tab.setAttribute("aria-selected", String(active));
    tab.tabIndex = active ? 0 : -1;
  });

  gMainImg.src = currentScreen.img;
  gMainImg.alt = currentScreen.alt;
  gPrevSlot.querySelector("img").src = SCREENS[prevIdx].img;
  gNextSlot.querySelector("img").src = SCREENS[nextIdx].img;
  gDesc.textContent = currentScreen.desc;
  gCounter.textContent = String(gIndex + 1);
  gPanel.setAttribute("aria-labelledby", gTabs[gIndex].id);
  if (focusTab) gTabs[gIndex].focus();
}

gTabs.forEach((tab, i) => {
  tab.addEventListener("click", () => selectGallery(i));
  tab.addEventListener("keydown", event => {
    if (event.key === "ArrowRight") { event.preventDefault(); selectGallery(gIndex + 1, true); }
    if (event.key === "ArrowLeft") { event.preventDefault(); selectGallery(gIndex - 1, true); }
    if (event.key === "Home") { event.preventDefault(); selectGallery(0, true); }
    if (event.key === "End") { event.preventDefault(); selectGallery(SCREENS.length - 1, true); }
  });
});

document.querySelectorAll("[data-dir]").forEach(btn => {
  btn.addEventListener("click", () => selectGallery(gIndex + Number(btn.dataset.dir)));
});

if (gPrevSlot) gPrevSlot.addEventListener("click", () => selectGallery(gIndex - 1));
if (gNextSlot) gNextSlot.addEventListener("click", () => selectGallery(gIndex + 1));

if (gDeck) {
  let startX = null;
  gDeck.addEventListener("pointerdown", event => {
    if (event.pointerType !== "mouse") startX = event.clientX;
  });
  gDeck.addEventListener("pointerup", event => {
    if (startX === null) return;
    const dist = event.clientX - startX;
    startX = null;
    if (Math.abs(dist) > 40) selectGallery(gIndex + (dist < 0 ? 1 : -1));
  });
  gDeck.addEventListener("pointercancel", () => { startX = null; });
}

/* ============================================================
   3. Checksum copy button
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
    copyButton.textContent = "Kopiert";
    copyStatus.textContent = "Prüfsumme kopiert.";
    setTimeout(() => {
      copyButton.textContent = "Kopieren";
      copyStatus.textContent = "";
    }, 2400);
  });
}
