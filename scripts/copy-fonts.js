// Copies the app's fonts from npm packages into public/fonts, so they're served by Emogram
// itself (no requests to a font service). Run by `npm run build`.
const fs = require("fs");
const path = require("path");

const fonts = [
  ["bricolage-grotesque", [600, 700]],
  ["instrument-sans", [400, 500, 600]],
  ["jetbrains-mono", [400, 500]],
];

const out = path.join(__dirname, "..", "public", "fonts");
fs.mkdirSync(out, { recursive: true });
for (const [name, weights] of fonts) {
  for (const w of weights) {
    const file = `${name}-latin-${w}-normal.woff2`;
    fs.copyFileSync(path.join(__dirname, "..", "node_modules", "@fontsource", name, "files", file), path.join(out, file));
  }
}
console.log("Fonts copied to public/fonts");
