import { test } from "node:test";
import assert from "node:assert/strict";
import { BACKUP_MS, Box, KEEP_MS, LINK_MS, MAX_BYTES, MAX_LINK_BYTES } from "../src/box.js";
import relay from "../src/index.js";
import { FULL, GROWTH_PER_DAY, home, Meter, NEW_PER_ADDRESS, NEW_PER_DAY, UNIT } from "../src/meter.js";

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
  const counter = new Meter({ storage: new Storage() });
  const env = {
    METER: { idFromName: (n) => n, get: () => ({ fetch: (url, init) => counter.fetch(new Request(url, init)) }) },
    LIMITER: limiter, NEW_LIMITER: limiter,
    BOXES: { idFromName: (n) => n, get: (n) => boxes.get(n) ?? boxes.set(n, new Box({ storage: new Storage() }, env)).get(n) },
  };
  const ask = (method, { kind = "box", id = "a".repeat(64), secret = "b".repeat(64), body, ...headers } = {}) =>
    relay.fetch(new Request(`https://s.example/v1/${kind}/${id}`, { method, body, headers: { authorization: `Bearer ${secret}`, ...headers } }), env);
  return { ask, env, boxes, counter };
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
  assert.equal((await ask("GET")).status, 200, "used a moment ago");
  const box = [...boxes.values()][0];
  box.storage.map.set("box", { ...box.storage.map.get("box"), seen: Date.now() - KEEP_MS });
  await box.alarm();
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

test("the pages behind the QR codes are there and get no code from the address", async () => {
  for (const [path, link] of [["pair", "dayiplayer://sync?server="], ["restore", "dayiplayer://backup?code="]]) {
    const page = await relay.fetch(new Request(`https://s.example/${path}`), server().env);
    assert.equal(page.status, 200);
    const text = await page.text();
    assert.ok(text.includes(link));
    assert.doesNotThrow(() => new Function(/<script>([^]*)<\/script>/.exec(text)[1]), "its script is valid");
  }
});

test("a backup is written once, read with its secret as often as needed, and gone after 6 hours", async () => {
  const { ask, boxes, counter } = server();
  const backup = { kind: "backup" };
  assert.equal((await ask("PUT", { ...backup, body: "saved", "if-none-match": "*" })).status, 204);
  assert.equal((await ask("GET")).status, 404, "a setup with the same id is another box");
  const box = [...boxes].find(([name]) => name.startsWith("backup:"))[1];
  assert.ok(Math.abs(box.storage.alarm - Date.now() - BACKUP_MS) < 5_000);
  const { etag } = Object.fromEntries((await ask("GET", backup)).headers);
  assert.equal((await ask("PUT", { ...backup, body: "other", "if-match": etag })).status, 412);
  assert.equal((await ask("PUT", { ...backup, body: "other", "if-none-match": "*" })).status, 412);
  assert.equal((await ask("GET", { ...backup, secret: "c".repeat(64) })).status, 403);

  // Five hours on, reading it doesn't keep it any longer.
  const until = Date.now() + 3_600_000;
  box.storage.map.set("box", { ...box.storage.map.get("box"), seen: until - BACKUP_MS, until });
  box.storage.alarm = until;
  assert.equal(await (await ask("GET", backup)).text(), "saved");
  assert.equal(box.storage.alarm, until);

  // Its time is up: not handed out even before the alarm, and nothing is left after it.
  box.storage.map.set("box", { ...box.storage.map.get("box"), until: Date.now() - 1 });
  assert.equal((await ask("GET", backup)).status, 404);
  await box.alarm();
  assert.equal(box.storage.map.size, 0);
  assert.deepEqual(counter.storage.map.get("all"), { boxes: 0, units: 0 });
});

test("a backup can be deleted before its time", async () => {
  const { ask } = server();
  await ask("PUT", { kind: "backup", body: "saved", "if-none-match": "*" });
  assert.equal((await ask("DELETE", { kind: "backup" })).status, 200);
  assert.equal((await ask("GET", { kind: "backup" })).status, 404);
});

test("a one-time link is handed out once, small, and gone after 10 minutes", async () => {
  const { ask, boxes, counter } = server();
  const link = { kind: "link" };
  const put = (body) => ask("PUT", { ...link, body, "if-none-match": "*" });
  assert.equal((await put(new Uint8Array(MAX_LINK_BYTES + 1))).status, 413);
  assert.equal((await put("sealed")).status, 204);
  assert.equal((await put("other")).status, 412);
  const box = [...boxes].find(([name]) => name.startsWith("link:"))[1];
  assert.ok(Math.abs(box.storage.alarm - Date.now() - LINK_MS) < 5_000);
  assert.equal((await ask("GET", { ...link, secret: "c".repeat(64) })).status, 403, "a wrong secret doesn't use it up");
  assert.equal(await (await ask("GET", link)).text(), "sealed");
  assert.equal((await ask("GET", link)).status, 404);
  assert.deepEqual([box.storage.map.size, box.storage.alarm], [0, null]);
  assert.deepEqual(counter.storage.map.get("all"), { boxes: 0, units: 0 });

  await put("late");
  box.storage.map.set("box", { ...box.storage.map.get("box"), until: Date.now() - 1 });
  assert.equal((await ask("GET", link)).status, 404);
  await box.alarm();
  assert.equal(box.storage.map.size, 0);

  await put("cancelled");
  assert.equal((await ask("DELETE", link)).status, 200);
  assert.equal((await ask("GET", link)).status, 404);
});

