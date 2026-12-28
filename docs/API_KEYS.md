# API keys for Movies & Series (optional)

Movies & Series work without any keys: Dayı Player shows what your provider sends (posters, descriptions,
backdrops, trailers, episodes). With your own **free** keys, it adds more:

| Service | What it adds | Free limit |
|---|---|---|
| **TMDB** (themoviedb.org) | Descriptions and pictures when the provider has none, the cast with photos and their pages, **Top 10 today**, **Because you watched…** | Generous for personal use |
| **OMDb** (omdbapi.com) | **IMDb** ratings and **Rotten Tomatoes** scores on a title's page (needs TMDB too) | 1,000 lookups a day |
| **OpenSubtitles** (opensubtitles.com) | **Subtitles → Search online…** in films and series | A few downloads a day |
| **Trakt** (trakt.tv) and **Simkl** (simkl.com) | What you watch is marked watched there, what you watched elsewhere is ticked here, and your watchlist shows in Movies & Series | Free |

Each person uses their own keys, so nobody runs into someone else's limits. Simkl and OpenSubtitles are the
exceptions: Dayı Player is registered there, so you only need your account.

## Where to enter them

*Settings → API keys*. Type each key once, or use **Easier with your phone** on the same page: scan the QR code
with your phone, paste the keys there and send them. Then press **Save and check**: each key shows
*Key works*, *Key not accepted* or *No key*.

## Getting the keys

Use a phone or a computer for the websites.

### TMDB
1. Create a free account on [themoviedb.org](https://www.themoviedb.org/signup).
2. In your account settings, open **API** and ask for an API key (personal use). Any short description is fine.
3. Copy the **API Key** (the short one, *not* the long "Read Access Token") into *TMDB*.

### OMDb
1. Open [omdbapi.com/apikey.aspx](https://www.omdbapi.com/apikey.aspx), choose **FREE** (1,000 lookups a day)
   and enter your email.
2. Open the link in the email to turn the key on, then copy the key into *OMDb*.

### OpenSubtitles
The released app has its own OpenSubtitles key, so you only need an account.

1. Create a free account on [opensubtitles.com](https://www.opensubtitles.com/).
2. In **Settings → Viewing → Subtitles**, enter the account's **username** (not the email address) and **password**,
   then press **Test**. Downloads then count on your account; without signing in there are only a few a day.
3. Play a film or an episode, open **Subtitles** and choose **Search online…**.

The password stays on the device: it is not in backups or device sync. The player says when today's downloads are
used up.

A copy you build yourself has no key: add a consumer on
[opensubtitles.com/consumers](https://www.opensubtitles.com/consumers) and enter its **API key** on the same page
(or set `OPENSUBTITLES_API_KEY` when building).

### Trakt and Simkl
**Simkl** needs only a free account. **Trakt** also needs a **client ID** of your own for now (not the client secret).

1. **Trakt**: create a free account, open [developer.trakt.tv/apps](https://developer.trakt.tv/apps) (it asks you to
   connect a GitHub account once), create an app and copy its **Client ID**.
2. **Simkl**: create a free account on [simkl.com](https://simkl.com/).
3. In the app: *Settings → API keys → Trakt and Simkl*, press **Connect Trakt** (and enter the Client ID) or
   **Connect Simkl**. Then open the address shown on your phone or computer and enter the code.

To use a Simkl client ID of your own instead, create an app of the type **TV, devices & command line** at
[simkl.com/settings/developer/new](https://simkl.com/settings/developer/new/) and enter its Client ID under
**Use my own Simkl client ID**.

You can use one of them or both. Dayı Player uses Trakt but isn't endorsed or certified by Trakt.

## Privacy

To look titles up, Dayı Player sends their names (and the IMDb id of the title you open) to these services, with your
key. Your playlist, provider logins and viewing history stay on the TV. Without a key, Dayı Player sends nothing to
that service. (Trakt and Simkl are the exception: they get what you watch, once you connect your account. See
[PRIVACY.md](../PRIVACY.md).) Answers are kept on the TV for a while, so the same title isn't looked up again and again.

This product uses the TMDB API but is not endorsed or certified by TMDB.

## Sync with Google Drive (optional)

**Settings → Sync → Way to sync: Your Google Drive** keeps your setup (playlists, favourites, groups, watch progress,
settings) in a **hidden app folder in your own Google Drive**: the app can see only that folder, not your files, and
nothing goes to a server of ours. Like the keys above, it needs a free key from your own Google account, made once:

1. Open [console.cloud.google.com](https://console.cloud.google.com/) and create a project (any name, e.g. "My TV").
2. **APIs & Services → Library**: find **Google Drive API** and press **Enable**.
3. **APIs & Services → OAuth consent screen** (Google Auth Platform): app name of your choice, your email, audience
   **External**. Under **Data access** add the scope `.../auth/drive.appdata` ("See, create and delete its own
   configuration data in your Google Drive"), and `.../auth/drive.file` too: where Google refuses the first one for
   TV sign-in, the app keeps the setup in a "Dayi Player" folder it makes, and still sees no other files. Then **Publish app** ("In production"): these scopes need no review by
   Google. (Left in "Testing", add your Google account as a test user; Google then signs you out every 7 days.)
4. **APIs & Services → Credentials → Create credentials → OAuth client ID**, type **TVs and Limited Input devices**.
   Copy the **Client ID** and the **Client secret**.
5. In the app: **Settings → Sync → Your Google Drive**, enter both, press **Sign in with Google**. On your phone or
   computer open the address shown (google.com/device) and type the code from the TV. Do the same on each device
   (the same key works on all of them).

Other ways that need no key: **Encrypted, with a code** (make a code on one device, enter it on the others),
**Same Wi-Fi** (open Settings → Sync on both devices and enter the code the other one
shows), **WebDAV** (Nextcloud, a NAS) and **a folder** that Syncthing, Dropbox or OneDrive keeps the same.
