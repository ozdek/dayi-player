// Dayi Player report relay.
//
// When a viewer chooses "Send a report to the developer" in Dayi Player (or turned on automatic crash reports), the app
// posts the report here, and this files it as an issue in the developer's private reports repository. Nothing else
// is kept: no database, no analytics. What a report holds is listed in ../PRIVACY.md.
//
// Settings (Cloudflare): REPORTS_REPO ("owner/name"), the GITHUB_TOKEN secret (fine-grained, Issues: write on that
// repository only) and the LIMITER rate-limiting binding (see wrangler.toml).

/** Largest report accepted, in bytes. */
export const MAX_BYTES = 300_000;
/** GitHub takes at most 65,536 characters in an issue body; the newest part of the log is kept. */
export const BODY_LIMIT = 60_000;

/** A version name: two to four numbers (small releases are 0.9.82.1). */
const VERSION = /^\d+(\.\d+){1,3}$/;

// report: sent by a viewer; crash: Dayi Player closed; problem: something Dayi Player noticed itself (all opt-in for automatic ones).
const KINDS = new Set(["report", "crash", "problem"]);

/** Checks a report's shape; returns an error message, or null when it is fine. */
export function problem(report) {
  if (report === null || typeof report !== "object") return "not a report";
  if (!KINDS.has(report.kind)) return "unknown kind";
  if (typeof report.version !== "string" || !VERSION.test(report.version)) return "no version";
  if (typeof report.log !== "string" || report.log.length === 0) return "no log";
  for (const field of ["android", "device", "note"]) {
    if (report[field] !== undefined && typeof report[field] !== "string") return `bad ${field}`;
  }
  return null;
}

/** Comments that carry the earlier part of a long log (with the issue, they hold more than MAX_BYTES). */
const MAX_COMMENTS = 5;

/**
 * The issue a report becomes: a short title, the viewer's note, then the newest part of the log; the earlier parts of
 * a long log follow as comments, oldest first, so the whole log arrives.
 */
export function issueFor(report) {
  const note = (report.note || "").trim().slice(0, 2_000);
  const device = `${(report.device || "?").slice(0, 80)} · Android ${(report.android || "?").slice(0, 20)}`;
  const title = `${{ crash: "Crash", problem: "Problem" }[report.kind] || "Report"} · Dayi Player ${report.version} · ${device}`;
  const head = [
    `**Dayi Player ${report.version}** · ${device} · ${report.kind}`,
    note ? `\n**What happened:**\n\n${note.replace(/```/g, "'''")}` : "\n_(no note)_",
    report.log.length > BODY_LIMIT - 2_500 ? "\n**Log** (newest part; the earlier part is in the comments below):\n" : "\n**Log:**\n",
  ].join("\n");
  const room = BODY_LIMIT - head.length - 20;
  const newest = report.log.slice(-room);
  const comments = [];
  let end = report.log.length - newest.length;
  while (end > 0 && comments.length < MAX_COMMENTS) {
    const start = Math.max(0, end - (BODY_LIMIT - 100));
    comments.unshift(report.log.slice(start, end));
    end = start;
  }
  const fence = (text) => `\`\`\`\n${text.replace(/```/g, "'''")}\n\`\`\``;
  return {
    title: title.slice(0, 200),
    body: `${head}\n${fence((newest.length < report.log.length ? "…\n" : "") + newest)}`,
    labels: [report.kind],
    comments: comments.map((part, i) => `**Earlier log, part ${i + 1} of ${comments.length}**\n${fence((i === 0 && end > 0 ? "…\n" : "") + part)}`),
  };
}

function json(value, status = 200) {
  return new Response(JSON.stringify(value), { status, headers: { "content-type": "application/json" } });
}

/** UTC day as YYYY-MM-DD. */
export function dayOf(date) {
  return date.toISOString().slice(0, 10);
}

async function sha256(text) {
  const bytes = new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text)));
  return Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");
}

/**
 * One anonymous "in use today" ping. Only a daily hash of the install's random number is stored (the key holds the day,
 * the version and the hash; the value is empty), for 3 days. The address the ping came from is not kept.
 */
export async function recordPing(env, ping, now = new Date()) {
  if (ping === null || typeof ping !== "object") return "not a ping";
  if (typeof ping.id !== "string" || ping.id.length < 16 || ping.id.length > 64) return "no id";
  if (typeof ping.version !== "string" || !VERSION.test(ping.version)) return "no version";
  const day = dayOf(now);
  const hash = (await sha256(`${day}:${ping.id}`)).slice(0, 32);
  await env.STATS.put(`p:${day}:${ping.version}:${hash}`, "1", { expirationTtl: 3 * 86_400 });
  return null;
}

/** The count of [day]'s pings, per version: { total, versions: { "0.9.36": 12, … } }. */
export async function countDay(env, day) {
  const versions = {};
  let total = 0;
  let cursor;
  do {
    const page = await env.STATS.list({ prefix: `p:${day}:`, cursor });
    for (const { name } of page.keys) {
      const version = name.split(":")[2];
      versions[version] = (versions[version] || 0) + 1;
      total++;
    }
    cursor = page.list_complete ? undefined : page.cursor;
  } while (cursor);
  return { total, versions };
}

