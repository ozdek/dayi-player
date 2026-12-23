# Dayı Player report relay

Receives the reports viewers choose to send from Dayı Player (**Settings → About → Send a report to the developer**, or
after a crash) and files each one as an issue in the developer's **private** reports repository. It stores nothing
itself. What a report holds: [../PRIVACY.md](../PRIVACY.md).

- `src/index.js`: the whole relay (checks a report, at most 5 a minute from one address, files it on GitHub).
- The daily count: `POST /ping` stores a daily hash of the install's random number in Workers KV (binding `STATS`,
  kept 3 days); a cron at 00:10 UTC files yesterday's total and per-version counts as one issue labelled `daily` in the
  reports repository. Create the label `daily` there too (Issues → Labels). Wrangler 4 creates the KV namespace on the
  first deploy; if it doesn't, run `npx wrangler kv namespace create STATS` and put the id in `wrangler.toml`.
- The sync server: the daily issue also says how full [../sync-relay](../sync-relay/README.md) is, and an issue labelled
  `problem` is filed when it needs a look. Deploy the sync server first, or remove `[[services]]` from `wrangler.toml`.
- `test/index.test.mjs`: `npm test` (Node 20+, no dependencies).

## Setting it up (once), with GitHub Actions

1. Create the private repository `ozdek/dayi-player-reports` (empty is fine). In it, create the labels `report`,
   `crash` and `problem` (Issues → Labels), so filing never fails on a missing label.
2. Create a fine-grained GitHub token (Settings → Developer settings → Fine-grained tokens): repository access *only*
   `dayi-player-reports`, permission **Issues: Read and write**, nothing else.
3. Cloudflare (free account): create an API token from the "Edit Cloudflare Workers" template, and note your Account ID
   (Workers & Pages overview).
4. In this repository, Settings → Secrets and variables → Actions, add: `CLOUDFLARE_API_TOKEN`, `CLOUDFLARE_ACCOUNT_ID`,
   `REPORTS_GITHUB_TOKEN` (the token from step 2).
5. Actions → **Deploy report relay** → Run workflow. The log prints the Worker address
   (`https://dayiplayer-reports.<your-subdomain>.workers.dev`). If it differs from `Reports.RELAY`
   (`app/src/main/java/app/dayiplayer/data/Reports.kt`), change the constant and release a new app version.

## Setting it up by hand (once)

1. A private repository for the reports, e.g. `ozdek/dayi-player-reports` (set in `wrangler.toml` as `REPORTS_REPO`).
   GitHub emails you about each new issue there.
2. A fine-grained GitHub token: **Settings → Developer settings → Fine-grained tokens**, repository access *only*
   `dayiplayer-reports`, permission **Issues: Read and write**, nothing else.
3. A free Cloudflare account, then from this folder:

   ```sh
   npx wrangler login
   npx wrangler secret put GITHUB_TOKEN     # paste the token when asked; it is never in a file
   npx wrangler deploy
   ```

4. Put the address `wrangler deploy` prints (`https://dayiplayer-reports.<your-subdomain>.workers.dev`) in
   `Reports.RELAY` (`app/src/main/java/app/dayiplayer/data/Reports.kt`). The app shows "Send a report to the developer"
   only when it is set.

To stop reports, run `npx wrangler delete` or revoke the token.
