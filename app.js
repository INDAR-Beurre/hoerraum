const reducedMotion = matchMedia("(prefers-reduced-motion: reduce)");

/* ============================================================
   1. Scroll progress, sticky pill header & sliding nav line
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

function triggerClass(el, cls) {
  if (!el || reducedMotion.matches) return;
  el.classList.remove(cls);
  void el.offsetWidth;
  el.classList.add(cls);
}

/* ============================================================
   2. Sliding Pill Engine for segmented controls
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
    const active = container.querySelector('[aria-selected="true"]');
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
   3. Interactive 3D Isometric Stage (real app pieces + parallax)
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
    let targetRx = 11;
    let targetRy = -13;
    let curRx = 11;
    let curRy = -13;
    let tiltRaf = 0;

    const animateTilt = () => {
      tiltRaf = 0;
      curRx += (targetRx - curRx) * 0.12;
      curRy += (targetRy - curRy) * 0.12;
      isoScene.style.transform = `rotateX(${curRx.toFixed(2)}deg) rotateY(${curRy.toFixed(2)}deg) rotateZ(-7deg)`;
      if (Math.abs(targetRx - curRx) > 0.06 || Math.abs(targetRy - curRy) > 0.06) {
        tiltRaf = requestAnimationFrame(animateTilt);
      }
    };

    isoStage.addEventListener("pointermove", event => {
      if (window.innerWidth <= 680) return;
      const rect = isoStage.getBoundingClientRect();
      const nx = ((event.clientX - rect.left) / rect.width) - 0.5;
      const ny = ((event.clientY - rect.top) / rect.height) - 0.5;
      targetRx = 11 - ny * 10;
      targetRy = -13 + nx * 12;
      if (!tiltRaf) tiltRaf = requestAnimationFrame(animateTilt);
    });

    isoStage.addEventListener("pointerleave", () => {
      targetRx = 11;
      targetRy = -13;
      if (!tiltRaf) tiltRaf = requestAnimationFrame(animateTilt);
    });
  }
}

/* ============================================================
   4. Lightbox for inspecting real app pieces up close
   ============================================================ */

const lightbox = document.querySelector("#lightbox");
const lightboxImg = document.querySelector("#lightbox-img");
const lightboxCaption = document.querySelector("#lightbox-caption");
let lastTrigger = null;

function openLightbox(src, title, alt, trigger) {
  if (!lightbox || !lightboxImg) return;
  lastTrigger = trigger || document.activeElement;
  lightboxImg.src = src;
  lightboxImg.alt = alt || title || "";
  if (lightboxCaption) lightboxCaption.textContent = title || "";
  lightbox.hidden = false;
  document.body.style.overflow = "hidden";
  const closeBtn = lightbox.querySelector(".lightbox-close");
  if (closeBtn) closeBtn.focus();
}

function closeLightbox() {
  if (!lightbox || lightbox.hidden) return;
  lightbox.hidden = true;
  document.body.style.overflow = "";
  if (lastTrigger && typeof lastTrigger.focus === "function") lastTrigger.focus();
}

document.querySelectorAll("[data-zoom]").forEach(btn => {
  btn.addEventListener("click", () => {
    openLightbox(btn.dataset.zoom, btn.dataset.zoomTitle, btn.dataset.zoomAlt, btn);
  });
});

document.querySelectorAll("[data-lightbox-close]").forEach(el => {
  el.addEventListener("click", closeLightbox);
});

document.addEventListener("keydown", event => {
  if (event.key === "Escape") closeLightbox();
});

/* ============================================================
   5. Full-Screen Android 14 Screenshots Gallery (8 real screens)
   ============================================================ */

