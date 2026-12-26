// One group of devices' encrypted setup, or one encrypted backup or link, in its own small database (see index.js).

import { UNIT, meter } from "./meter.js";

/** Largest setup, encrypted, in bytes. Compressed ones are usually far below 1 MB. */
export const MAX_BYTES = 4_000_000;
/** A stored value may not pass 2 MB. */
const CHUNK = 1_000_000;
/** A box none of its devices opened for this long is deleted. Every sync reads it first, so any sync starts this anew. */
export const KEEP_MS = 180 * 86_400_000;
/** A backup is deleted this long after it was made, opened or not. The app says so too: CloudBackup.KEEP_MS. */
export const BACKUP_MS = 6 * 3_600_000;
/** A one-time link, which hands a new device the pairing code, waits this long. The app says so too: CloudLink.KEEP_MS. */
export const LINK_MS = 10 * 60_000;
/** A link holds one encrypted code, nothing longer. */
export const MAX_LINK_BYTES = 4096;
const DAY_MS = 86_400_000;

export const json = (value, status = 200) => new Response(JSON.stringify(value), { status, headers: { "content-type": "application/json", "cache-control": "no-store" } });
/** When a box goes: a backup or a link at its fixed time, a setup once it isn't used any more. */
const end = (box) => box.until ?? box.seen + KEEP_MS;
const tag = (version) => `"${version}"`;

async function sha256(text) {
  const bytes = new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text)));
  return Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");
}

/** The body, or null as soon as it passes [max] bytes, whatever its headers claim. */
async function read(request, max) {
  if (Number(request.headers.get("content-length") || 0) > max) return null;
  const parts = [];
  let size = 0;
  for await (const part of request.body ?? []) {
    size += part.byteLength;
    if (size > max) return null;
    parts.push(part);
  }
  const all = new Uint8Array(size);
  let at = 0;
  for (const part of parts) {
    all.set(part, at);
    at += part.byteLength;
  }
  return all;
}

/**
 * One group of devices. Requests to a Durable Object with nothing awaited but its own storage run one after another;
 * asking the meter lets another in, so what was read before it is checked again.
 */
export class Box {
  constructor(ctx, env) {
    this.storage = ctx.storage;
    this.env = env;
  }

  async fetch(request) {
    const kind = new URL(request.url).pathname.split("/")[2];
    const link = kind === "link";
    const keep = { backup: BACKUP_MS, link: LINK_MS }[kind];
    const secret = await sha256(request.headers.get("authorization") || "");
    const body = request.method === "PUT" ? await read(request, link ? MAX_LINK_BYTES : MAX_BYTES) : null;
    if (request.method === "PUT" && !body) return json({ error: "too big" }, 413);
    const box = await this.storage.get("box"); // { version, secret, chunks, units, seen, until (a backup's or a link's) }
    if (box && box.secret !== secret) return json({ error: "wrong code" }, 403);

    if (request.method === "DELETE") {
      await this.storage.deleteAlarm();
      await this.clear(box);
      return json({ ok: true });
    }
    if (request.method === "GET") {
      // A backup or a link whose time is up is gone, even if its alarm is late.
      if (!box || box.until <= Date.now()) return json({ error: "nothing here" }, 404);
      if (!box.until && Date.now() - box.seen > DAY_MS) await this.keep({ ...box, seen: Date.now() });
      const headers = { etag: tag(box.version), "cache-control": "no-store", "content-type": "application/octet-stream" };
      if (request.headers.get("if-none-match") === tag(box.version)) return new Response(null, { status: 304, headers });
      const parts = await this.storage.get(names(box.chunks));
      if (link) {
        // Handed out once: whoever comes second finds nothing.
        await this.storage.deleteAlarm();
        await this.clear(box);
      }
      return new Response(new Blob(names(box.chunks).map((n) => parts.get(n))), { headers });
    }

    const expected = request.headers.get("if-match");
    // A backup or a link is written once.
    if (keep && box) return json({ error: "there already" }, 412);
    if (box ? expected !== tag(box.version) : request.headers.get("if-none-match") !== "*") return json({ error: "changed meanwhile" }, 412);
    if (body.length === 0) return json({ error: "empty" }, 400);
    const chunks = Math.ceil(body.length / CHUNK);
    const units = Math.ceil(body.length / UNIT);
    const more = units - (box?.units ?? 0);
    if (!box || more > 0) {
      const address = request.headers.get("cf-connecting-ip") || "unknown";
      const { refused } = await meter(this.env, { op: "take", added: !box, units: more, address });
      if (refused) return json({ error: refused }, refused === "full" ? 507 : 503);
    }
    const next = { version: crypto.randomUUID(), secret, chunks, units, seen: Date.now(), ...(keep && { until: Date.now() + keep }) };
    let late = false;
    try {
      late = await this.replace(box, next, body);
    } catch (e) {
      if (!box || more > 0) await this.free(!box, more);
      throw e;
    }
    if (late) {
      if (!box || more > 0) await this.free(!box, more);
      return json({ error: "changed meanwhile" }, 412);
    }
    if (box && more < 0) await this.free(false, -more);
    await this.storage.setAlarm(end(next));
    return new Response(null, { status: 204, headers: { etag: tag(next.version) } });
  }

  /** Puts [next] in [box]'s place; true when another device was faster. */
  async replace(box, next, body) {
    const { chunks } = next;
    let late = false;
    await this.storage.transaction(async (t) => {
      late = (await t.get("box"))?.version !== box?.version;
      if (late) return;
      await t.put(Object.fromEntries(names(chunks).map((n, i) => [n, body.slice(i * CHUNK, (i + 1) * CHUNK)])));
      if (box && box.chunks > chunks) await t.delete(names(box.chunks).slice(chunks));
      await t.put("box", next);
    });
    return late;
  }

  /** Room given back. One that can't be only counts as used a while longer. */
  async free(removed, units) {
    await meter(this.env, { op: "free", removed, units }).catch(() => null);
  }

  async clear(box) {
    await this.storage.deleteAll();
    if (box) await this.free(true, box.units ?? 0);
  }

  /** Opened now. When that can't be noted (the storage is full), reading still works, and the next sync notes it. */
  async keep(box) {
    try {
      await this.storage.put("box", box);
      await this.storage.setAlarm(end(box));
    } catch (e) {
      console.error(e);
    }
  }

  /** Not opened for KEEP_MS, or a backup's or a link's time is up. */
  async alarm() {
    const box = await this.storage.get("box");
    // Opened since the alarm was set: it goes on from then.
    if (box && end(box) > Date.now()) await this.storage.setAlarm(end(box));
    else await this.clear(box);
  }
}

const names = (chunks) => Array.from({ length: chunks }, (_, i) => `part${i}`);
