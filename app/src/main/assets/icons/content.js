// Finds the page's icon and tells the app. When the app doesn't have the picture yet, background.js draws it.
"use strict";

const SIDE = 96;
const GOOD = 48;
const MAX_ADDRESS = 256 * 1024;
const PAUSE_MS = 1000;
// Some pages draw a counter or an animation into their icon.
const MAX_REPORTS = 20;

function size(link) {
  if (/svg/i.test(link.type) || /\.svg([?#]|$)/i.test(link.href)) return Infinity;
  const sides = Array.from(link.sizes, (text) => parseInt(text)).filter((side) => side > 0);
  return sides.length ? Math.max(...sides) : GOOD;
}

/** Large enough is best, and then the less to download the better. */
function rank(link) {
  const side = size(link);
  return side >= SIDE && side < Infinity ? SIDE + 1 / side : side;
}

function best(rel) {
  return Array.from(document.querySelectorAll(`link[rel~="${rel}" i][href]`))
    .filter((link) => /^(https?|data):/i.test(link.href) && link.href.length <= MAX_ADDRESS)
    .filter((link) => !link.media || matchMedia(link.media).matches)
    .reduce((found, link) => (found && rank(found) > rank(link) ? found : link), null);
}

function addresses() {
  const icon = best("icon");
  const touch = best("apple-touch-icon") ?? best("apple-touch-icon-precomposed");
  const links = icon && size(icon) >= GOOD ? [icon, touch] : [touch, icon];
  const found = links.filter(Boolean).map((link) => link.href);
  return [...new Set([...found, new URL("/favicon.ico", location.origin).href])];
}

let last = "";
let run = 0;
let reports = 0;

async function report() {
  const urls = addresses();
  if (urls.join(" ") === last || reports >= MAX_REPORTS) return;
  last = urls.join(" ");
  reports++;
  const mine = ++run;
  for (const url of urls) {
    // Only "false" asks for the picture: true is "have it", null is "not interested".
    if ((await browser.runtime.sendNativeMessage("icons", { url })) !== false || mine !== run) return;
    const png = await browser.runtime.sendMessage({ url });
    if (mine !== run) return;
    if (png && (await browser.runtime.sendNativeMessage("icons", { url, png })) !== false) return;
  }
}

let timer = 0;

function reportSoon() {
  timer ||= setTimeout(() => {
    timer = 0;
    report();
  }, PAUSE_MS);
}

report();
if (document.head) {
  new MutationObserver(reportSoon).observe(document.head, {
    subtree: true,
    childList: true,
    attributeFilter: ["href", "rel", "sizes", "media", "type"],
  });
}
// Back from the memory of the history: the tab has shown another page meanwhile.
addEventListener("pageshow", (event) => {
  if (!event.persisted) return;
  last = "";
  reports = 0;
  report();
});
