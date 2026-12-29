// Puts a copy button on the code blocks with commands (```bash and ```shell). A block with comments gets none: it lists
// commands to choose from, as in usage.md, and is not meant to be run as a whole.
(function () {
  if (!navigator.clipboard) return; // the website is not opened with https, or the browser is old
  const dutch = document.documentElement.lang === "nl";
  const label = dutch ? "Kopiëren" : "Copy";
  const done = dutch ? "Gekopieerd" : "Copied";
  const failed = dutch ? "Mislukt" : "Failed";

  document.querySelectorAll("pre > code.language-bash, pre > code.language-shell").forEach(code => {
    const commands = code.textContent.trim();
    if (/^\s*#/m.test(commands)) return;

    const button = document.createElement("button");
    button.type = "button";
    button.className = "copy-button";
    button.textContent = label;
    button.setAttribute("aria-live", "polite");
    let timer;
    button.addEventListener("click", async () => {
      try {
        await navigator.clipboard.writeText(commands);
        button.textContent = done;
      } catch {
        button.textContent = failed;
      }
      clearTimeout(timer);
      timer = setTimeout(() => button.textContent = label, 2000);
    });

    // Around the block and not in it, so that the button stays in place when the block scrolls sideways.
    const wrapper = document.createElement("div");
    wrapper.className = "copy-wrapper";
    code.parentElement.replaceWith(wrapper);
    wrapper.append(code.parentElement, button);
  });
})();
