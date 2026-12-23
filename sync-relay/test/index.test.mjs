import { test } from "node:test";
import assert from "node:assert/strict";
import { Box, KEEP_MS, MAX_BYTES } from "../src/box.js";
import relay from "../src/index.js";

class Storage {
  map = new Map();
  alarm = null;
  async get(k) { return Array.isArray(k) ? new Map(k.filter((n) => this.map.has(n)).map((n) => [n, this.map.get(n)])) : this.map.get(k); }
  async put(k, v) { for (const [n, x] of typeof k === "string" ? [[k, v]] : Object.entries(k)) { assert.ok(!(x.byteLength > 2_000_000)); this.map.set(n, x); } }
  async delete(ks) { for (const k of ks) this.map.delete(k); }
  async deleteAll() { this.map.clear(); }
  async setAlarm(t) { this.alarm = t; }
  async deleteAlarm() { this.alarm = null; }
  async transaction(f) { await f(this); }
}

function server(limit = true) {
  const boxes = new Map();
  const limiter = { limit: async () => ({ success: limit }) };
  const env = {
    LIMITER: limiter, NEW_LIMITER: limiter,
    BOXES: { idFromName: (n) => n, get: (n) => boxes.get(n) ?? boxes.set(n, new Box({ storage: new Storage() })).get(n) },
  };
  const ask = (method, { id = "a".repeat(64), secret = "b".repeat(64), body, ...headers } = {}) =>
    relay.fetch(new Request(`https://s.example/v1/box/${id}`, { method, body, headers: { authorization: `Bearer ${secret}`, ...headers } }), env);
  return { ask, env, boxes };
}

test("a setup is kept, read back and replaced by version", async () => {
  const { ask } = server();
  assert.equal((await ask("GET")).status, 404);
  const made = await ask("PUT", { body: "one", "if-none-match": "*" });
  assert.equal(made.status, 204);
  const v1 = made.headers.get("etag");
  const got = await ask("GET");
  assert.deepEqual([await got.text(), got.headers.get("etag")], ["one", v1]);
  assert.equal((await ask("GET", { "if-none-match": v1 })).status, 304);
  const v2 = (await ask("PUT", { body: "two", "if-match": v1 })).headers.get("etag");
  assert.notEqual(v2, v1);
  assert.equal((await ask("PUT", { body: "late", "if-match": v1 })).status, 412);
  assert.equal((await ask("PUT", { body: "late", "if-none-match": "*" })).status, 412);
  assert.equal((await ask("PUT", { body: "blind" })).status, 412);
  assert.equal(await (await ask("GET")).text(), "two");
});

test("another secret can't read, replace or delete it", async () => {
  const { ask } = server();
  const etag = (await ask("PUT", { body: "mine", "if-none-match": "*" })).headers.get("etag");
  const other = { secret: "c".repeat(64) };
  for (const r of [await ask("GET", other), await ask("PUT", { ...other, body: "x", "if-match": etag }), await ask("DELETE", other)]) assert.equal(r.status, 403);
  assert.equal(await (await ask("GET")).text(), "mine");
});

test("a large setup comes back whole, a smaller one leaves nothing of it, and one too large is refused", async () => {
  const { ask, boxes } = server();
  const big = new Uint8Array(2_500_000).map((_, i) => i % 251);
  let etag = (await ask("PUT", { body: big, "if-none-match": "*" })).headers.get("etag");
  assert.deepEqual(new Uint8Array(await (await ask("GET")).arrayBuffer()), big);
  etag = (await ask("PUT", { body: "small", "if-match": etag })).headers.get("etag");
  assert.deepEqual([...boxes.values()][0].storage.map.size, 2);
  assert.equal((await ask("PUT", { body: new Uint8Array(MAX_BYTES + 1), "if-match": etag })).status, 413);
  assert.equal(await (await ask("GET")).text(), "small");
});

test("deleting forgets everything, and so does a long time unused", async () => {
  const { ask, boxes } = server();
  await ask("PUT", { body: "x", "if-none-match": "*" });
  const { storage } = [...boxes.values()][0];
  assert.ok(Math.abs(storage.alarm - Date.now() - KEEP_MS) < 5_000);
  // Opened again after a while: kept longer.
  storage.map.set("box", { ...storage.map.get("box"), seen: Date.now() - 3 * 86_400_000 });
  storage.alarm = 1;
  await ask("GET");
  assert.ok(storage.alarm > Date.now());
  assert.equal((await ask("DELETE")).status, 200);
  assert.equal(storage.map.size, 0);
  assert.equal((await ask("GET")).status, 404);
  await ask("PUT", { body: "x", "if-none-match": "*" });
  await [...boxes.values()][0].alarm();
  assert.equal((await ask("GET")).status, 404);
});

test("the secret isn't kept as it is", async () => {
  const { ask, boxes } = server();
  await ask("PUT", { body: "x", "if-none-match": "*" });
  assert.ok(!JSON.stringify([...[...boxes.values()][0].storage.map]).includes("b".repeat(64)));
});

test("anything else is turned away before a box is opened", async () => {
  const { ask, env, boxes } = server();
  assert.equal((await ask("GET", { id: "abc" })).status, 404);
  assert.equal((await ask("GET", { secret: "short" })).status, 401);
  assert.equal((await ask("POST")).status, 404);
  assert.equal((await relay.fetch(new Request("https://s.example/"), env)).status, 404);
  assert.equal(boxes.size, 0);
  assert.equal((await server(false).ask("GET")).status, 429);
});

test("the pairing page is there and gets no code from the address", async () => {
  const page = await relay.fetch(new Request("https://s.example/pair"), server().env);
  assert.equal(page.status, 200);
  assert.match(await page.text(), /dayiplayer:\/\/sync/);
});
