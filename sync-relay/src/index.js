// Dayi Player's sync server: keeps one encrypted setup for each group of paired devices, backups for 6 hours and one-time links for 10 minutes.
//
// A box is named by a 64-digit id and opened by a second secret; the app derives both, and the key the setup is
// encrypted with, from the pairing code, which never comes here. What is kept is therefore unreadable here: ciphertext,
// a version number and a hash of the secret. What a setup holds is listed in ../PRIVACY.md.
//
//   GET    /v1/box/<id>   the ciphertext, its version as ETag; 304 when If-None-Match has it, 404 when there is none
//   PUT    /v1/box/<id>   replaces version If-Match (or makes the box: If-None-Match: *); 412 when it isn't that any more
//   DELETE /v1/box/<id>   forgets everything
//
//   The same three under /v1/backup/<id>, for a backup: written once (If-None-Match: *), deleted after 6 hours.
//
//   And under /v1/link/<id>, for the one-time code that adds a device: up to 4 KB, written once, handed out once (GET
//   deletes it) and deleted after 10 minutes. It holds the pairing code, encrypted with a key made from the one-time code.
//
//   503 is "later" (a daily limit, see meter.js, or Cloudflare's own), 507 "full"; the app tries again by itself.
//
//   GET    /status        200 when all is well, 503 when it fills up or turned setups away since yesterday; no numbers
//   GET    /pair          the page behind sync's QR code; the code is after the #, which browsers don't send
//   GET    /restore       the same for a backup's QR code
//
// Bindings (wrangler.toml): BOXES and METER (Durable Objects), LIMITER and NEW_LIMITER (rate limits, optional).

import { Box, json } from "./box.js";
import { Meter, meter } from "./meter.js";

export { Box, Meter };

/** The page behind a QR code: shows the code after the # and opens the app with it. */
const page = ({ title, length, tr, en, link }) => `<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="robots" content="noindex"><title>Dayi Player · ${title}</title>
<style>body{font:17px/1.5 system-ui,sans-serif;background:#0b0f14;color:#e8edf2;margin:0;padding:32px 20px;text-align:center}
main{max-width:420px;margin:auto}code{display:block;font-size:24px;letter-spacing:2px;margin:24px 0;color:#4dd0e1;user-select:all}
a{display:block;background:#4dd0e1;color:#04222a;padding:14px;border-radius:12px;text-decoration:none;font-weight:600}</style></head>
<body><main><h1>Dayi Player</h1><p id="t"></p><code id="c"></code><a id="o"></a></main>
<script>
const tr=navigator.language.startsWith("tr");
const code=decodeURIComponent(location.hash.slice(1)).toUpperCase().replace(/[^0-9A-Z]/g,"").slice(0,${length});
document.getElementById("t").textContent=tr?"${tr}":"${en}";
document.getElementById("c").textContent=(code.match(${length === 16 ? "code.length===10?/.{5}/g:/.{4}/g" : "/.{4}/g"})||[]).join(" ");
const o=document.getElementById("o");o.textContent=tr?"Dayi Player'da aç":"Open in Dayi Player";
o.href=${link}+code;
</script></body></html>`;

const PAGES = {
  // A pairing code (16) or the one-time code that adds a device (10).
  "/pair": page({
    title: "Sync", length: 16, link: '"dayiplayer://sync?server="+encodeURIComponent(location.origin)+"&code="',
    tr: "Bu telefonu eşitlemek için uygulamada aç ya da kodu Ayarlar → Eşitleme bölümüne yaz.",
    en: "To sync this phone, open it in the app, or type the code in Settings → Sync.",
  }),
  "/restore": page({
    title: "Backup", length: 12, link: '"dayiplayer://backup?code="',
    tr: "Yedeği bu telefona yüklemek için uygulamada aç. Başka bir cihazda Ayarlar → Yedekleme → Kodla geri yükle bölümüne bu kodu yaz.",
    en: "To restore the backup on this phone, open it in the app. On another device, type this code in Settings → Backup → Restore with a code.",
  }),
};

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method === "GET" && Object.hasOwn(PAGES, url.pathname)) {
      return new Response(PAGES[url.pathname], {
        headers: {
          "content-type": "text/html; charset=utf-8",
          "content-security-policy": "default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; frame-ancestors 'none'",
          "referrer-policy": "no-referrer",
        },
      });
    }
    if (request.method === "GET" && url.pathname === "/status") {
      if (env.LIMITER && !(await env.LIMITER.limit({ key: request.headers.get("cf-connecting-ip") || "unknown" })).success) return json({ error: "too many requests" }, 429);
      const days = [0, 1].map((ago) => new Date(Date.now() - ago * 86_400_000).toISOString().slice(0, 10));
      const usage = await Promise.all(days.map((day) => meter(env, { op: "usage", day }))).catch(() => [{ attention: true }]);
      const ok = !usage.some((u) => u.attention);
      return json({ ok }, ok ? 200 : 503);
    }
    const [, kind, id] = /^\/v1\/(box|backup|link)\/([0-9a-f]{64})$/.exec(url.pathname) ?? [];
    if (!id || !["GET", "PUT", "DELETE"].includes(request.method)) return json({ error: "not found" }, 404);
    if (!/^Bearer [0-9a-f]{64}$/.test(request.headers.get("authorization") || "")) return json({ error: "no code" }, 401);
    const key = request.headers.get("cf-connecting-ip") || "unknown";
    // New boxes are few; a stranger filling the storage with them is stopped sooner.
    const limiter = request.method === "PUT" && !request.headers.get("if-match") ? env.NEW_LIMITER : env.LIMITER;
    if (limiter && !(await limiter.limit({ key })).success) return json({ error: "too many requests" }, 429);
    try {
      return await env.BOXES.get(env.BOXES.idFromName(kind === "box" ? id : `${kind}:${id}`)).fetch(request);
    } catch (e) {
      // Cloudflare's daily limit or its storage is used up: the setup is still there.
      console.error(e);
      return json({ error: "later" }, 503);
    }
  },
};
