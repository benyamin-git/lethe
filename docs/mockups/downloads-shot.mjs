import { chromium } from "playwright";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const root = path.dirname(fileURLToPath(import.meta.url));
const out = path.join(root, "shots", "downloads");
fs.mkdirSync(out, { recursive: true });

const browser = await chromium.launch();
const context = await browser.newContext({
  viewport: { width: 1600, height: 1200 },
  deviceScaleFactor: 2,
});
const page = await context.newPage();

await page.goto(`file://${path.join(root, "downloads.html")}`, { waitUntil: "load" });
await page.evaluate(() => document.fonts.ready);

// Freeze animations and transitions so captures are deterministic.
await page.addStyleTag({
  content: "*, *::before, *::after { animation: none !important; transition: none !important; }",
});

const fonts = await page.evaluate(() => ({
  latin: document.fonts.check('14px "JetBrains Mono"'),
  persian: document.fonts.check('14px "Vazirmatn"'),
}));
if (!fonts.latin || !fonts.persian) {
  throw new Error(`Fonts missing: ${JSON.stringify(fonts)}`);
}

const screens = await page.locator("[data-screen]").evaluateAll((els) =>
  els.map((el) => ({
    id: el.getAttribute("data-screen"),
    width: Math.round(el.getBoundingClientRect().width),
    height: Math.round(el.getBoundingClientRect().height),
  })),
);

if (screens.length === 0) {
  throw new Error("No [data-screen] elements found in downloads.html");
}

const generated = [];
for (const screen of screens) {
  const locator = page.locator(`[data-screen="${screen.id}"]`);
  await locator.scrollIntoViewIfNeeded();
  const file = path.join(out, `${screen.id}.png`);
  await locator.screenshot({ path: file });
  generated.push(`${screen.id}.png  ${screen.width}×${screen.height}  ${Math.round(fs.statSync(file).size / 1024)} KB`);
}

console.log(`Fonts: JetBrains Mono ${fonts.latin ? "ok" : "MISSING"}, Vazirmatn ${fonts.persian ? "ok" : "MISSING"}`);
console.log(`Screens: ${screens.length}`);
for (const line of generated) console.log(`  shots/downloads/${line}`);

await browser.close();
