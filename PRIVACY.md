# Privacy

Dayı Player has no accounts and no ads, and does not follow what you watch. Your playlists, logins and settings stay on your device. The one thing it counts is how many installs are in use each day (see below).

Dayı Player only connects to the servers you add (your playlists and TV guides, a network folder for recordings), to GitHub to check for updates, and to the
services you turn on yourself (film details, subtitles, skip intro times, sports scores, an AI assistant, Trakt or Simkl, sync between devices).

## Daily user count

To know how many people use Dayı Player, it counts installs once a day. **Count me in the daily user number**
(Settings → About) is **on by default**, in every build, and you can turn it off at any time. A short notice shows the
first time.

The only purpose is to see how many people use Dayı Player each day, so the project can decide whether to go on. It is
not for following anyone: nothing is collected beyond the random number, the version and the day, and nothing else will
be added to the ping (no location, device model, channels or content).

While it is on, Dayı Player sends at most one ping a day to the report relay, holding only a random number made on your
device when you first used it (not your device ID, account or advertising ID) and the Dayı Player version. The relay
keeps, for three days, only a daily hash of that number, which cannot be traced back to you or your device, and does
not keep the address the ping came from (Cloudflare Workers sees it, like any web server). Once a day the relay files
the totals (how many installs, and how many per version) as one issue in the developer's private reports repository.
Nothing about what you watch, your playlists or your device is sent. Reinstalling makes a new random number.

## Sync between devices

Sync is off until you turn it on in **Settings → Sync**. With **Same Wi-Fi**, **Your Google Drive**, **WebDAV** or **A
folder**, nothing goes to a server of ours.

With **Encrypted, with a code**, your setup (playlists with their logins, favourites, groups, hidden channels, what you
watched and how far, and settings) goes to Dayı Player's sync server, or to your own if you enter its address. It is
encrypted on your device first, with a key made from the 16-character code. The code itself is never sent, so nobody
running the server can read the setup, or give it back to you if you lose the code. Anyone who has the code can read and
change the setup, so share it like a password.

To add a device, the app can make a 10-character **one-time code** instead. The 16-character code then waits on the server
for at most 10 minutes, encrypted with a key made from the one-time code, and is deleted as soon as one device fetches it.
The one-time code itself is never sent.

Your devices show each other in a list: the device's name (or the name you gave it), a random number the app made for it, the app's version, and when it last synced.
The list is part of the encrypted setup, so the server can't read it. Removing a device there makes the app on it (0.9.83
or newer) stop syncing; it keeps what it already has, and somebody who wrote down the 16-character code could still use it. For a
lost device or a code that got out, **Change the code** moves the setup to a new code and deletes the old one.

The server keeps the encrypted setup, its version number, a hash of a second secret made from the code, and when it
was last opened (at most once a day). It keeps no names, accounts, device details or addresses; it runs on Cloudflare Workers, which sees the
address a request comes from, like any web server. To keep strangers from filling it, it counts how many new setups came
from each address in a day, under a scrambled form of the address; that and its key are thrown away the next day. A setup
none of its devices has synced for 180 days is deleted by itself; the devices keep theirs.
**Settings → Sync → Delete from the server** deletes it at once. The server's code is public in this repository
([sync-relay/](sync-relay/src/index.js)).

**Set up your own server** sends the Cloudflare API token you paste to Cloudflare only, uses it to put the server in your
account, and doesn't keep it.

## Cloud backup

Nothing is sent until you press **Settings → Backup → Back up to the cloud**. Your backup (the same things as a backup file:
playlists with their logins, favourites, groups, hidden channels, what you watched and how far, and settings) then goes to
Dayı Player's own server, also if you sync through a server of yours. It is encrypted on your device first, with a key made
from the 12-character code you get, which is never sent, so nobody running the server can read it. Anyone who has the code
can restore the backup while it is there, so share it like a password.

The server deletes the backup 6 hours after you made it, whether it was used or not; **Delete from the server** does so at
once. Until then it keeps the encrypted backup, a hash of a second secret made from the code, and the times it was made and
ends. New backups are counted per address in the same way as new synced setups, above.

## Sports scores

**Settings → Sports → Scores and fixtures from the internet** is off until you turn it on. While it is on, Dayı Player
asks ESPN's public site (site.api.espn.com) for the scoreboards of the leagues you picked and, when you open them, a
league's table, your followed teams' seasons and a game's details; team badges come from ESPN's image server
(a.espncdn.com). ESPN sees your IP address, the app and Android versions, and which leagues, teams, games and days are
asked for. Nothing about your channels, playlists or what you watch is sent; matching a game to your channels happens on
the device.

ESPN has no MotoGP, Formula 2 or Formula 3. If you picked one of them, or MotoGP is on because you never picked leagues,
its calendar is a public file of the f1calendar.com project on GitHub (raw.githubusercontent.com). GitHub sees your IP
address and which series and year is asked for.

