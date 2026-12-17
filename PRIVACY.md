# Privacy

Dayı Player has no accounts and no ads, and does not follow what you watch. Your playlists, logins and settings stay on your device. The one thing it counts is how many installs are in use each day (see below).

Dayı Player only connects to the servers you add (your playlists and TV guides), to GitHub to check for updates, and to the
services you turn on yourself (film details, subtitles, sports scores).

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

## Radio album covers

When a radio station sends the song it plays, only that "Artist - Song" text is sent to Apple's iTunes Search service to find the cover; Apple can see your IP address. The station and your identity are not sent. **Settings → Album covers** turns it off.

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
