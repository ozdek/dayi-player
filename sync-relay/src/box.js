// One group of devices' encrypted setup, in its own small database (see index.js).

/** Largest setup, encrypted, in bytes. Compressed ones are usually far below 1 MB. */
export const MAX_BYTES = 4_000_000;
/** A stored value may not pass 2 MB. */
const CHUNK = 1_000_000;
/** A box nobody opened for this long is deleted. */
export const KEEP_MS = 400 * 86_400_000;
const DAY_MS = 86_400_000;

export const json = (value, status = 200) => new Response(JSON.stringify(value), { status, headers: { "content-type": "application/json", "cache-control": "no-store" } });
const tag = (version) => `"${version}"`;

async function sha256(text) {
  const bytes = new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text)));
  return Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");
}

/** The body, or null as soon as it passes MAX_BYTES, whatever its headers claim. */
async function read(request) {
  if (Number(request.headers.get("content-length") || 0) > MAX_BYTES) return null;
  const parts = [];
  let size = 0;
  for await (const part of request.body ?? []) {
    size += part.byteLength;
    if (size > MAX_BYTES) return null;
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

/** One group of devices. Requests to a Durable Object with nothing awaited but its own storage run one after another. */
export class Box {
  constructor(ctx) {
    this.storage = ctx.storage;
  }

  async fetch(request) {
    const secret = await sha256(request.headers.get("authorization") || "");
    const body = request.method === "PUT" ? await read(request) : null;
    if (request.method === "PUT" && !body) return json({ error: "too big" }, 413);
    const box = await this.storage.get("box"); // { version, secret, chunks, seen }
    if (box && box.secret !== secret) return json({ error: "wrong code" }, 403);

    if (request.method === "DELETE") {
      await this.storage.deleteAlarm();
      await this.storage.deleteAll();
      return json({ ok: true });
    }
    if (request.method === "GET") {
      if (!box) return json({ error: "nothing here" }, 404);
      if (Date.now() - box.seen > DAY_MS) await this.keep({ ...box, seen: Date.now() });
      const headers = { etag: tag(box.version), "cache-control": "no-store", "content-type": "application/octet-stream" };
      if (request.headers.get("if-none-match") === tag(box.version)) return new Response(null, { status: 304, headers });
      const parts = await this.storage.get(names(box.chunks));
      return new Response(new Blob(names(box.chunks).map((n) => parts.get(n))), { headers });
    }

    const expected = request.headers.get("if-match");
    if (box ? expected !== tag(box.version) : request.headers.get("if-none-match") !== "*") return json({ error: "changed meanwhile" }, 412);
    if (body.length === 0) return json({ error: "empty" }, 400);
    const chunks = Math.ceil(body.length / CHUNK);
    const next = { version: crypto.randomUUID(), secret, chunks, seen: Date.now() };
    await this.storage.transaction(async (t) => {
      await t.put(Object.fromEntries(names(chunks).map((n, i) => [n, body.slice(i * CHUNK, (i + 1) * CHUNK)])));
      if (box && box.chunks > chunks) await t.delete(names(box.chunks).slice(chunks));
      await t.put("box", next);
    });
    await this.storage.setAlarm(next.seen + KEEP_MS);
    return new Response(null, { status: 204, headers: { etag: tag(next.version) } });
  }

  async keep(box) {
    await this.storage.put("box", box);
    await this.storage.setAlarm(box.seen + KEEP_MS);
  }

  /** Not opened for KEEP_MS. */
  async alarm() {
    await this.storage.deleteAll();
  }
}

const names = (chunks) => Array.from({ length: chunks }, (_, i) => `part${i}`);
