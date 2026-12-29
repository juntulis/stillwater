// Fetches an icon of any kind and draws it as a small PNG, so that the app never decodes files of sites.
"use strict";

const SIDE = 96;
const MAX_SIDE = 4096;
const MAX_BYTES = 2 * 1024 * 1024;
const TIMEOUT_MS = 15000;

async function download(url) {
  if (!/^(https?|data):/i.test(url)) throw new Error("Not an icon's address");
  const response = await fetch(url, {
    credentials: "omit",
    referrerPolicy: "no-referrer",
    signal: AbortSignal.timeout(TIMEOUT_MS),
  });
  if (!response.ok) throw new Error(`Status ${response.status}`);
  const parts = [];
  let size = 0;
  for await (const part of response.body) {
    size += part.length;
    if (size > MAX_BYTES) throw new Error("Too large");
    parts.push(part);
  }
  return new Blob(parts, { type: response.headers.get("content-type") ?? "" });
}

/** An SVG may have no size of its own, or a tiny one. */
function resized(svg) {
  const root = new DOMParser().parseFromString(svg, "image/svg+xml").documentElement;
  if (root.localName !== "svg") throw new Error("Not a picture");
  const width = parseFloat(root.getAttribute("width"));
  const height = parseFloat(root.getAttribute("height"));
  if (!root.hasAttribute("viewBox") && width > 0 && height > 0) root.setAttribute("viewBox", `0 0 ${width} ${height}`);
  root.setAttribute("width", SIDE);
  root.setAttribute("height", SIDE);
  return new Blob([new XMLSerializer().serializeToString(root)], { type: "image/svg+xml" });
}

async function draw(url) {
  const file = await download(url);
  // Servers often name the type wrong.
  const isMarkup = /^\uFEFF?\s*</.test(await file.slice(0, 256).text());
  const address = URL.createObjectURL(isMarkup ? resized(await file.text()) : file);
  try {
    const image = new Image();
    await new Promise((resolve, reject) => {
      image.onload = resolve;
      image.onerror = reject;
      image.src = address;
    });
    const longer = Math.max(image.naturalWidth, image.naturalHeight);
    if (longer > MAX_SIDE) return null;
    const scale = Math.min(1, SIDE / longer);
    const canvas = document.createElement("canvas");
    canvas.width = Math.max(1, Math.round(image.naturalWidth * scale));
    canvas.height = Math.max(1, Math.round(image.naturalHeight * scale));
    canvas.getContext("2d").drawImage(image, 0, 0, canvas.width, canvas.height);
    return canvas.toDataURL("image/png");
  } finally {
    URL.revokeObjectURL(address);
  }
}

/** Several tabs of one site ask for the same icon at once. */
const running = new Map();

browser.runtime.onMessage.addListener(({ url }) => {
  if (!running.has(url)) {
    const drawn = draw(url)
      .catch(() => null)
      .finally(() => running.delete(url));
    running.set(url, drawn);
  }
  return running.get(url);
});

/** The app asks to draw icons that came with the computer's tabs. */
function connect() {
  const port = browser.runtime.connectNative("icons");
  port.onMessage.addListener(async ({ url }) => {
    const png = await draw(url).catch(() => null);
    // Without a picture too: then the app needn't wait for it.
    port.postMessage({ url, png });
  });
  port.onDisconnect.addListener(() => setTimeout(connect, 1000));
}

connect();
