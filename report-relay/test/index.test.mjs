import { test } from "node:test";
import assert from "node:assert/strict";
import relay, { BODY_LIMIT, countDay, dailyIssue, issueFor, problem, recordPing, syncIssue } from "../src/index.js";

const good = { kind: "report", version: "0.7.7", android: "12", device: "Philips 65OLED935", note: "Archive stays live", log: "12-04 Player: Playing index.m3u8" };

test("a report needs a kind, a version and a log", () => {
  assert.equal(problem(good), null);
  assert.equal(problem({ ...good, kind: "ad" }), "unknown kind");
  assert.equal(problem({ ...good, kind: "problem" }), null); // noticed by Dayi Player itself
  assert.equal(problem({ ...good, version: "x" }), "no version");
  assert.equal(problem({ ...good, version: "0.9.82.4" }), null); // a small release has four numbers
  assert.equal(problem({ ...good, log: "" }), "no log");
  assert.equal(problem({ ...good, note: 5 }), "bad note");
  assert.equal(problem(null), "not a report");
});

test("an issue keeps the note and the newest part of a long log, within GitHub's limit", () => {
  const issue = issueFor({ ...good, log: "old line\n" + "x".repeat(200_000) + "\nnewest line" });
  assert.match(issue.title, /^Report · Dayi Player 0\.7\.7 · Philips 65OLED935 · Android 12$/);
  assert.ok(issue.body.includes("Archive stays live"));
  assert.ok(issue.body.includes("newest line"));
  assert.ok(!issue.body.includes("old line"));
  assert.ok(issue.body.length <= BODY_LIMIT, `${issue.body.length}`);
  assert.deepEqual(issue.labels, ["report"]);
});

test("a report is filed as an issue in the private repository, and its number comes back", async () => {
  const calls = [];
  globalThis.fetch = async (url, init) => {
    calls.push({ url, init });
    return new Response(JSON.stringify({ number: 42 }), { status: 201 });
  };
  const env = { REPORTS_REPO: "owner/dayiplayer-reports", GITHUB_TOKEN: "t0ken", LIMITER: { limit: async () => ({ success: true }) } };
  const response = await relay.fetch(new Request("https://relay.example/report", { method: "POST", body: JSON.stringify(good) }), env);
  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), { number: 42 });
  assert.equal(calls[0].url, "https://api.github.com/repos/owner/dayiplayer-reports/issues");
  assert.equal(calls[0].init.headers.authorization, "Bearer t0ken");
});

test("a long log arrives whole: the newest part in the issue, the earlier parts as comments, oldest first", async () => {
  const log = Array.from({ length: 6_000 }, (_, i) => `line ${i} ${"x".repeat(20)}`).join("\n"); // ~170 KB
  const calls = [];
  globalThis.fetch = async (url, init) => {
    calls.push({ url, body: JSON.parse(init.body).body });
    return new Response(JSON.stringify({ number: 42 }), { status: 201 });
  };
  const env = { REPORTS_REPO: "owner/dayiplayer-reports", GITHUB_TOKEN: "t", LIMITER: { limit: async () => ({ success: true }) } };
  const response = await relay.fetch(new Request("https://relay.example/report", { method: "POST", body: JSON.stringify({ ...good, log }) }), env);
  assert.deepEqual(await response.json(), { number: 42 });
  const comments = calls.slice(1);
  assert.ok(comments.length >= 2, `${comments.length} comments`);
  for (const c of comments) assert.equal(c.url, "https://api.github.com/repos/owner/dayiplayer-reports/issues/42/comments");
  for (const c of calls) assert.ok(c.body.length < 65_536, `${c.body.length}`);
  const all = [...comments.map((c) => c.body), calls[0].body].join("\n");
  for (const n of [0, 1, 2_999, 5_998, 5_999]) assert.ok(all.includes(`line ${n} `), `line ${n} is missing`);
  assert.ok(comments[0].body.includes("line 0 "), "the first comment starts with the oldest lines");
});

test("anything else is turned away before GitHub is asked", async () => {
  let asked = false;
  globalThis.fetch = async () => { asked = true; return new Response("{}"); };
  const env = { REPORTS_REPO: "o/r", GITHUB_TOKEN: "t", LIMITER: { limit: async () => ({ success: true }) } };
  assert.equal((await relay.fetch(new Request("https://relay.example/report"), env)).status, 404);
  assert.equal((await relay.fetch(new Request("https://relay.example/report", { method: "POST", body: "{" }), env)).status, 400);
  assert.equal((await relay.fetch(new Request("https://relay.example/report", { method: "POST", body: JSON.stringify({ ...good, kind: "spam" }) }), env)).status, 400);
  const slow = { ...env, LIMITER: { limit: async () => ({ success: false }) } };
  assert.equal((await relay.fetch(new Request("https://relay.example/report", { method: "POST", body: JSON.stringify(good) }), slow)).status, 429);
  assert.equal(asked, false);
});

