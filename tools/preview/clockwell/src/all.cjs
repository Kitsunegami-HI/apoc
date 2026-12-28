process.chdir(require("node:path").resolve(__dirname, "../build"));
const { chromium } = require("playwright"),
  path = require("path"),
  { pathToFileURL } = require("url");
require("fs").mkdirSync("renders", { recursive: true });
(async () => {
  const b = await chromium.launch({ channel: "chrome", headless: true });
  try {
    const p = await b.newPage({ viewport: { width: 1440, height: 695 } });
    await p.goto(pathToFileURL(path.resolve("guide/index.html")).href);
    await p.evaluate(() => {
      const files = Array.from(document.images).filter((i) => i.src);
      document.body.style = "margin:0;padding:0;display:grid;grid-template-columns:repeat(4,360px)";
      document.body.innerHTML = files
        .map((x) => '<img style="width:360px;height:228px;object-fit:contain" src="' + x.src + '">')
        .join("");
      return Promise.all(Array.from(document.images, (i) => i.decode()));
    });
    await p.screenshot({ path: "renders/review.png", fullPage: true });
  } finally {
    await b.close();
  }
})();
