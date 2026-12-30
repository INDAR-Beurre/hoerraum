/* Both language pages share this file, so its paths start here and not at the page. */
const root = new URL(".", document.currentScript.src);
const reducedMotion = matchMedia("(prefers-reduced-motion: reduce)");
const wide = matchMedia("(min-width: 860px)");

/* Hero: outer screens level out with the scroll position. */
const lineup = document.querySelector("[data-lineup]");
let frame = 0;

function levelLineup() {
  frame = 0;
  if (reducedMotion.matches) return lineup.style.removeProperty("--p");
  const progress = Math.min(1, Math.max(0, scrollY / (innerHeight * 0.7)));
  lineup.style.setProperty("--p", progress.toFixed(4));
}

const requestLevel = () => { frame ||= requestAnimationFrame(levelLineup); };
addEventListener("scroll", requestLevel, { passive: true });
addEventListener("resize", requestLevel, { passive: true });
reducedMotion.addEventListener("change", requestLevel);
levelLineup();

/* Film: the scroll position moves it, forwards and backwards. */
const film = document.querySelector("[data-film]");
const reel = film.querySelector("[data-film-scroll]");
const upright = matchMedia("(max-aspect-ratio: 4/5)");
const FRAME = 1 / 30;
let reelSource = "";
let reelTime = 0;
let reelTick = 0;

/* Loaded whole before use, so jumping to any picture never waits for the network. */
async function loadReel() {
  const source = new URL(`assets/video/film-scroll-${upright.matches ? "tall" : "wide"}.mp4`, root).href;
  if (source === reelSource) return;
  reelSource = source;
  let address = source;
  try {
    const response = await fetch(source);
    if (response.ok) address = URL.createObjectURL(await response.blob());
  } catch { /* Opened as a local file: the video loads it by itself. */ }
  if (source !== reelSource) return;
  if (reel.src.startsWith("blob:")) URL.revokeObjectURL(reel.src);
  reel.preload = "auto";
  reel.src = address;
}

/* Safari on iPhones shows no picture until the video has played once. */
reel.addEventListener("loadedmetadata", () => {
  reel.play().then(() => reel.pause()).catch(() => {}).finally(() => { reelTime = 0; requestReel(); });
});

function moveReel(now) {
  const box = film.getBoundingClientRect();
  const windowHeight = film.firstElementChild.offsetHeight;
  const elapsed = Math.min(now - reelTick, 50);
  reelTick = now;
  const near = Math.min(Math.max(1 - box.top / windowHeight, 0), 1);
  film.style.setProperty("--grow", (0.88 + 0.12 * near).toFixed(4));
  const last = reel.duration - FRAME;
  let waiting = false;
  if (last > 0 && reel.paused) {
    const progress = Math.min(Math.max(-box.top / (box.height - windowHeight), 0), 1);
    const target = progress * last;
    reelTime += (target - reelTime) * (1 - Math.exp(-elapsed / 90));
    if (Math.abs(target - reelTime) < FRAME / 2) reelTime = target;
    const picture = (Math.floor(reelTime / FRAME + 0.01) + 0.5) * FRAME;
    const stale = Math.abs(picture - reel.currentTime) > FRAME / 2;
    if (stale && !reel.seeking) reel.currentTime = picture;
    waiting = stale || reelTime !== target;
  }
  reelFrame = waiting ? requestAnimationFrame(moveReel) : 0;
}

let reelFrame = 0;
function requestReel() {
  if (reelFrame || !film.classList.contains("is-scroll")) return;
  reelTick = performance.now();
  reelFrame = requestAnimationFrame(moveReel);
}

const reelNear = new IntersectionObserver(([entry]) => {
  if (entry.isIntersecting) loadReel();
}, { rootMargin: "50% 0px" });

function layoutFilm() {
  const still = reducedMotion.matches || navigator.connection?.saveData;
  film.classList.toggle("is-scroll", !still);
  reel.hidden = Boolean(still);
  reelNear.disconnect();
  if (!still) reelNear.observe(film);
  requestReel();
}

reducedMotion.addEventListener("change", layoutFilm);
upright.addEventListener("change", layoutFilm);
addEventListener("scroll", requestReel, { passive: true });
addEventListener("resize", requestReel);
layoutFilm();

/* The film with sound opens on its own. #film-ton in the address opens it too. */
const filmDialog = film.querySelector("[data-film-dialog]");
const filmWithSound = filmDialog.querySelector("video");

function openFilm() {
  if (filmDialog.open) return;
  filmDialog.showModal();
  filmWithSound.currentTime = 0;
  filmWithSound.play().catch(() => {}); // Browsers may want a tap first; the controls are there.
}

film.querySelector("[data-film-open]").addEventListener("click", event => {
  event.preventDefault();
  openFilm();
});
film.querySelector("[data-film-close]").addEventListener("click", () => filmDialog.close());
filmDialog.addEventListener("click", event => { if (event.target === filmDialog) filmDialog.close(); });
filmDialog.addEventListener("close", () => filmWithSound.pause());
const openFromAddress = () => { if (location.hash === "#film-ton") openFilm(); };
addEventListener("hashchange", openFromAddress);
openFromAddress();

/* Features: on wide screens the images share one pinned stage. On small
   screens and without JavaScript each image stays under its own text. */
const features = document.querySelector("[data-features]");
const articles = [...features.querySelectorAll(".feature")];
const figures = articles.map(article => article.querySelector(".detail"));
const stage = document.createElement("div");
stage.className = "stage";

function activate(index) {
  articles.forEach((article, i) => article.classList.toggle("is-active", i === index));
  figures.forEach((figure, i) => figure.classList.toggle("is-active", i === index));
}

const observer = new IntersectionObserver(entries => {
  entries.forEach(entry => {
    if (entry.isIntersecting) activate(articles.indexOf(entry.target));
  });
}, { rootMargin: "-50% 0px -50% 0px" });

function layoutFeatures() {
  observer.disconnect();
  features.classList.toggle("is-pinned", wide.matches);
  if (wide.matches) {
    figures.forEach(figure => {
      figure.firstElementChild.loading = "eager";
      stage.append(figure);
    });
    features.append(stage);
    activate(0);
    articles.forEach(article => observer.observe(article));
  } else {
    figures.forEach((figure, i) => articles[i].append(figure));
    stage.remove();
  }
}

wide.addEventListener("change", layoutFeatures);
layoutFeatures();

/* Checksum */
document.querySelectorAll("[data-copy]").forEach(button => {
  const source = document.querySelector(button.dataset.copy);
  const status = button.parentElement.querySelector("[role='status']");
  const label = button.textContent;
  button.addEventListener("click", async () => {
    try {
      await navigator.clipboard.writeText(source.textContent);
      button.textContent = button.dataset.done;
      status.textContent = button.dataset.note;
    } catch {
      getSelection().selectAllChildren(source);
      status.textContent = button.dataset.failed;
    }
    setTimeout(() => {
      button.textContent = label;
      status.textContent = "";
    }, 2400);
  });
});