function fakeKv() {
  const map = new Map();
  return {
    map,
    put: async (k, v) => void map.set(k, v),
    list: async ({ prefix }) => ({ keys: [...map.keys()].filter((k) => k.startsWith(prefix)).map((name) => ({ name })), list_complete: true }),
  };
}

test("a ping is counted once a day per install, and only a hash of its number is kept", async () => {
  const env = { STATS: fakeKv() };
  const now = new Date("2026-12-15T10:00:00Z");
  const id = "0b9f6a52-6a1e-4c3a-9d55-2d1d0a7a1111";
  assert.equal(await recordPing(env, { id, version: "0.9.36" }, now), null);
  assert.equal(await recordPing(env, { id, version: "0.9.36" }, now), null); // again the same day: still one
  await recordPing(env, { id: "1b9f6a52-6a1e-4c3a-9d55-2d1d0a7a2222", version: "0.9.35" }, now);
  assert.ok([...env.STATS.map.keys()].every((k) => !k.includes(id)));
  assert.deepEqual(await countDay(env, "2026-12-15"), { total: 2, versions: { "0.9.36": 1, "0.9.35": 1 } });
  assert.deepEqual(await countDay(env, "2026-12-14"), { total: 0, versions: {} });
});

test("a ping from a small release (four numbers) is counted", async () => {
  const env = { STATS: fakeKv() };
  assert.equal(await recordPing(env, { id: "0b9f6a52-6a1e-4c3a-9d55-2d1d0a7a1111", version: "0.9.82.4" }), null);
});

test("a bad ping is refused", async () => {
  const env = { STATS: fakeKv() };
  assert.equal(await recordPing(env, { id: "short", version: "0.9.36" }), "no id");
  assert.equal(await recordPing(env, { id: "x".repeat(20), version: "v" }), "no version");
  assert.equal(await recordPing(env, null), "not a ping");
});

test("/ping answers ok, and the daily issue lists the versions", async () => {
  const env = { STATS: fakeKv(), LIMITER: { limit: async () => ({ success: true }) } };
  const body = JSON.stringify({ id: "0b9f6a52-6a1e-4c3a-9d55-2d1d0a7a1111", version: "0.9.36" });
  const response = await relay.fetch(new Request("https://relay.example/ping", { method: "POST", body }), env);
  assert.equal(response.status, 200);
  const issue = dailyIssue("2026-12-14", { total: 3, versions: { "0.9.36": 2, "0.9.35": 1 } });
  assert.equal(issue.title, "Daily users · 2026-12-14 · 3");
  assert.deepEqual(issue.labels, ["daily"]);
  assert.ok(issue.body.includes("| 0.9.36 | 2 |"));
});

test("the cron files yesterday's count as an issue", async () => {
  const env = { STATS: fakeKv(), REPORTS_REPO: "owner/r", GITHUB_TOKEN: "t" };
  await recordPing(env, { id: "0b9f6a52-6a1e-4c3a-9d55-2d1d0a7a1111", version: "0.9.36" }, new Date("2026-12-14T12:00:00Z"));
  const calls = [];
  globalThis.fetch = async (url, init) => {
    calls.push({ url, body: JSON.parse(init.body) });
    return new Response("{}", { status: 201 });
  };
  await relay.scheduled({ scheduledTime: Date.parse("2026-12-15T00:10:00Z") }, env);
  assert.equal(calls[0].url, "https://api.github.com/repos/owner/r/issues");
  assert.equal(calls[0].body.title, "Daily users · 2026-12-14 · 1");
});

test("the daily issue says how full the sync server is, and a second one is filed when it needs a look", async () => {
  const well = { boxes: 120, bytes: 90e6, limit: 4500e6, added: 3, refused: 0, attention: false };
  const issue = dailyIssue("2026-12-14", { total: 3, versions: {} }, well);
  assert.ok(issue.body.includes("2% full (90 of 4500 MB), 120 groups of devices, 3 new"), issue.body);
  assert.equal(syncIssue("2026-12-14", well), null);
  const busy = { ...well, bytes: 2700e6, refused: 7, attention: true };
  assert.equal(syncIssue("2026-12-14", busy).title, "Sync server · 2026-12-14 · 60% full · 7 refused");

  const filed = async (SYNC) => {
    const titles = [];
    globalThis.fetch = async (url, init) => (titles.push(JSON.parse(init.body).title), new Response("{}", { status: 201 }));
    await relay.scheduled({ scheduledTime: Date.parse("2026-12-15T00:10:00Z") }, { STATS: fakeKv(), REPORTS_REPO: "owner/r", GITHUB_TOKEN: "t", SYNC });
    return titles.length;
  };
  assert.equal(await filed({ get: async () => well }), 1);
  assert.equal(await filed({ get: async (day) => (assert.equal(day, "2026-12-14"), busy) }), 2);
  assert.equal(await filed({ get: async () => { throw new Error("down"); } }), 1);
});
