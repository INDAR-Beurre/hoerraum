const header = document.querySelector("[data-header]");

function updateHeader() {
  header?.classList.toggle("is-scrolled", window.scrollY > 24);
}

updateHeader();
window.addEventListener("scroll", updateHeader, { passive: true });

const tabs = Array.from(document.querySelectorAll(".feature-tab"));
const screens = Array.from(document.querySelectorAll(".screen-shot"));
const stage = document.querySelector("#screen-stage");

function activateTab(tab, moveFocus = false) {
  const target = tab.dataset.target;

  tabs.forEach((item) => {
    const selected = item === tab;
    item.setAttribute("aria-selected", String(selected));
    item.tabIndex = selected ? 0 : -1;
    item.classList.toggle("is-active", selected);
  });

  screens.forEach((screen) => {
    screen.classList.toggle("is-active", screen.dataset.screen === target);
  });

  if (stage) {
    stage.setAttribute("aria-labelledby", tab.id);
  }

  if (moveFocus) {
    tab.focus();
  }
}

tabs.forEach((tab, index) => {
  tab.addEventListener("click", () => activateTab(tab));
  tab.addEventListener("keydown", (event) => {
    let nextIndex = null;

    if (event.key === "ArrowDown" || event.key === "ArrowRight") {
      nextIndex = (index + 1) % tabs.length;
    } else if (event.key === "ArrowUp" || event.key === "ArrowLeft") {
      nextIndex = (index - 1 + tabs.length) % tabs.length;
    } else if (event.key === "Home") {
      nextIndex = 0;
    } else if (event.key === "End") {
      nextIndex = tabs.length - 1;
    }

    if (nextIndex !== null) {
      event.preventDefault();
      activateTab(tabs[nextIndex], true);
    }
  });
});

const copyButton = document.querySelector(".copy-button");
const copyStatus = document.querySelector(".copy-status");

if (copyButton && copyStatus) {
  copyButton.addEventListener("click", async () => {
    const value = copyButton.dataset.copy;

    try {
      await navigator.clipboard.writeText(value);
    } catch {
      const range = document.createRange();
      const code = copyButton.closest("details")?.querySelector("code");

      if (code) {
        range.selectNodeContents(code);
        const selection = window.getSelection();
        selection?.removeAllRanges();
        selection?.addRange(range);
      }

      document.execCommand("copy");
    }

    copyButton.textContent = "Kopiert";
    copyStatus.textContent = "Die Prüfsumme liegt in der Zwischenablage.";

    window.setTimeout(() => {
      copyButton.textContent = "Kopieren";
      copyStatus.textContent = "";
    }, 2600);
  });
}
