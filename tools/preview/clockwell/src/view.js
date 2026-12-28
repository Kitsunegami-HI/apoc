const $ = (id) => document.getElementById(id);
let idx = 0,
  state = "day";
function clip(val) {
  $("sun").style.clipPath = "inset(0 " + (100 - val) + "% 0 0)";
  $("edge").style.left = val + "%";
}
for (const id of ["day", "night", "slide"])
  $(id).onclick = () => {
    state = id;
    for (const b of ["day", "night", "slide"]) $(b).setAttribute("aria-pressed", String(b === id));
    $("split").hidden = id !== "slide";
    $("edge").style.display = id === "slide" ? "block" : "none";
    clip(id === "slide" ? Number($("split").value) : id === "day" ? 100 : 0);
  };
$("split").oninput = (e) => clip(Number(e.target.value));
function show(n) {
  idx = (n + imgs.length) % imgs.length;
  const [title, path] = imgs[idx];
  $("full").src = path;
  $("full").alt = title;
  $("label").textContent = idx + 1 + " / " + imgs.length + "　" + title;
  if (!$("viewer").open) $("viewer").showModal();
}
$("look").onclick = () => show(state === "night" ? 1 : 0);
document.querySelectorAll(".photo").forEach((b) => (b.onclick = () => show(Number(b.dataset.k))));
$("next").onclick = () => show(idx + 1);
$("prev").onclick = () => show(idx - 1);
$("exit").onclick = () => $("viewer").close();
$("viewer").onkeydown = (e) => {
  if (e.key === "ArrowRight") show(idx + 1);
  if (e.key === "ArrowLeft") show(idx - 1);
};
