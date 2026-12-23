# Dayı Player sync server

Keeps one encrypted setup for each group of paired devices (**Settings → Sync → Encrypted, with a code**). It runs on
Cloudflare Workers with one small Durable Object per group; the free plan is enough. It can't read what it keeps: the
app encrypts the setup with a key made from the pairing code, and the code never comes here. What is kept and for how
long: [../PRIVACY.md](../PRIVACY.md).

It also keeps **cloud backups** (**Settings → Backup → Cloud backup**) for 6 hours, encrypted the same way under a code of
their own. The app always sends those to Dayı Player's own server.

- `src/index.js`: the addresses it answers, the rate limits, and `/pair` and `/restore`, the pages behind the QR codes.
- `src/box.js`: one group's setup: its version, the hash of its secret, and deletion after 180 days without use; or one backup,
  written once and deleted after 6 hours.
- `src/meter.js`: what all setups hold together, and the limits: 4.5 GB in all (of the free plan's 5), 500 MB and 500 new
  setups a day, 20 of them from one address. When one is reached, setups that are there still sync, as long as they don't
  grow. Backups count too, and give their room back when they are deleted.
- `src/main.js`: what is deployed; adds the numbers for the report relay's daily issue, which the internet can't ask for.
- `test/index.test.mjs`: `npm test` (Node 20+, no dependencies).

## Running your own

You need a free [Cloudflare](https://dash.cloudflare.com/sign-up) account and Node 20 or newer. From this folder:

```sh
npx wrangler@4 login
npx wrangler@4 deploy
```

The last command prints the address, `https://dayiplayer-sync.<your-subdomain>.workers.dev`. In the app, open
**Settings → Sync**, choose **Encrypted, with a code**, enter the address under **Your own server** and press **Make a
code**. On the other devices enter the same address and the code; the QR code holds both.
Anyone who knows the address can keep a setup there. `npx wrangler@4 delete` removes the server and everything on it.

`GET /status` answers 503 when it is half full, or turned setups away since yesterday; point any uptime checker at it.

## Dayı Player's own server

`.github/workflows/deploy-sync.yml` deploys it when something here changes on `main`, with the same two repository
secrets as the report relay (`CLOUDFLARE_API_TOKEN`, `CLOUDFLARE_ACCOUNT_ID`). The log prints the address. If it differs
from `CloudStore.SERVER` (`app/src/main/java/app/dayiplayer/data/backup/CloudSync.kt`), change that constant before the
app is released.

`.github/workflows/sync-status.yml` asks `/status` once a day and fails when it needs a look, so GitHub notifies whoever set
the schedule up. **Run workflow** with *Fail on purpose* shows whether that notification arrives.