const SCREENS = [
  {
    key: "heute",
    title: "Heute · Hörraum 1.7.1",
    img: "assets/images/01-heute.webp",
    alt: "Hörraum 1.7.1 auf Android 14: Ansicht Heute mit aktueller Folge, Sendungen und neuen Episoden",
    desc: "Die aktuelle Folge steht ganz oben, darunter deine Sendungen und neue Episoden. Mit „Alle herunterladen“ kommen alle sichtbaren Folgen auf einmal aufs Gerät."
  },
  {
    key: "suche",
    title: "Suche & Filter",
    img: "assets/images/02-suche.webp",
    alt: "Suche in Hörraum mit Filtern und Übersicht der Podcast-Cover",
    desc: "Suche nach Sendungen oder einzelnen Folgen und filtere direkt nach Transkript, kurzen Episoden bis 15 Minuten oder Offline-Downloads."
  },
  {
    key: "player",
    title: "Player mit Voice Boost",
    img: "assets/images/07-player.webp",
    alt: "Hörraum Player mit Cover, Tempo, Voice Boost, Zeitmarken, Schlaftimer, Warteschlange, Shownotes und Transkript",
    desc: "Voice Boost hebt Stimmen im Mix deutlicher hervor. Tempo, Schlaftimer, Zeitmarken, Warteschlange, Shownotes und Transkript liegen direkt unter dem Cover."
  },
  {
    key: "shownotes",
    title: "Shownotes offline",
    img: "assets/images/08-shownotes.webp",
    alt: "Shownotes in Hörraum mit formatiertem Text und Links",
    desc: "Formatierte Shownotes bleiben offline lesbar. Ein Tipp auf einen Zeitstempel springt direkt zur passenden Stelle der Folge."
  },
  {
    key: "folge",
    title: "Folgendetails",
    img: "assets/images/06-folge.webp",
    alt: "Folgendetails in Hörraum mit Weiterhören, Gehört-Markierung, Beschreibung, Transkript und Download",
    desc: "Über die Folgendetails erreichst du Weiterhören, Gehört-Status, Beschreibung, Transkript, Offline-Download und die FAZ.NET-Seite."
  },
  {
    key: "sendung",
    title: "Sendung & Hörregel",
    img: "assets/images/05-fruehdenker.webp",
    alt: "Sendungsansicht Frühdenker mit Abonnieren-Button und automatischer Gehört-Markierung ab der dritten Folge",
    desc: "Jede Sendung listet ihre Episoden chronologisch. Standardmäßig bleiben die zwei neuesten Folgen offen, ältere markiert Hörraum als gehört."
  },
  {
    key: "mediathek",
    title: "Mediathek & RSS",
    img: "assets/images/04-mediathek.webp",
    alt: "Mediathek in Hörraum mit Gemerkt, Downloads, Verlauf, Zeitmarken, Abos und RSS-Import",
    desc: "Hier liegen gemerkte Folgen, Downloads, Verlauf, Zeitmarken und deine Abos. Außerdem fügst du eigene RSS-Feeds hinzu oder importierst lokale Audiodateien."
  },
  {
    key: "faz",
    title: "FAZ+ Katalog",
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
  if (gTabs[gIndex] && gTabs[gIndex].scrollIntoView) {
    gTabs[gIndex].scrollIntoView({ behavior: "smooth", block: "nearest", inline: "center" });
  }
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
if (gMainSlot) {
  gMainSlot.addEventListener("click", () => {
    const s = SCREENS[gIndex];
    openLightbox(s.img, s.title, s.alt, gMainSlot);
  });
}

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
   6. Subtle Scroll Choreography (never blocks visibility)
   ============================================================ */

if ("IntersectionObserver" in window && !reducedMotion.matches) {
  const targets = [
    ...document.querySelectorAll(".pieces-section .section-head, .piece-card"),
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

  targets.forEach(el => {
    const siblingIndex = Array.from(el.parentElement ? el.parentElement.children : []).indexOf(el);
    el.style.setProperty("--stagger", `${Math.min(siblingIndex, 3) * 65}ms`);
    el.classList.add("reveal-item");
    if (el.getBoundingClientRect().top <= window.innerHeight * 1.05) {
      reveal(el);
    } else {
      io.observe(el);
    }
  });
}

/* ============================================================
   7. Checksum copy button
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
