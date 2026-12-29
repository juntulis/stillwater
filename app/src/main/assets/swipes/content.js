// Gecko tells the app whether a page can be scrolled sideways, but not whether something in it can. The app has
// to know before it takes a swipe for the sidebar, so it is told at every touch, and told nothing else.
"use strict";

function followsFinger(node) {
  return (node.localName === "input" && node.type === "range") || (/^(audio|video)$/.test(node.localName) && node.controls);
}

/** On which sides there is more to see of what is under the finger. */
function hiddenSides(path) {
  const sides = { left: false, right: false };
  for (const node of path) {
    if (node.nodeType !== Node.ELEMENT_NODE) continue;
    if (followsFinger(node)) return { left: true, right: true };
    const hidden = node.scrollWidth - node.clientWidth;
    if (hidden < 2) continue;
    const { overflowX, direction } = getComputedStyle(node);
    if (!/^(auto|scroll)$/.test(overflowX) && !(overflowX === "visible" && node === document.scrollingElement)) continue;
    const before = direction === "rtl" ? hidden + node.scrollLeft : node.scrollLeft;
    sides.left ||= before > 1;
    sides.right ||= before < hidden - 1;
  }
  return sides;
}

addEventListener(
  "touchstart",
  (event) => {
    if (!event.isTrusted || event.touches.length !== 1) return;
    browser.runtime.sendNativeMessage("swipes", hiddenSides(event.composedPath())).catch(() => {});
  },
  { capture: true, passive: true },
);