const id = (n) => String(n).padStart(64, "0");
const create = (ask, n, address = `10.0.${n >> 8}.${n & 255}`, body = "x") => ask("PUT", { id: id(n), body, "if-none-match": "*", "cf-connecting-ip": address });
const held = (counter) => counter.storage.map.get("all");

test("the space used is counted as setups come, grow, shrink and go", async () => {
  const { ask, counter } = server();
  const small = (await create(ask, 1)).headers.get("etag");
  assert.deepEqual(held(counter), { boxes: 1, units: 1 });
  const big = (await ask("PUT", { id: id(1), body: new Uint8Array(4 * UNIT), "if-match": small })).headers.get("etag");
  assert.deepEqual(held(counter), { boxes: 1, units: 4 });
  await ask("PUT", { id: id(1), body: "x", "if-match": big });
  assert.deepEqual(held(counter), { boxes: 1, units: 1 });
  await ask("DELETE", { id: id(1) });
  await ask("DELETE", { id: id(1) });
  assert.deepEqual(held(counter), { boxes: 0, units: 0 });
});

test("one address can only start so many setups in a day, deleting them or not", async () => {
  const { ask, counter } = server();
  for (let i = 0; i < NEW_PER_ADDRESS; i++) assert.equal((await create(ask, i, "1.2.3.4")).status, 204);
  await ask("DELETE", { id: id(0) });
  assert.equal((await create(ask, 99, "1.2.3.4")).status, 503);
  assert.equal((await create(ask, 99, "1.2.3.5")).status, 204);
  assert.ok(!JSON.stringify([...counter.storage.map]).includes("1.2.3"), "the address isn't kept");
  // The next day it may again, and the address counts are gone.
  counter.storage.map.set("day", { ...counter.storage.map.get("day"), day: "2020-01-01" });
  await counter.usage("2020-01-01");
  assert.deepEqual(counter.storage.map.get("day").by, {});
  assert.equal((await create(ask, 100, "1.2.3.4")).status, 204);
  assert.deepEqual(Object.keys(counter.storage.map.get("last")), ["day", "added", "grown", "refused"]);
});

test("an IPv6 home is one address", () => {
  assert.equal(home("2a02:ff0:1:2:aaaa::1"), home("2a02:ff0:1:2:bbbb:1:2:3"));
  assert.notEqual(home("2a02:ff0:1:2::1"), home("2a02:ff0:1:3::1"));
  assert.equal(home("2a02::1"), "2a02:0:0:0");
});

test("a full server and a used-up day turn new setups away, but not those that sync already", async () => {
  const { ask, env, counter } = server();
  const etag = (await create(ask, 1)).headers.get("etag");
  assert.equal((await relay.fetch(new Request("https://s.example/status"), env)).status, 200);
  counter.storage.map.set("all", { boxes: 9, units: FULL });
  assert.equal((await create(ask, 2)).status, 507);
  assert.equal((await ask("GET", { id: id(2) })).status, 404);
  const again = await ask("PUT", { id: id(1), body: "y", "if-match": etag });
  assert.equal(again.status, 204);
  assert.equal((await ask("PUT", { id: id(1), body: new Uint8Array(2 * UNIT), "if-match": again.headers.get("etag") })).status, 507);
  assert.equal(await (await ask("GET", { id: id(1) })).text(), "y");
  assert.equal((await relay.fetch(new Request("https://s.example/status"), env)).status, 503);

  for (const used of [{ added: NEW_PER_DAY }, { grown: GROWTH_PER_DAY }]) {
    const s = server();
    await create(s.ask, 1);
    s.counter.storage.map.set("day", { ...s.counter.storage.map.get("day"), ...used });
    assert.equal((await create(s.ask, 2)).status, 503);
  }
});

test("two devices starting at the same moment: one wins, and only it is counted", async () => {
  const { ask, counter } = server();
  const status = (await Promise.all([create(ask, 1), create(ask, 1)])).map((r) => r.status).sort();
  assert.deepEqual(status, [204, 412]);
  assert.deepEqual(held(counter), { boxes: 1, units: 1 });
});

test("when Cloudflare's own limit is used up, the app is told to come back later", async () => {
  const { ask, env } = server();
  env.BOXES.get = () => ({ fetch: async () => { throw new Error("Exceeded allowed rows written in Durable Objects free tier."); } });
  assert.equal((await ask("GET")).status, 503);
});

test("a device that only reads, even an unchanged setup, keeps it for its group", async () => {
  const { ask, boxes } = server();
  const etag = (await ask("PUT", { body: "x", "if-none-match": "*" })).headers.get("etag");
  const { storage } = [...boxes.values()][0];
  const old = Date.now() - KEEP_MS + 86_400_000;
  storage.map.set("box", { ...storage.map.get("box"), seen: old });
  storage.alarm = old + KEEP_MS;
  assert.equal((await ask("GET", { "if-none-match": etag })).status, 304);
  assert.ok(storage.alarm > Date.now() + KEEP_MS - 5_000);
  // The storage is full: reading goes on.
  storage.map.set("box", { ...storage.map.get("box"), seen: old });
  storage.put = async () => { throw new Error("database or disk is full: SQLITE_FULL"); };
  assert.equal(await (await ask("GET")).text(), "x");
});
