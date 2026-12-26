# Dayı Player sync server

Keeps one encrypted setup for each group of paired devices (**Settings → Sync → Encrypted, with a code**). It runs on
Cloudflare Workers with one small Durable Object per group; the free plan is enough. It can't read what it keeps: the
app encrypts the setup with a key made from the pairing code, and the code never comes here. What is kept and for how
long: [../PRIVACY.md](../PRIVACY.md).

It also keeps **cloud backups** (**Settings → Backup → Cloud backup**) for 6 hours, encrypted the same way under a code of
their own. The app always sends those to Dayı Player's own server.

And it hands over **one-time codes** (**Settings → Sync → Add a device**): the group's own code, encrypted under the
one-time code, for at most 10 minutes and to one device. An own server set up before version 0.9.83 doesn't know them:
set it up again (below); what is on it stays.

- `src/index.js`: the addresses it answers, the rate limits, and `/pair` and `/restore`, the pages behind the QR codes.
- `src/box.js`: one group's setup: its version, the hash of its secret, and deletion after 180 days without use; or one backup,
  written once and deleted after 6 hours; or what a one-time code opens, at most 4 KB, deleted when it is read or after 10 minutes.
- `src/meter.js`: what all setups hold together, and the limits: 4.5 GB in all (of the free plan's 5), 500 MB and 500 new
  setups a day, 20 of them from one address. When one is reached, setups that are there still sync, as long as they don't
  grow. Backups count too, and give their room back when they are deleted.
- `src/main.js`: what is deployed; adds the numbers for the report relay's daily issue, which the internet can't ask for.
- `test/index.test.mjs`: `npm test` (Node 20+, no dependencies).

## Running your own

It is free, and you need a [Cloudflare](https://dash.cloudflare.com/sign-up) account whose email address is confirmed.
There are three ways; each ends with an address like `https://my-dayiplayer-sync.<your-subdomain>.workers.dev`.

**From the app.** **Settings → Sync → Encrypted, with a code → Set up your own server**. Scan the QR code, sign in to
Cloudflare, create the API token (it is filled in: *Workers Scripts: Edit* and *Account Settings: Read*) and paste it in
the app; on a TV, with the phone button beside the field. The app sends it only to Cloudflare and doesn't keep it. Delete
it in Cloudflare afterwards. Doing this again later updates the server and keeps what is on it. From the phone's page to
the TV the token goes over your own Wi-Fi unencrypted, so do it at home.

**With a button.** You also need a GitHub or GitLab account, as Cloudflare puts a copy of these files there.

[![Deploy to Cloudflare](https://deploy.workers.cloudflare.com/button)](https://deploy.workers.cloudflare.com/?url=https://github.com/ozdek/dayi-player/tree/main/sync-relay)

**From a terminal**, with Node 20 or newer, in this folder:

```sh
npx wrangler@4 login
npx wrangler@4 deploy
```

Then, in **Settings → Sync → Encrypted, with a code**, enter the address under **Your own server** (the first way does it
for you) and press **Make a code**. On the other devices enter the same address and the code; the QR code holds both.
Anyone who knows the address can keep a setup there. To remove the server and everything on it, delete it in Cloudflare
under **Workers & Pages**.

### Türkçe: kendi sunucunuzu kurmak

Ücretsizdir. E-posta adresi onaylanmış bir [Cloudflare](https://dash.cloudflare.com/sign-up) hesabı gerekir.

**Uygulamadan:**

1. **Ayarlar → Eşitleme → Şifreli, kodla → Kendi sunucunuzu kurun** satırını açın.
2. QR kodu telefonla tarayın ve Cloudflare'e girin. İzinler dolu gelir; anahtarı (API token) oluşturup kopyalayın.
3. Anahtarı uygulamaya yapıştırın. TV'de alanın yanındaki telefon düğmesiyle telefondan gönderebilirsiniz.
4. Sunucunuz kurulunca **Kod oluştur**'a basın, sonra anahtarı Cloudflare'den silin. Uygulama anahtarı saklamaz.

**Düğmeyle:** Yukarıdaki **Deploy to Cloudflare** düğmesine basın. Bunun için bir GitHub ya da GitLab hesabı da gerekir.
Kurulum bitince verilen adresi uygulamada **Kendi sunucunuz** alanına yazın ve **Kod oluştur**'a basın.

`GET /status` answers 503 when it is half full, or turned setups away since yesterday; point any uptime checker at it.

## Dayı Player's own server

`.github/workflows/deploy-sync.yml` deploys it when something here changes on `main`, with the same two repository
secrets as the report relay (`CLOUDFLARE_API_TOKEN`, `CLOUDFLARE_ACCOUNT_ID`). The log prints the address. If it differs
from `CloudStore.SERVER` (`app/src/main/java/app/dayiplayer/data/backup/CloudSync.kt`), change that constant before the
app is released.

`.github/workflows/sync-status.yml` asks `/status` once a day and fails when it needs a look, so GitHub notifies whoever set
the schedule up. **Run workflow** with *Fail on purpose* shows whether that notification arrives.
