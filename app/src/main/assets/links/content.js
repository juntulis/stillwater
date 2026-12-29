// In a pinned tab, a link to another site opens in a new window, as Firefox does it on a computer: see
// ShouldOpenInBlankTarget in nsDocShell.cpp. Gecko does that itself only for tabs it knows to be pinned.
"use strict";

let pinned = false;

function ask() {
  browser.runtime.sendNativeMessage("links", {}).then(
    (answer) => (pinned = answer === true),
    () => {},
  );
}

function leadsAway(link) {
  if (link.target || link.hasAttribute("download") || document.querySelector("base[target]")) return false;
  if (!/^https?:$/.test(link.protocol)) return false;
  const [there, here] = [link.hostname, location.hostname];
  return there !== here && there !== `www.${here}` && here !== `www.${there}`;
}

function onClick(event) {
  if (!pinned || !event.isTrusted || event.button !== 0) return;
  if (event.altKey || event.ctrlKey || event.metaKey || event.shiftKey) return;
  const link = event.composedPath().find((node) => /^(a|area)$/.test(node.localName) && typeof node.href === "string" && node.href);
  if (!link || !leadsAway(link)) return;
  const before = link.getAttribute("target");
  link.target = "_blank";
  // Gecko looks at it as soon as the page has seen the click.
  setTimeout(() => {
    if (link.target !== "_blank") return;
    if (before === null) link.removeAttribute("target");
    else link.setAttribute("target", before);
  });
}

ask();
// The tab may be pinned or unpinned while the page is open. The answer comes before the finger is up.
addEventListener("pointerdown", ask, true);
addEventListener("click", onClick, true);