/** The issue for a day's count, in the private reports repository. */
export function dailyIssue(day, { total, versions }, sync = null) {
  const rows = Object.entries(versions)
    .sort((a, b) => b[1] - a[1])
    .map(([version, n]) => `| ${version} | ${n} |`);
  return {
    title: `Daily users · ${day} · ${total}`,
    body: `**${total}** active installs on ${day} (UTC), counting only those that have the daily count on.\n\n| Version | Installs |\n|---|---|\n${rows.join("\n") || "| – | 0 |"}${sync ? `\n\n**Sync server:** ${full(sync)}, ${sync.boxes} groups of devices, ${sync.added} new.` : ""}`,
    labels: ["daily"],
  };
}

const full = ({ bytes, limit }) => `${Math.round((100 * bytes) / limit)}% full (${Math.round(bytes / 1e6)} of ${Math.round(limit / 1e6)} MB)`;

/**
 * An issue of its own when the sync server fills up or turned setups away on [day]; null when all is well.
 * GitHub doesn't notify the developer of issues their own token opens: .github/workflows/sync-status.yml does that.
 */
export function syncIssue(day, sync) {
  if (!sync.attention) return null;
  return {
    title: `Sync server · ${day} · ${Math.round((100 * sync.bytes) / sync.limit)}% full${sync.refused ? ` · ${sync.refused} refused` : ""}`,
    body: `The sync server is ${full(sync)}, with ${sync.boxes} groups of devices, ${sync.added} of them new on ${day} (UTC).\n\n${sync.refused ? `**${sync.refused}** new or larger setups were turned away that day: the storage or a daily limit was used up. ` : ""}When it is full, devices that sync already go on, but new ones can't start. The limits are in \`sync-relay/src/meter.js\`; far more new groups than new users means someone is filling it on purpose.`,
    labels: ["problem"],
  };
}

function githubHeaders(env) {
  return {
    authorization: `Bearer ${env.GITHUB_TOKEN}`,
    accept: "application/vnd.github+json",
    "content-type": "application/json",
    "user-agent": "dayiplayer-report-relay",
    "x-github-api-version": "2022-11-28",
  };
}

export default {
  /** Cron (daily, just after midnight UTC): yesterday's count as one issue, and one more if the sync server needs a look. */
  async scheduled(event, env) {
    const yesterday = dayOf(new Date((event?.scheduledTime ?? Date.now()) - 86_400_000));
    // The count goes out whether the sync server answers or not.
    const sync = env.SYNC ? await env.SYNC.get(yesterday).catch((e) => (console.error(e), null)) : null;
    const issues = [dailyIssue(yesterday, await countDay(env, yesterday), sync), sync && syncIssue(yesterday, sync)];
    for (const issue of issues.filter(Boolean)) {
      const response = await fetch(`https://api.github.com/repos/${env.REPORTS_REPO}/issues`, {
        method: "POST",
        headers: githubHeaders(env),
        body: JSON.stringify(issue),
      });
      if (!response.ok) throw new Error(`daily issue not filed: HTTP ${response.status}`);
    }
  },

  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method === "POST" && url.pathname === "/ping") {
      if (Number(request.headers.get("content-length") || 0) > 1_000) return json({ error: "too big" }, 413);
      if (env.LIMITER) {
        const { success } = await env.LIMITER.limit({ key: request.headers.get("cf-connecting-ip") || "unknown" });
        if (!success) return json({ error: "too many requests" }, 429);
      }
      let ping;
      try {
        ping = JSON.parse(await request.text());
      } catch {
        return json({ error: "not JSON" }, 400);
      }
      if (!env.STATS) return json({ error: "not counting" }, 503);
      const why = await recordPing(env, ping);
      return why ? json({ error: why }, 400) : json({ ok: true });
    }
    if (request.method !== "POST" || url.pathname !== "/report") return json({ error: "not found" }, 404);
    if (Number(request.headers.get("content-length") || 0) > MAX_BYTES) return json({ error: "too big" }, 413);
    if (env.LIMITER) {
      const { success } = await env.LIMITER.limit({ key: request.headers.get("cf-connecting-ip") || "unknown" });
      if (!success) return json({ error: "too many reports, try again in a minute" }, 429);
    }
    const text = await request.text();
    if (text.length > MAX_BYTES) return json({ error: "too big" }, 413);
    let report;
    try {
      report = JSON.parse(text);
    } catch {
      return json({ error: "not JSON" }, 400);
    }
    const why = problem(report);
    if (why) return json({ error: why }, 400);

    const issues = `https://api.github.com/repos/${env.REPORTS_REPO}/issues`;
    const headers = githubHeaders(env);
    const issue = issueFor(report);
    const response = await fetch(issues, {
      method: "POST",
      headers,
      body: JSON.stringify({ title: issue.title, body: issue.body, labels: issue.labels }),
    });
    if (!response.ok) return json({ error: "the report could not be filed" }, 502);
    const { number } = await response.json();
    // The rest of a long log; the report is filed already, so a comment that fails doesn't fail it.
    for (const body of issue.comments) {
      await fetch(`${issues}/${number}/comments`, { method: "POST", headers, body: JSON.stringify({ body }) }).catch(() => null);
    }
    return json({ number });
  },
};
