process.chdir(require("node:path").resolve(__dirname, "../build"));
const { chromium } = require("playwright"),
  path = require("path"),
  { pathToFileURL } = require("url"),
  assert = require("assert");
require("fs").mkdirSync("renders", { recursive: true });
(async () => {
  const b = await chromium.launch({ channel: "chrome", headless: true });
  try {
    const p = await b.newPage({ viewport: { width: 1300, height: 910 } });
    const errors = [];
    p.on("pageerror", (e) => errors.push(e.message));
    await p.goto(pathToFileURL(path.resolve("guide/index.html")).href);
    await p.evaluate(() =>
      Promise.all(
        Array.from(document.images)
          .filter((i) => i.src)
          .map((i) => i.decode()),
      ),
    );
    await p.click("#night");
    await p.click("#look");
    await p.keyboard.press("ArrowRight");
    assert.match(await p.locator("#label").textContent(), /^3 \/ 12/);
    await p.click("#exit");
    await p.click("#slide");
    await p.locator("#split").press("ArrowRight");
    assert.equal(await p.locator("#edge").evaluate((e) => e.style.left), "51%");
    await p.screenshot({ path: "renders/check.png" });
    await p.locator(".photo").last().click();
    await p.keyboard.press("ArrowRight");
    assert.match(await p.locator("#label").textContent(), /^1 \/ 12/);
    await p.keyboard.press("Escape");
    for (const width of [1366, 390, 345]) {
      await p.setViewportSize({ width, height: 800 });
      assert(await p.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
    }
    await p.locator("footer a").first().click();
    assert.equal(await p.locator(".samples i").count(), 40);
    assert(await p.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
    assert.deepStrictEqual(errors, []);
    console.log("ok");
  } finally {
    await b.close();
  }
})();
