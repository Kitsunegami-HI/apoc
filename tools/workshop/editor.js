"use strict";

const by = id => document.getElementById(id);
const lines = ["ammunition", "supplies"];
const plans = JSON.parse(by("defaults").textContent);
const materials = {};
const dirty = new Set();
let active = "ammunition";

function status(message, error = false) {
  by("message").textContent = message;
  by("message").classList.toggle("bad", error);
}

function check() {
  const plan = plans[active];
  try {
    // Keep the user's unfinished edits, including invalid material expressions, across tab changes.
    const costs = materials[active].map((text, i) => {
      try {
        return parseBill(text);
      } catch (error) {
        throw Error("Lv." + (i + 2) + " · " + error.message);
      }
    });
    plan.upgrades = costs;
    validate(plan);
    by("save").disabled = false;
    status(active + ".json　·　" + plan.products.length + " 个产品　·　数值检查通过");
    return true;
  } catch (error) {
    by("save").disabled = true;
    status(error.message, true);
    return false;
  }
}

function field(parent, name, value, set, numeric = false) {
  const input = document.createElement("input");
  input.setAttribute("aria-label", name);
  input.title = name;
  if (numeric) {
    input.type = "number";
    input.min = 0;
    input.max = 30000;
    input.step = 1;
  }
  input.value = value;
  input.oninput = () => {
    set(numeric ? input.valueAsNumber : input.value.trim());
    dirty.add(active);
    check();
  };
  parent.append(input);
  return input;
}

function renderRow(product, index) {
  const row = document.createElement("tr");
  by("rows").append(row);
  function cell(kind = "") {
    const td = document.createElement("td");
    td.className = kind;
    row.append(td);
    return td;
  }
  function optional(parent, key, title, placeholder) {
    const input = field(parent, title, product[key] || "", value => {
      if (value) product[key] = value;
      else delete product[key];
    });
    input.placeholder = placeholder;
  }
  const first = cell("name");
  field(first, "物品或弹药编号", product.id, value => product.id = value);
  optional(first, "label", "显示名", "默认名称");
  const levels = [];
  field(cell("num"), "解锁等级", product.level, value => {
    product.level = value;
    levels.forEach((td, i) => td.classList.toggle("off", value > i + 1));
  }, true);
  field(cell("num"), "每批数量", product.batch, value => product.batch = value, true);
  for (let i = 0; i < 5; i++) {
    const td = cell("rate" + (i + 1 < product.level ? " off" : ""));
    levels.push(td);
    for (const key of ["seconds", "capacity"]) {
      const label = "Lv." + (i + 1) + (key === "seconds" ? " 每批秒数" : " 库存上限");
      field(td, label, product[key][i], value => product[key][i] = value, true);
    }
  }
  optional(cell("blue"), "blueprint", "需要的研究解锁 ID", "无");
  const remove = document.createElement("button");
  remove.textContent = "×";
  remove.title = "移除本行";
  remove.onclick = () => {
    if (product.id && !confirm("从当前配置中移除 " + product.id + "？")) return;
    plans[active].products.splice(index, 1);
    dirty.add(active);
    draw();
  };
  cell().append(remove);
}

function draw() {
  const plan = plans[active];
  for (const id of lines) by(id).setAttribute("aria-pressed", String(id === active));
  by("blank").hidden = Boolean(plan);
  by("catalog").hidden = !plan;
  by("save").disabled = by("add").disabled = !plan;
  by("rows").replaceChildren();
  by("bills").replaceChildren();
  if (!plan) {
    status("等待导入 " + active + ".json");
    return;
  }
  materials[active] ??= plan.upgrades.map(bill =>
    Object.entries(bill).map(([key, n]) => key + "=" + n).join(", "));
  plan.products.forEach(renderRow);
  materials[active].forEach((text, i) => {
    const label = document.createElement("label");
    label.textContent = "升至 Lv." + (i + 2);
    by("bills").append(label);
    field(label, "物品 ID=数量", text, value => materials[active][i] = value);
  });
  check();
}

for (const id of lines) by(id).onclick = () => {
  active = id;
  draw();
};

by("add").onclick = () => {
  const products = plans[active].products;
  if (products.length >= 48) return status("最多 48 个产品。", true);
  products.push({ id: "", level: 1, batch: 1, seconds: [180, 160, 140, 120, 100], capacity: [4, 5, 6, 8, 10] });
  dirty.add(active);
  draw();
  by("rows").lastElementChild.querySelector("input").focus();
};

by("load").onclick = () => by("files").click();
by("files").onchange = async event => {
  const pending = new Map();
  const files = Array.from(event.target.files);
  const destination = active;
  event.target.value = "";
  if (!files.length) return;
  try {
    for (const file of files) {
      let key = lines.find(line => file.name === line + ".json");
      if (!key && files.length === 1) key = destination;
      if (!key || pending.has(key)) throw Error("批量导入时请选择 ammunition.json 和 supplies.json。");
      const json = JSON.parse(await file.text());
      pending.set(key, validate(json));
    }
    const keys = [...pending.keys()];
    if (keys.some(k => dirty.has(k)) && !confirm("导入将覆盖对应产线尚未导出的修改，继续吗？")) return;
    for (const [key, plan] of pending) {
      plans[key] = plan;
      delete materials[key];
      dirty.delete(key);
    }
    active = pending.has(destination) ? destination : keys[0];
    draw();
  } catch (error) {
    status("导入失败　" + error.message, true);
  }
};

by("save").onclick = () => {
  if (!check()) return;
  const link = document.createElement("a");
  const content = encode(plans[active]);
  link.href = URL.createObjectURL(new Blob([content], { type: "application/json" }));
  link.download = active + ".json";
  link.click();
  dirty.delete(active);
  setTimeout(() => URL.revokeObjectURL(link.href), 5000);
};

window.addEventListener("beforeunload", event => {
  if (dirty.size) {
    event.preventDefault();
    event.returnValue = true;
  }
});

draw();
