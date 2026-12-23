// What all boxes hold together, in one small database: keeps a stranger from filling the storage everyone shares.

/** Space is counted in steps of this many bytes, so that most syncs don't have to ask here. */
export const UNIT = 250_000;
/** Nothing new past this; the free plan's 5 GB would fail for everyone. Setups that are there still sync. */
export const FULL = 4_500_000_000 / UNIT;
/** From here the server asks for its owner's attention (GET /status). */
export const WARN = FULL / 2;
/** What may be added in a day (UTC): by everyone, and new setups from one address. */
export const GROWTH_PER_DAY = 500_000_000 / UNIT;
export const NEW_PER_DAY = 500;
export const NEW_PER_ADDRESS = 20;

const today = () => new Date().toISOString().slice(0, 10);

/** One home's address: an IPv6 one is cut to its first half, as each device has many of them. */
export function home(address) {
  if (!address.includes(":")) return address;
  const start = address.split("::")[0].split(":").filter(Boolean);
  return [...start, "0", "0", "0", "0"].slice(0, 4).join(":");
}

/** The address under a key that is thrown away the next day, so nobody can tell afterwards which one it was. */
async function hidden(address, key) {
  const bytes = new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(`${key}:${home(address)}`)));
  return Array.from(bytes.slice(0, 8), (b) => b.toString(16).padStart(2, "0")).join("");
}

/** The one counter. Its calls touch only its own storage once the hash is made, so they run one after another. */
export class Meter {
  constructor(ctx) {
    this.storage = ctx.storage;
  }

  async fetch(request) {
    const ask = await request.json();
    if (ask.op === "take") return Response.json({ refused: await this.take(ask) });
    if (ask.op === "free") return Response.json(await this.free(ask));
    return Response.json(await this.usage(ask.day));
  }

  /** The day's counts; the day before's are kept without its addresses. */
  async day() {
    const kept = await this.storage.get("day");
    if (kept?.day === today()) return kept;
    if (kept) await this.storage.put("last", { day: kept.day, added: kept.added, grown: kept.grown, refused: kept.refused });
    const fresh = { day: today(), key: crypto.randomUUID(), added: 0, grown: 0, refused: 0, by: {} };
    await this.storage.put("day", fresh);
    return fresh;
  }

  /** Room for a new setup or a larger one: null when it was taken, or "full" or "later". */
  async take({ added, units, address }) {
    const who = await hidden(address, (await this.day()).key);
    const day = await this.day();
    const all = (await this.storage.get("all")) ?? { boxes: 0, units: 0 };
    if (added && (day.by[who] ?? 0) >= NEW_PER_ADDRESS) return "later";
    const why = all.units + units > FULL ? "full" : (added && day.added >= NEW_PER_DAY) || day.grown + units > GROWTH_PER_DAY ? "later" : null;
    if (why) {
      day.refused++;
    } else {
      if (added) {
        day.added++;
        day.by[who] = (day.by[who] ?? 0) + 1;
      }
      day.grown += units;
      await this.storage.put("all", { boxes: all.boxes + (added ? 1 : 0), units: all.units + units });
    }
    await this.storage.put("day", day);
    return why;
  }

  /** A setup was deleted or became smaller. The day's counts stay, or deleting would get around them. */
  async free({ removed, units }) {
    const all = (await this.storage.get("all")) ?? { boxes: 0, units: 0 };
    await this.storage.put("all", { boxes: Math.max(0, all.boxes - (removed ? 1 : 0)), units: Math.max(0, all.units - units) });
    return {};
  }

  /** For the daily report: what is kept now, what [day] added and was refused, and whether its owner should look. */
  async usage(day) {
    await this.day(); // yesterday's addresses go even when nobody started a setup today
    const all = (await this.storage.get("all")) ?? { boxes: 0, units: 0 };
    const counts = [await this.storage.get("day"), await this.storage.get("last")].find((d) => d?.day === day);
    return { boxes: all.boxes, bytes: all.units * UNIT, limit: FULL * UNIT, added: counts?.added ?? 0, refused: counts?.refused ?? 0, attention: all.units >= WARN || (counts?.refused ?? 0) > 0 };
  }
}

/** Asks the one Meter. */
export async function meter(env, ask) {
  const response = await env.METER.get(env.METER.idFromName("all")).fetch("https://meter/", { method: "POST", body: JSON.stringify(ask) });
  if (!response.ok) throw new Error(`meter: HTTP ${response.status}`);
  return response.json();
}
