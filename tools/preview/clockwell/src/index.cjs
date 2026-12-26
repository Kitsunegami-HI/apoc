process.chdir(require("node:path").resolve(__dirname, "../build"));
const fs = require("fs"),
  { marked } = require("marked"),
  dir = "guide/";
const read = (n) => fs.readFileSync(require("node:path").join(__dirname, n), "utf8"),
  src = read("guide.md").replaceAll("\r\n", "\n"),
  write = (n, text) => fs.writeFileSync(dir + n, text);
write("guide.md", src);
const palette = JSON.parse(fs.readFileSync(dir + "palette.json"));
const header =
  '<!doctype html><html lang="zh-CN"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>钟井镇 · 中世纪魔法城镇</title><style>' +
  read("book.css") +
  '</style><body id="top"><main>';
const imgs = Array.from(src.matchAll(/!\[(.*?)\]\((preview\/.*?.png)\)/g), (m) => [m[1], m[2]]);
const cameras = JSON.parse(fs.readFileSync("scene/town.json", "utf8")).shots;
const paths = new Set(imgs.map(([, path]) => path));
if (
  imgs.length !== 12 ||
  paths.size !== cameras.length ||
  imgs[0][1] !== "preview/row.png" ||
  imgs[1][1] !== "preview/dusk.png" ||
  cameras.some((s) => !paths.has(`preview/${s.id}.png`))
) {
  throw new Error("Map each camera once in guide.md, with row and dusk first.");
}
const view = (i) =>
  '<button class="photo" data-k="' +
  i +
  '"><img alt="' +
  imgs[i][0] +
  '" src="' +
  imgs[i][1] +
  '"><span>' +
  imgs[i][0] +
  "　↗</span></button>";
const swatch = (n, label) =>
  '<a href="textures/' +
  n +
  '.png"><i style="background-image:url(textures/' +
  n +
  '.png)"></i>' +
  label +
  "</a>";
const intro = src.split("\n\n");
const tags = ["row", "lane", "home", "mat", "more"];
const sections = src
  .split("\n## ")
  .slice(1)
  .map((part, i) => {
    const name = part.split("\n")[0];
    let html = marked
      .parse(
        part
          .slice(name.length)
          .replace(/!\[.*?\]\(preview\/.*?.png\)/g, "")
          .trim(),
      )
      .replaceAll("<table>", '<div class="scroll"><table>')
      .replaceAll("</table>", "</table></div>");
    let media = ["", view(2) + view(3), view(4), "", ""][i];
    if (i == 2) html += '<div class="duo">' + view(5) + view(6) + "</div>";
    if (i == 3)
      media =
        '<div class="strips">' +
        ["cream", "beam", "stone", "terra", "shale", "pave", "warm", "sea"]
          .map((n) => swatch(n, palette[n]))
          .join("") +
        "</div>";
    if (i == 4) media = '<div class="duo">' + [7, 8, 9, 10].map(view).join("") + "</div>" + view(11);
    return '<section id="' + tags[i] + '"><h2>' + name + "</h2>" + media + html + "</section>";
  });
const page =
  header +
  '<header><small>建筑与美术手册　 /　 中世纪篇　 ·　 01</small><nav><a href="#lane">街道</a><a href="#home">街屋</a><a href="#mat">材质</a><a href="#more">图集</a><a href="guide.md">文档 ↗</a></nav></header>' +
  '<div class="title"><h1>钟井镇</h1><p>' +
  intro[1] +
  '</p></div><div class="switch"><div><button id="day" aria-pressed="true">白天</button><button id="night" aria-pressed="false">黄昏</button></div><button id="slide" aria-pressed="false">拖动对照</button></div>' +
  '<div id="hero"><img id="dusk" src="preview/dusk.png" alt="黄昏的店铺"><img id="sun" src="preview/row.png" alt="白天的店铺"><div id="edge"></div><input aria-label="日夜对照" type="range" min="0" max="100" value="50" id="split" hidden></div><div class="action"><button id="look">放大查看 ↗</button><span>北街 · 旅店、面包坊与草药铺</span></div>' +
  marked.parse(intro[2]) +
  sections.join("") +
  '<footer><a href="materials.html">材质样片 ↗</a><a href="#top">回到页首 ↑</a></footer></main><dialog id="viewer"><img alt="" id="full"><div><button id="prev">←</button><span id="label"></span><button id="next">→</button><button id="exit">关闭</button></div></dialog><script>const imgs=' +
  JSON.stringify(imgs) +
  ";" +
  read("view.js") +
  "</script></body></html>";
write("index.html", page);
let a =
  header +
  '<header><small>钟井镇　/　材质册</small><a href="index.html#mat">← 返回手册</a></header><h1>材质样片</h1><p>点击样片查看原图。每张为 512 × 512 像素的程序纹理，供对照色调、颗粒和纹理密度。铺贴时取局部使用，边缘未做无缝处理。</p><div class="strips samples">';
for (const [n, c] of Object.entries(palette)) a += swatch(n, n + "　" + c);
write("materials.html", a + "</div></main></body></html>");
