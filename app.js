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

/* Features: on wide screens the images share one pinned stage. On small
   screens and without JavaScript each image stays under its own text. */
const features = document.querySelector("[data-features]");
const articles = [...features.querySelectorAll(".feature")];
const figures = articles.map(article => article.querySelector(".detail"));
const stage = document.createElement("div");
stage.className = "stage";

function activate(index) {
  articles.forEach((article, i) => article.classList.toggle("is-active", i === index));
  figures.forEach((figure, i) => {
    figure.classList.toggle("is-active", i === index);
    figure.classList.toggle("is-past", i < index);
  });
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
  button.addEventListener("click", async () => {
    try {
      await navigator.clipboard.writeText(source.textContent);
      button.textContent = "Kopiert";
      status.textContent = "Prüfsumme kopiert.";
    } catch {
      getSelection().selectAllChildren(source);
      status.textContent = "Kopieren nicht möglich. Die Prüfsumme ist markiert.";
    }
    setTimeout(() => {
      button.textContent = "Kopieren";
      status.textContent = "";
    }, 2400);
  });
});
