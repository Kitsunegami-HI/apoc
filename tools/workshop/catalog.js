"use strict";

// Keep bounds in sync with WorkshopPlans.Plan.CODEC. Registry lookups belong to the game.
const validId = value => typeof value === "string" && /^[a-z0-9_.-]+:[a-z0-9_.\/-]+$/.test(value);
const inRange = (n, min, max) => Number.isInteger(n) && n >= min && n <= max;

function validate(plan) {
  if (!Array.isArray(plan?.products) || !inRange(plan.products.length, 1, 48)) {
    throw Error("产品数量应为 1 至 48。");
  }
  if (!Array.isArray(plan.upgrades) || plan.upgrades.length !== 4) {
    throw Error("需要四次升级的材料清单。");
  }
  for (const [i, cost] of plan.upgrades.entries()) {
    if (!cost || Array.isArray(cost) || !inRange(Object.keys(cost).length, 1, 6) ||
        Object.entries(cost).some(([k, n]) => !validId(k) || !inRange(n, 1, 2304))) {
      throw Error("请检查升至 " + (i + 2) + " 级的材料清单。");
    }
  }
  const seen = new Set();
  for (const [i, row] of plan.products.entries()) {
    if (!row || !validId(row.id) || seen.has(row.id)) {
      throw Error("第 " + (i + 1) + " 行产品 ID 缺失、重复或格式错误。");
    }
    seen.add(row.id);
    if (row.label !== undefined && (typeof row.label !== "string" || row.label.length > 60)) {
      throw Error(row.id + " 的显示名最多 60 个字符。");
    }
    if (!inRange(row.level, 1, 5) || !inRange(row.batch, 1, 512)) {
      throw Error(row.id + " 的等级应为 1 至 5，每批应为 1 至 512。");
    }
    if (row.blueprint !== undefined && !validId(row.blueprint)) {
      throw Error(row.id + " 的蓝图 ID 格式错误。");
    }
    for (const key of ["seconds", "capacity"]) {
      if (!Array.isArray(row[key]) || row[key].length !== 5) throw Error(row.id + " 需要五个等级的数值。");
      for (const [j, n] of row[key].entries()) {
        const min = j + 1 < row.level ? 0 : key === "seconds" ? 1 : row.batch;
        if (!inRange(n, min, 30000)) {
          const name = key === "seconds" ? "秒数" : "容量";
          throw Error(row.id + " 的 Lv." + (j + 1) + " " + name + " 应为 " + min + " 至 30000 的整数。");
        }
      }
    }
  }
  return plan;
}

function parseBill(text) {
  const bill = {};
  for (const pair of text.split(",")) {
    const parts = pair.split("=").map(token => token.trim());
    const [key, count] = parts;
    if (parts.length !== 2 || !validId(key) || Object.hasOwn(bill, key) || !/^\d+$/.test(count)) {
      throw Error("请按 物品ID=数量 填写，每种材料只能出现一次。");
    }
    bill[key] = Number(count);
  }
  return bill;
}

function encode(plan) {
  return JSON.stringify(validate(plan), null, 2).replace(
    /^(\s*"(?:seconds|capacity)": )\[\s*(\d+(?:,\s*\d+){4})\s*\]/gm,
    (_, key, list) => key + "[" + list.replace(/\s+/g, " ") + "]"
  ) + "\n";
}

if (typeof module !== "undefined") module.exports = { validate, parseBill, encode };
