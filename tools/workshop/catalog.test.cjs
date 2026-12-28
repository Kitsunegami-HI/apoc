const test = require("node:test");
const assert = require("node:assert/strict");
const path = require("node:path");
const { validate, parseBill, encode } = require("./catalog.js");

const root = path.resolve(__dirname, "../../apoc-ark/src/main/resources/data/apoc_ark/apoc_ark/workshop");
for (const key of ["ammunition", "supplies"]) {
  const original = require(path.join(root, key + ".json"));
  test(key + " round trips with all five tiers and recipes intact", () => {
    assert.deepEqual(JSON.parse(encode(original)), original);
    const plan = structuredClone(original);
    plan.products[0].label = "Test [1,2,3,4,5]";
    plan.products[0].seconds[4] = 32;
    plan.products[0].blueprint = "example:research";
    plan.upgrades[3] = parseBill("minecraft:glass=5, example:part=2");
    assert.deepEqual(JSON.parse(encode(plan)), plan);
  });

  test(key + " rejects invalid input before export", () => {
    for (const change of [
      p => p.products.push(p.products[0]),
      p => p.products[0].id = "bad ID",
      p => p.products[0].level = 6,
      p => p.products[0].level = 1.5,
      p => p.products[0].seconds.pop(),
      p => p.products[0].seconds[4] = 0,
      p => p.products[0].capacity[4] = p.products[0].batch - 1,
      p => p.products[0].blueprint = "not a key",
      p => p.upgrades[1] = {},
      p => p.upgrades[1] = { "minecraft:iron_ingot": 2305 }
    ]) {
      const plan = structuredClone(original);
      change(plan);
      assert.throws(() => validate(plan));
    }
  });
}

test("upgrade costs reject repeated keys and unfinished expressions", () => {
  assert.deepEqual(parseBill("minecraft:iron_ingot=8, minecraft:redstone=4"),
    { "minecraft:iron_ingot": 8, "minecraft:redstone": 4 });
  assert.throws(() => parseBill("minecraft:redstone=4, minecraft:redstone=6"));
  assert.throws(() => parseBill("minecraft:iron_ingot="));
  assert.throws(() => parseBill("minecraft:iron_ingot=1.7"));
});
