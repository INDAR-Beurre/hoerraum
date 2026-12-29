const tabs = Array.from(document.querySelectorAll(".screen-tab"));
const images = Array.from(document.querySelectorAll(".screen-image"));
const panel = document.querySelector("#screen-panel");
const current = document.querySelector("[data-current]");
const viewer = document.querySelector(".screen-viewer");
const motion = matchMedia("(prefers-reduced-motion: reduce)");
let selected = 0;

function selectScreen(index, focus = false) {
  selected = (index + tabs.length) % tabs.length;
  const tab = tabs[selected];
  tabs.forEach((item, i) => {
    const active = i === selected;
    item.setAttribute("aria-selected", String(active));
    item.tabIndex = active ? 0 : -1;
    item.classList.toggle("is-active", active);
  });
  images.forEach(image => image.classList.toggle("is-active", image.dataset.image === tab.dataset.screen));
  panel.setAttribute("aria-labelledby", tab.id);
  current.textContent = String(selected + 1).padStart(2, "0");
  if (focus) tab.focus();
}

tabs.forEach((tab, index) => {
  tab.addEventListener("click", () => selectScreen(index));
  tab.addEventListener("keydown", event => {
    let next;
    if (["ArrowDown", "ArrowRight"].includes(event.key)) next = selected + 1;
    if (["ArrowUp", "ArrowLeft"].includes(event.key)) next = selected - 1;
    if (event.key === "Home") next = 0;
    if (event.key === "End") next = tabs.length - 1;
    if (next !== undefined) {
      event.preventDefault();
      selectScreen(next, true);
    }
  });
});
document.querySelectorAll("[data-direction]").forEach(button => {
  button.addEventListener("click", () => selectScreen(selected + Number(button.dataset.direction), true));
});
let startX = null;
const canSwipe = matchMedia("(pointer: coarse)").matches;
viewer.addEventListener("pointerdown", event => {
  if (canSwipe && event.pointerType !== "mouse") startX = event.clientX;
});
viewer.addEventListener("pointerup", event => {
  if (startX === null) return;
  const distance = event.clientX - startX;
  startX = null;
  if (Math.abs(distance) > 45) selectScreen(selected + (distance < 0 ? 1 : -1));
});
viewer.addEventListener("pointercancel", () => { startX = null; });

const copyButton = document.querySelector(".copy-button");
const copyStatus = document.querySelector(".copy-status");
if (copyButton && copyStatus) {
  copyButton.addEventListener("click", async () => {
    try {
      await navigator.clipboard.writeText(copyButton.dataset.copy);
    } catch {
      const range = document.createRange();
      range.selectNodeContents(copyButton.closest("details").querySelector("code"));
      const selection = window.getSelection();
      selection.removeAllRanges();
      selection.addRange(range);
      document.execCommand("copy");
    }
    copyButton.textContent = "Kopiert";
    copyStatus.textContent = "Die Prüfsumme liegt in der Zwischenablage.";
    setTimeout(() => { copyButton.textContent = "Kopieren"; copyStatus.textContent = ""; }, 2400);
  });
}

if ("IntersectionObserver" in window && !motion.matches) {
  const observer = new IntersectionObserver(entries => {
    entries.forEach(entry => {
      if (!entry.isIntersecting) return;
      entry.target.classList.add("is-visible");
      observer.unobserve(entry.target);
    });
  }, { threshold: .12 });
  document.querySelectorAll(".reveal").forEach(element => {
    element.classList.add("reveal-ready");
    observer.observe(element);
  });
}
