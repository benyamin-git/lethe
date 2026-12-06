import { chromium } from "playwright";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const root = path.dirname(fileURLToPath(import.meta.url));
const out = path.join(root, "shots");
fs.mkdirSync(out, { recursive: true });

const browser = await chromium.launch();
const context = await browser.newContext({
  viewport: { width: 1240, height: 900 },
  deviceScaleFactor: 2,
});
const page = await context.newPage();
await page.goto(`file://${path.join(root, "icon.html")}`, { waitUntil: "load" });
await page.evaluate(() => document.fonts.ready);
await page.addStyleTag({
  content: "*, *::before, *::after { animation: none !important; transition: none !important; }",
});

const fonts = await page.evaluate(() => ({
  mono: document.fonts.check('14px "JetBrains Mono"'),
  oldPersian: document.fonts.check('14px "Noto Old Persian"'),
}));
if (!fonts.mono || !fonts.oldPersian) {
  throw new Error(`Fonts missing: ${JSON.stringify(fonts)}`);
}

const file = path.join(out, "lethe-icon-sheet.png");
await page.screenshot({ path: file, fullPage: true });
console.log(`shots/${path.basename(file)}  ${Math.round(fs.statSync(file).size / 1024)} KB`);
await browser.close();