Today's scoreboard is also asked for when the player's options or multi-view look for the game on a channel ("This
game", "Live now") and when a game's reminder looks for the best channel. Two settings, both off until you turn them on,
ask for the leagues your followed teams play in without Sports being open:

- **Record my teams' games**: when Dayı Player opens, every hour while it is open, and at each background guide update.
- **Sports alerts when Dayı Player is closed**: every 15 minutes in the background.

## Radio album covers

When a radio station sends the song it plays, only that "Artist - Song" text is sent to Apple's iTunes Search service to find the cover; Apple can see your IP address. The station and your identity are not sent. **Settings → Album covers** turns it off.

## AI assistant ("Ask Dayi Player")

The assistant is off until you choose an AI service in **Settings → AI assistant** and add your own key for it (Claude,
ChatGPT, Gemini, Grok, DeepSeek, Qwen, Kimi, GLM, MiniMax, Mistral, Groq, OpenRouter, Ollama on your own computer, or
another service you name). Dayı Player has no AI service of its own and never sees your questions.

When you ask something, Dayı Player sends it straight from your device to the service you chose, with:

- your question, the time, the screen you're on and the name of the channel playing;
- the names of the channels, groups, programmes, films, series, games, playlists and settings Dayı Player looks up to answer
  it, and for "when does my subscription end?" the account's expiry date and connections in use;
- for "why isn't this playing?", what the player is doing and its recent log lines, with servers and addresses taken out.

With **Translate subtitles with AI** on (off until you turn it on), the subtitle lines on screen go to that service to be
translated. With **Live subtitles from the sound** on (a test, off until you turn it on), the sound of the channel you're
watching goes to the service's speech-to-text in short pieces while it plays. The conversation is kept on this device so it
can carry on after a restart; **New conversation** deletes it.

It never sends your logins, passwords, playlist or guide links, or the PIN. That service's own privacy policy applies to
what it receives, and its charges go to your account with it. Your key stays on this device: it isn't in backups or in
sync between devices. **Report this answer** sends the question and the answer to the developer as a report (see below).

## Trakt and Simkl

Nothing goes to Trakt or Simkl until you connect your own account in **Settings → API keys → Trakt and Simkl** (you
enter a code on their website; Dayı Player never sees your password). Once connected, Dayı Player sends that service,
straight from your device:

- the title, year and, with a TMDB key, the TMDB and IMDb ids of the films and series episodes (season and number) you
  play in the film player, with how far you got when you start, pause and stop them; live TV and recordings aren't sent;
- the films, episodes, seasons and series you choose **Mark watched** or **Mark unwatched** for.

It reads back your watchlist and the films and episodes you watched, once a day and when you open Movies & Series, to
show them in Dayı Player; that copy stays on this device. Your playlists, logins and links are never sent. The sign-in
(tokens) and any client ID you entered stay on this device: they aren't in backups or in sync between devices, and the
log never shows them. **Disconnect** ends the sign-in at the service where it allows that and deletes the copy on this
device. That service's own privacy policy applies to what it receives.

## Skip intro times (IntroDB)

With **Settings → Viewing → Rewind, films and series → Skip intro times from IntroDB** on (off until you turn it on), Dayı Player asks IntroDB
(introdb.app) for an episode's intro, recap and credits times when it plays. It sends the series' IMDb id (looked up on
TMDB with your own key), the season and the episode number, nothing else. Answers are kept on the device for a few days.
Like any web server, IntroDB sees the address the request comes from.

## Reports to the developer

To help fix bugs, you can send a report from **Settings → About → Send a report to the developer**, or after Dayı Player
closed unexpectedly. **Send crash and problem reports automatically** is **on by default** (since 0.9.19; installs from
before that had it turned on once by the update). Turn it off in **Settings → About** at any time and nothing is sent
unless you choose to send a report yourself.

While it is on, Dayı Player sends a report by itself when it closed unexpectedly, and when it notices a problem that is
its own to fix, such as a stream it can't decode or a broken search index, at most one such problem report a day. Problems on the provider's side (a
channel that is down, an account that is busy) are not sent.

A report holds:

- what you typed in the "What happened?" box, and the email or name you gave under "How can I reach you?" (only if you
  filled it in, so the developer can answer you);
- the Dayı Player version, the Android version and the device's maker and model;
- Dayı Player's own recent events: which channel or programme played, the archive links it tried (file names and times
  only), the answers servers gave (such as "HTTP 403"), playlist and guide updates, and errors;
- the end of the system log for Dayı Player's process;
- if Dayı Player crashed, the error that closed it.

Before anything leaves your device, logins and passwords are taken out, links are cut down to their server name (or,
for archive links, to their file name and times), and `password=`, `token=`, `key=` and `mac=` values are masked.

Reports go through a small relay whose code is public in this repository
([report-relay/](report-relay/src/index.js)). It files each report in the developer's private reports repository on
GitHub, where only the developer can read it, and keeps nothing itself. The relay runs on Cloudflare Workers, which
sees the address the report comes from, like any web server.

**Send logs** (Settings → About) works without the relay: it opens Android's share sheet, and you choose where the log
goes.

To have a report deleted, open an issue or write to the developer with its report number.
