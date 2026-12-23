# Changelog

All notable changes to Dayı Player. Versions follow `versionName` in `app/build.gradle.kts`.

## 0.9.77 — 2026-12-23

### New
- **Your own background in every theme** (Settings → Background and transparency): a colour (plain, a gradient, or with coloured lights), your own photo, or one of four landscapes that come with the app. Send the photo or any colour from your phone: scan the QR code on the TV, choose it and send it; the phone makes it smaller first. Photos on the device or a USB drive work too. It stays on the device: backups and sync leave it out.
- **Darkness, blur and position of the photo**: by itself the photo is darkened just as much as the texts need to stay readable, or you set it yourself. The blur is worked out once, so slow boxes don't draw it again and again.
- **Transparency of cards** on the pages, also in the glass themes without a background of your own. "Panel transparency" (the lists over the video) moved to the same page.
- **Second line for long group names** (Settings → Logos and names → Two-line group names), beside the one channels already had. Each is set on its own.

### Changed
- **Long channel and group names scroll** while their row is selected, instead of ending in "…". This is the default for both; the two-line settings turn it off, and so does turning animations off.

## 0.9.76 — 2026-12-23

### New
- **A home page for live TV** (Home, above TV in the side menu; a tab on phones): your favourites and the channels you watched last with what is on now, live sports, what starts soon and tonight on those channels, and films to go on with. OK plays the channel, or offers a reminder or a recording for what hasn't started. Settings → Language and start-up: open the app on it (off by default), or take it out of the menus. An idea from imd-tv.
- **Record by keyword** (Recordings → Record by keyword): type a team, a show or a name, see what it finds in the next two days, and every programme with those words in its title is recorded, on any channel in your TV guide. The same programme on several channels is recorded once, and never more at a time than your provider's connections allow. An idea from imd-tv.
- **A channel's HD, FHD and 4K copies as one channel** (Settings → Channels and favorites), off by default: one row per channel within its group, which plays the best copy; the others stay one step away under Sources, and take over when the best one doesn't play. An idea from imd-tv.
- **Set up your own sync server from the app** (Settings → Sync → Encrypted, with a code): paste a Cloudflare API token and the app puts a free server in your account. The token isn't kept. Not yet tried with a real Cloudflare account. There is also a "Deploy to Cloudflare" button in the [guide](sync-relay/README.md), now in Turkish too.
- **Cloud backup for 6 hours** (Settings → Backup → Back up to the cloud): one press keeps a backup on our server and shows a code and a QR code. Enter the code on another device (Settings → Backup → Restore with a code, or on the first screen of a new one), or scan the QR code with a phone, and it gets your playlists, favourites and settings. The backup is encrypted on your device first, so the server can't read it, and is deleted after 6 hours, or sooner with "Delete from the server" ([PRIVACY.md](PRIVACY.md)).

### Fixed
- **"Your own server" in Settings → Sync no longer shows our server's address** as its example.
- **On a TV's first screen, "Sync from another device" and "Set up later" were cut off**: the buttons now wrap onto more lines.

### Changed
- **Liquid glass is now the default theme**, for new installs and, once, for everyone still on the old default (Dark). A theme you picked stays, and so does an accent colour. Dark picked before 0.9.73 looks the same as the old default, so it changes too: Settings → Appearance → Theme brings it back, and it then stays.
- **Movies and Series each have their own entry in the side menu**, their own page and their own card in the player's options, on TVs and tablets (phones already had it). Settings → Menus and groups → **Movies and series in one entry** puts them back together, with a tab for each. One with nothing in it is left out of the menu.

## 0.9.75 — 2026-12-23

### New
- **Settings by category**: five columns of cards (Appearance, Viewing, Content, Personal, System) on the first screen, each card with a few words on what is inside. A card opens a short page of its own instead of one long list; the pages beside it are one press away at the top, and what the focused row does shows beside the list. Phones show the cards as tiles, two a row. Every setting is still there, some under a new name: "Playback" is now Player, Audio, Subtitles, "Rewind, films and series" and Advanced.
- **Search in Settings**: type a few letters of a setting's name to see it with its value, and open it with OK.
- **Sync all your devices with one code** (Settings → Sync → Encrypted, with a code). Make a code on the first device and enter it on the others, or scan its QR code with a phone; a new device can do it from the first screen. Changes go out about 20 seconds after you make them, when the app opens and when you leave it. Everything is encrypted on your device first, so the server can't read it ([PRIVACY.md](PRIVACY.md)).
- **The sync server is protected from being filled up on purpose**: new setups have a daily limit, and when it is full, devices that already sync go on. The app then says that the server is full or busy and tries again later.
- **Your own sync server**: enter its address when you make or enter the code ([how to run one](sync-relay/README.md), free on Cloudflare).

## 0.9.74 — 2026-12-23

### New
- **Liquid glass theme**: clear glass panels over bright coloured discs, which blur where a panel covers them. The blurred picture is drawn once, so no filter runs while you move.
- **Teletext looks like a text page**: bright blue blocks, a filled yellow selection with black words, yellow times, green descriptions, the page number and title on top, and what the keys do in the four colours below. The guide shows one row fewer for it.
- **Frosted glass is more like glass**: blue light behind the page, a bright edge around every card, and a white selection.

### Fixed
- **Sync between devices lost changes when two devices had changed the same list** (Settings → Sync). Every playlist, favourite, watched channel, hidden or renamed channel and setting is now compared on its own: what one device adds, hides or removes reaches the others, and what two devices changed meanwhile is kept from both. A film goes on where it was watched last.
- **Playlists added on two devices no longer take each other's place**, and a new playlist loads by itself without loading the others again.
- **Two people's favourites no longer mix** when the devices are on different profiles.
- **What you did just before leaving the app is synced**: leaving within five minutes of opening it sent nothing.
- **Decoder, player engine, buffer, sound output, refresh rate and text size stay each device's own.**
- Two devices already set up can now **combine both setups** at their first sync, instead of having to drop one.
- **Update every device you sync**: one left on an older version still overwrites the others' lists.

### Changed
- **The VLC player engine is gone, and there is one APK for everyone**, about 14 MB instead of 120 MB. Few used VLC, and in the reports that did, switching to it froze the app (reports #32, #33, #70). ExoPlayer plays every channel now; if you had chosen VLC or Automatic, nothing needs changing. Settings, playlists and favourites stay.
- **No separate Lite APK any more**: the one APK is what Lite was, and installed Lite apps update to it by themselves.
- Channels can still be opened in an installed VLC app: Settings → Playback → "Always open channels in another player".

## 0.9.73 — 2026-12-23

### New
- **Themes** (Settings → Appearance → Theme): Night blue, Forest, Burgundy, Purple and Graphite, beside Dark, Black and Blue grey, which were "Background" and look as they did. Each is shown as a small TV guide in its own colours, and OK puts the whole app in it. A theme brings its own accent unless you picked one; "Accent colour" has "Theme's colour" to go back to it.
- **Two themes with a look of their own**: **Frosted glass** has soft coloured lights behind the page and see-through cards over them, drawn once as a small picture so that slow boxes keep up; **Teletext** has black pages, blue blocks, square corners and teletext letters. Turkish letters are included; letters the font lacks, such as Arabic, show in the device's own font. Not yet tried on a real TV.

### Fixed
- **The app no longer starts in its default colours for a moment** when another background or accent is chosen.

### Changed
- **No more F-Droid and Legacy (Fire OS 5) APKs**, from this version on. The last ones stay in the 0.9.72 release.

## 0.9.72 — 2026-12-23

### Fixed
- **The app froze for about 8 seconds when the video left the screen** on Android 9 boxes with an Amlogic decoder (X3, N5MAX, GT King; reports #41, #55, #56, #57, #62, #65), and the channel then had to connect again. These decoders refuse to move their picture elsewhere, and the app waited for an answer that never came. The decoder is now closed and opened again when the picture is back. Not yet tried on such a box.
- **A channel that drops while it plays is tried again** when the provider's first answer after it isn't video: up to five times over about half a minute, instead of "This device can't play this channel" at once (reports #38, #49, #68).

## 0.9.71 — 2026-12-22

Fixes and new features from upstream Tiviate 0.9.9 to 0.9.17, fitted to Dayi Player.

### New
- **Subtitle size, position and background** (Settings → Playback): each over the TV's own caption setting, which stays the default. With ExoPlayer; VLC draws its own subtitles, and so do channels that send them as pictures (these move, but keep their size and look).
- **Hide adult films and series** (Settings → Parental control), off by default: what the provider marks for adults, and what has XXX, 18+, Adult, Yetişkin and the like in its name or group, leaves every list: groups, search, My list, Continue watching and the home screen. Providers send no age ratings, so some may still show. To keep it on, lock Settings with the PIN.
- **The channel list alone** (Settings → Appearance → Screens → "The channel's details beside the list"): with the programmes beside the list off too, only the list opens.
- **"Catch-up" in the corner while the archive plays** can be turned off (Settings → Playback).
- **Sources** names each link with its channel name and playlist, and its resolution once it has played.
- **The programme's description** in the TV guide's header also beside the smaller video preview, as far as it fits.
- **Sports and Radar open at once**: they load in the background, from the TV guide on the device.
- **Subtitles in recordings**: a channel that sends its subtitles as lists of their own (HLS) keeps them in the recording, each language. A list that doesn't load is left out; picture and sound record as before.
- **The languages of the sound tracks and subtitles** beside the channel's other details, when it has several sound tracks or any subtitles.
- **My list has a tab of its own** in Movies & Series (TV and tablets), once it has titles: its films, its series and Continue watching. Film details are kept on the device for a week, and those of films and series on My list for as long as they are on it, so their pages open at once.
- **All channels of all playlists in one group** (Settings → Appearance → Groups list), off by default, for two playlists or more.
- **Search in descriptions, cast and directors** (Settings → Appearance → Search), off by default: programme descriptions, and series' cast, director, genre and story. Films are still found by name, as providers don't list their cast.
- **Sync DVB subtitles to the picture**, a beta (Settings → Playback → Advanced), off by default: for channels whose picture subtitles come too early, in bursts. With ExoPlayer.
- **Search shows a spinner** while it is still looking, also in Movies & Series.
- **Ask Dayi Player, an AI assistant with your own key** (Settings → AI assistant), off until you choose a service: Claude, ChatGPT, Gemini, Grok, DeepSeek, Qwen, Kimi, GLM, MiniMax, Mistral, Groq, OpenRouter, Ollama on your computer, or any OpenAI-compatible service. Type or speak in your own words, on the TV or from a phone on the same Wi-Fi: play a channel, a film or something from the archive, find what's on, record or be reminded, show channels together, hide or rename channels, change settings (each change with Undo), or ask how something works and why a channel won't play. Once a service is chosen it is in the side menu, in Search and among the player's options, and a remote button can open it. It never gets your logins, playlist links or PIN, can't change the PIN, parental control or profiles, and isn't there in a kids profile. The key stays on the device, out of backups and sync (see PRIVACY.md).
- **Subtitles translated by AI** (Settings → AI assistant), off by default: the subtitles that are on, in your language as they appear. With ExoPlayer.
- **Live subtitles from the sound**, a test (Settings → AI assistant), off by default: for channels without subtitles, with a service that has speech-to-text (OpenAI, Groq). With ExoPlayer.

### Fixed
- **The Legacy build (Fire OS 5, Android 5.1) closed as soon as it was opened**: it used functions that only came with later Android versions, in the app's diary, channel logos, playlist loading, search, recording, and when leaving the app. They are replaced. Tried on an Android 5.1 emulator, not yet on a Fire TV.
- **Archive (catch-up) going back to the start after a jump or a reconnect**: an Xtream or Flussonic archive that arrives as one .ts stream can't seek. It is now opened again from the new place, and the bar keeps the right time. Archives sent as a short list that grows while it plays no longer get stuck after a jump. With ExoPlayer; libVLC seeks by its own means.
- **Archives that never played**: links that answer like live TV but start at the programme are recognised as the archive, a link that loads its list and then never plays gives way to the next kind, and more kinds of links are tried (Xtream as `.m3u8` and `timeshift.php`, `/TVOD/` on Huawei/ZTE servers).
- **Record is no longer offered while an archive plays** (it recorded the live channel). The Archive tile shows in fullscreen on phones too.
- **Stalker portals where channels didn't play**: each channel now plays its own link unless the portal asks for a new one; if the first choice fails the other is tried, and the portal is remembered while the app runs. The portal is told every 2 minutes that the box is still there, which some portals need to keep a stream going. With both engines.
- **Stalker portals' own TV guide**: a portal playlist without a guide link fills the TV guide from the portal.
- **"Another player" did nothing on Stalker channels**: the portal's real link is now handed over.
- **DVB subtitles showed nothing**: subtitles sent as pictures now show. The subtitle list follows the channel's tracks as they change, and a subtitle picked on a channel stays when another setting changes.
- **Live FLV channels without sound** whose header leaves the sound out now play with it.
- **Pluto TV channels stalling after a few minutes**: each channel starts a session of its own.
- **Rewind live TV used too much memory** and could close the app on small boxes.
- **Recordings on FAT32 drives stopped at 4 GB**: there a recording is now kept as a folder of parts that plays as one. On other drives recordings stay one file.
- **Continue watching dropped series** when the provider was slow to name the next episode; the card now stays and opens the series, and the next episode is remembered after a restart.
- **Numbers after the programme times in the TV guide** (the provider's own ids) are gone; real episode numbers still show.
- **The names editor** finds prefixes and suffixes whatever the spaces around their signs, also with "Tidier channel names" on.
- **M3U links with the provider's login in them**: the account's expiry date shows in Settings → Playlists, and the provider's own guide is used when the playlist names none.
- **Car screens**: Back opens the TV guide on screens that never turn upright, and a shaky tap opens a player tile instead of scrolling the row.
- **Left in Settings → TV guide** goes back to the sections. **Panel transparency** reaches the TV guide shown over the video.
- A channel whose sound no decoder can play now says so. Reports name a stuck live list in words and say how far each decoder got.

## 0.9.70 — 2026-12-21

### Fixed
- **VLC engine: no picture after coming back to the app**: libVLC let go of the screen when the app left it and never took it back by itself. It now does, before the channel starts again.
- **VLC engine: resolution, frame rate and sound format show again**: they were read before the stream was decoded, and libVLC kept that first, incomplete answer.

### Changed
- **VLC engine starts channels sooner**: it now gathers as much before the first picture as ExoPlayer does (1.5 s instead of 3 s with the Medium buffer). If channels pause to load under VLC, pick a larger buffer in Settings → Playback.
- **A new player engine applies to the live channel at once** when it keeps playing in Settings. Films keep the engine they started with.

## 0.9.69 — 2026-12-21

### Fixed
- **Skipped frames on boxes with an Amlogic video decoder (onn 4K Pro and similar)**: since 0.9.64, one failure of the box's hardware decoder moved every channel to the software decoder until the app was closed, and that one dropped about nine of ten frames of 1080p channels (report #59). The hardware decoder is now opened afresh instead. Only a channel up to 720p on which it fails again is played in software, and the next channel is back on hardware.
- **Fewer decoder failures and restarts on those boxes, we expect**: every channel change now opens a new hardware decoder instead of handing the running one the next channel. All ten failures in the reports so far came where the running decoder was kept, and so did most of the restarts (reports #54, #60). The fault is in the box's own driver, so this may not end every restart.
- **A picture that freezes while the sound plays** (any device) now moves only that channel to the software decoder, not all of them; after three such channels it is used for all, as before.
- A film carries on from its place when the player has to change its decoder.

## 0.9.68 — 2026-12-21

### New
- **A notice on TVs without HDR**: when an HDR channel or film starts on a TV that doesn't support HDR, a message says the colours may look wrong and suggests the channel's HD version (once per channel while the app is open; report #58, a picture that looked blue). ExoPlayer only.
- Reports now note an HDR picture and whether the screen takes HDR.

### Changed
- **Switching to another playlist over the full-screen video opens its groups** beside the first group's channels, as in the TV guide. The next / previous playlist remote buttons do the same.

## 0.9.67 — 2026-12-21

### Changed
- **Switching to another playlist in the TV guide keeps the group list open**, so the new playlist's other groups are in view right away instead of only its first group's channels.

### Fixed
- **Rewind live TV**: "Try again" on a channel that had stopped could start its rewind buffer a second time for nothing.

## 0.9.66 — 2026-12-21

### Fixed
- **Search ignores Turkish accents and case**: "teskilat" finds "Teşkilat", "kirmizi" finds "Kırmızı" (and the other way round) in Movies, Series, the guide and the group filters.

## 0.9.65 — 2026-12-21

Taken over from upstream Tiviate 0.9.7 and 0.9.8.

### Fixed
- **Out of memory on Fire TV sticks**: the player's buffer stays within a quarter of the app's memory, the live TV rewind buffer no longer runs out of memory on channels that stop marking keyframes and lets go of the channel when it is left, and a playlist whose server is gone or a guide link that always fails no longer makes every start download all the guides again.
- **Pressing "Up one folder" quickly in the file browser closed the app.**
- **On TVs, "Restore a backup" works with the remote**: the app's own folder list opens in the folder backups are saved to.
- **Updates opened a file manager on some TVs (Haier)**: the system installer is now asked by name.
- **"Match TV refresh rate"** picked 25 or 30 Hz on TVs that offer them: 25 fps now gets 50 Hz and 30 fps 60 Hz; with tunneling on, streams that don't state their frame rate are counted.
- **Audio, subtitle and quality picks** find their track by what it is, not its place in a list that may have changed; picking subtitles no longer resets the sound track.
- **Search** finds Chinese, Japanese and Korean words anywhere in a channel name.
- **Xtream**: a channel shows in every group the provider lists it in, so a new group appears after Update now; big M3U panels whose `get.php` times out load through the panel's API; guide downloads no longer stall at about 76 % over HTTP/2.
- **Recordings**: a recording cut short by Android goes on in the same file or ends with what it saved, every recording gets a file of its own, series recordings are booked by the background update too.
- **Back from another player** (VLC, MX) with "Always open channels in another player" no longer starts the channel again in the app's own player.
- **Phones**: the status bar stays hidden when turned off, held sideways the info bar stays at the bottom and the option tiles keep their labels, the "New" mark no longer breaks into one letter per line.
- A provider's 407 now says the account is in use elsewhere.

### New
- **Full stereo upmix** to 5.1 with an adjustable rear speaker level (Settings → Playback).
- **Recording channels whose sound comes separately** (a folder with the picture and every sound track).
- **Settings → Playback → "Restart a channel stuck loading after"**, 5 to 30 seconds; **Settings → TV guide → "Show Radar"**.
- **Phones**: tinted playing row and a › for programmes in the channel list, programme descriptions under what's on and in This channel.
- Programmes booked to record have a red dot in the TV guide, "Record after the end" offers 45 and 90 minutes, Recordings is one of the player's option cards, brighter times and descriptions, home screen rows on Fire TV launchers.

## 0.9.64 — 2026-12-21

### Fixed
- **Boxes with an Amlogic video decoder (onn 4K Pro and similar) no longer take the decoder into a state that restarts the box.** Three reports (#50, #53, #54) ended in a kernel panic inside the box's own H.264 hardware decoder driver while channels were changed quickly, shortly after the decoder had started failing or dropping frames. Dayı Player now (1) switches to the software video decoder for the rest of the run as soon as that decoder fails or drops hundreds of frames at once, and (2) waits until about 1.5 s have passed since the last channel start before it starts the next one, so a quick run of channel changes doesn't rebuild the decoder over and over. Other boxes are not affected. This lowers the chance of the restart; the driver bug itself is the box's.

### Changed
- Reports now note how long the box has been up and why it last started (for example "kernel_panic"), so a restart can be told from a power cut.

## 0.9.63 — 2026-12-20

### Fixed
- **"Audio passthrough" no longer asks the device about its sound formats for every channel**: only for streams that can really be passed through (Dolby, DTS, TrueHD). Ordinary AAC and MP2 channels play as plain PCM, exactly as with passthrough off. A box with a patched audio system (a Magisk lossless-audio module) restarted after changing channels with passthrough on (report #50); this is the likely cause, not yet proven. Films with Dolby/DTS sound are passed through as before. (The Legacy APK, built on an older media3, keeps asking as before.)

- **TV, film and series pages**: going Up from the cast or "More like this" back to Play now shows the title and story above it again. Back from a page returns the focus to the row and card it was opened from (also "Show all", and the poster in a group's grid), not the Movies tab.

### Changed
- Reports now note how the sound output was set up (one line per change), for reports about restarts and silent channels.

## 0.9.62 — 2026-12-20

### Fixed
- **Older versions no longer jump to the Legacy build when updating**: the Legacy APK is now named `Dayi-Legacy-…` so versions before 0.9.59, which take the first `Dayi-Player-…` file, cannot pick it. If a box was moved to Legacy by mistake, install `Dayi-Player.apk` over it; settings stay.
- **The Telegram invite also shows after updating from an older version** (it was counted as a new install).

## 0.9.61 — 2026-12-20

### Added
- **Telegram invite on TV**: after each update the first start shows a QR code for our Telegram channel (t.me/firetvturk) for technical support. Settings → About has a Telegram line that shows the same code.

## 0.9.60 — 2026-12-20

### Changed
- **Reports say more about video and about how the last run ended** (for reports of choppy video and of boxes that restart): the video line of a report now shows the stream's profile, level and frame rate, and the first line after a start says how the run before it ended (crash, killed for memory, closed by you, and so on). Nothing changes in playback.

## 0.9.59 — 2026-12-20

### Added
- **A separate APK for Android 5.1 and Fire OS 5** (`Dayi-Player-legacy.apk`): the same app without VLC (ExoPlayer only), for old boxes such as the first Fire TV Stick. It updates only to the legacy APK. Untested on real Fire OS 5 devices so far: reports welcome.

## 0.9.58 — 2026-12-20

### Fixed
- **A channel whose sound no decoder can open plays without sound** instead of stopping with an error (report #40: AAC-LATM in TS that neither the phone's decoder nor FFmpeg takes). Other channels are not affected.

## 0.9.57 — 2026-12-19

### Fixed
- **A series opens on the season you watched last**: the page chose its season before your watch history had loaded, so it always showed season 1.

### Changed
- **The episode menu opens beside the episode** on phones and tablets (a small popup) instead of a sheet at the bottom of the screen. TVs still show it in the middle (hold OK on an episode).

## 0.9.56 — 2026-12-19

### Added
- **Watched / unwatched for each episode, season and series**: holding an episode (hold OK on a TV) now opens a menu (mark the episode or the season watched / unwatched, Download when downloads are on) instead of downloading at once. "Mark season watched" turns into "Mark season unwatched" when every episode is seen, and series with several seasons get "Mark series watched / unwatched".

## 0.9.55 — 2026-12-19

### Fixed
- **Tapping outside a picker or dialog closes it** on tablets (sideways) and TVs with a touch screen, as it already did on phones: audio, subtitles and the other pickers, rename / add-to-group / report dialogs, the update dialog, the channel menu and programme details. Playback carries on where it was.

## 0.9.54 — 2026-12-19

### Changed
- **Film and series player controls are centred and sit higher**: back 10 s, play/pause and forward 10 s are now exactly in the horizontal centre of the screen, and the whole control block (and the "Skip intro" button) is a little higher so it clears the Home button.

## 0.9.53 — 2026-12-19

### Fixed
- **A film or episode paused on a TV carries on after the screen saver**: the screen saver closed the player, so Play did nothing when you came back. The film is now prepared again where it was, paused, and Play continues it.

## 0.9.52 — 2026-12-19

### Changed
- **New icon controls in the film and series player**: the row of 15 text buttons is now thin-line icons: audio and subtitles on the left, back 10 s, a large play/pause and forward 10 s in the middle, speed, episodes and a "⋯ More" menu on the right. The title moves to the top, and a soft gradient replaces the solid band. The name of the focused icon shows above the row (long-press on a touch screen). Quality, display, zoom, audio sync, stats, decoder, sleep timer, reload and other player are in "More".

## 0.9.51 — 2026-12-19

### Changed
- **A held Left on the groups goes to the top of the list**: in the live player's group list and the TV guide's groups, holding Left now jumps to the first row of the list you are in, not to the other playlists at the end.

## 0.9.50 — 2026-12-19

### Fixed
- **Left and Back in the live player lose the focus or jump to the next list**: Left on the group list now opens the home screen (the guide's side menu) instead of jumping to the first playlist row (a long Left still does that). Back walks the same way: channel list, groups, home, and the TV guide goes grid, groups, home. "Press Back again to exit" is asked only on the home screen.

## 0.9.49 — 2026-12-18

### Fixed
- **Radio showed no song though Dayı Radyo does for the same stations**: the wrapper that opens live links with an unknown length hid the response headers from the player, so it never saw the stream's ICY metadata interval and read no song titles. It now passes them on.

## 0.9.48 — 2026-12-17

### Fixed
- **Radio on a phone showed no song, cover or visualiser**: the list took the whole width (380 dp) and left the player no room. On a narrow screen the player is now above the list.
- **Radio visualiser switch**: with the background video off, pressing the visualiser that is on now switches it off (it only worked with the video on).

### Improved
- **Radio says why no song shows**: under the station name, "No song information · ICY metaint=…" or "no ICY header" (the station sends no titles), and the Events log notes it.

## 0.9.47 — 2026-12-17

### Improved
- **Radio looks like Dayı Radyo**: the big cover (the station's logo when the song has none) over a blurred copy of itself on the Radio screen; over the scenery or background video it stays a small corner card. The cover also shows in the background-playback notification and on the lock screen.

### Fixed
- **Radio song and cover**: the song is now also read straight from the stream's own metadata (ICY title, or ID3 artist and title), and a metadata change without a title no longer clears it. The Events log notes each "Stream song".

## 0.9.46 — 2026-12-17

### Fixed
- **Radio song and cover were missing** (Media3 player): the player did not ask stations for the song, so most never sent it. It does now.

## 0.9.45 — 2026-12-17

### Added
- **Radio shows the album cover**: the cover of the playing song (found by its "Artist - Song" text on iTunes) shows with the song and station on a small card, also over the full-screen scenery video, where it covers only a corner. Settings → Album covers turns it off.

### Fixed
- **Back on the tablet guide opens the main menu**.

## 0.9.44 — 2026-12-17

### Fixed
- **Radio shows the song that is playing**: the song a station sends (its stream title) now appears under the station's name on the Radio screen and in the background-playback notification. A station that sends only its own name counts as sending no song.

## 0.9.43 — 2026-12-17

A test build.

### Improved
- **Settings → About shows which APK is installed**: the version is followed by "VLC" (the full APK) or "Lite", so it is clear which one you have.

## 0.9.42 — 2026-12-16

A test build: fixes and small additions taken from upstream Tiviate 0.9.6 (without the stereo-to-5.1 upmix).

### Fixed
- **Live TV froze while the sound played on** with some boxes' own video decoder: when no new picture comes for six seconds while the sound plays, the player switches to the software video decoder by itself and says so in the report (upstream report #240).
- **The sound track picked on a channel is remembered for it**, like the subtitles (upstream #134).
- **The archive of "append" playlists asked a wrong address** when the channel's link had no query (`manifest.mpd&offset=` instead of `?offset=`) (upstream report #232).
- **Playback stopped with "Detaching surface timed out"** on slower boxes as the picture moved between the guide's preview and fullscreen: the player now waits for the box (upstream report #237).
- **The phone guide could close the app** when the channel list emptied while it was finding the channel playing (upstream report #231).

### Improved
- **Movies & Series in the player's options** (after Exit), so it is one press away also with the TV guide turned off.
- **Settings → Appearance → "Solid black info bar"**: the info bar on solid black instead of a fade over the picture.
- **Phones, Back at the first screen while the sound plays on in the background** leaves the app as Home does, instead of closing it.
- **Match TV refresh rate**: the setting's text says what it does.

## 0.9.41 — 2026-12-16

### Added
- **Clock on movies and series**: Settings → Clock → "Also show the clock on movies and series" (off by default). It uses the corner chosen under "Clock on the video", or the top right when that is off.
- **Clock colours**: "Clock text colour" and "Clock background" now style the on-video clock on live TV and on movies and series. The defaults keep the current look.
- Includes everything from the 0.9.38–0.9.40 test builds (lite build without VLC, upstream Tiviate 0.9.5, Stalker films and series).

## 0.9.40 — 2026-12-16

A test build: two APKs from now on, and upstream Tiviate 0.9.5.

### Added
- **Lite build without VLC**: `Dayi-Player-lite.apk` is the same app without libVLC, so it is much smaller (ExoPlayer only; Settings → Playback has no Player engine row). The normal `Dayi-Player.apk` keeps VLC. Both are built from the same code, so every change lands in both, and each updates to its own APK.
- **Upstream Tiviate 0.9.5** (without stereo upmix): playlist headers and cookies, ClearKey and MPD token fixes, subtitle memory, channel list and search polish. The database moves to version 11.

## 0.9.39 — 2026-12-16

A test build: more from upstream Tiviate 0.9.3 and 0.9.4, Stalker portals with films and series, and M3U panel links that become Xtream.

### Added
- **Stalker portals get Movies & Series and the archive** (upstream 0.9.3): a portal's films and series load into Movies & Series, series open on seasons and episodes, and channels with an archive play aired programmes from the TV guide or with Left. Portal films and episodes cannot be downloaded (their links expire).
- **M3U panel links become Xtream**: a new link that is a panel's `get.php?username=…&password=…` is checked against the panel and saved as Xtream when the login is accepted; otherwise it stays M3U. For a playlist you already have, Edit has a **Convert to Xtream** button; favorites, history, hidden and renamed channels, own order, custom groups, recordings and locks are kept.
- **Multi-view**: hold OK (or double tap / long press) on a small picture to make it the big one (upstream 0.9.3).
- **Channel list with preview**: the programme's description sits whole under the video (upstream 0.9.3).

### Fixed
- **Live channels that reloaded every 20 to 40 seconds** on servers that report a made-up length: live links are now opened with an unknown length, and a stuck stream is written to the event log (upstream 0.9.4).
- **Phone TV guide**: a sideways drag stays sideways when the finger drifts up or down (upstream 0.9.3).

## 0.9.38 — 2026-12-16

A test build: fixes and small additions taken from upstream Tiviate 0.9.2, plus a new look on TV, Settings and phones.

### Changed
- **A new look on TV, from upstream Tiviate 0.9.2**: the TV guide (time left, a "Now" bubble, moving bars on the channel playing, short shows joined, OK on a show to come offers Remind me / Record / Watch now), Search, Sports, Radar (kinds with counts and a timeline), film and series pages (poster, facts, "Resume from 12:40 · S1 E3", seasons as tabs, "More like this"), and the player's channel list with group icons and counts. Settings, Welcome, Add playlist and the phone layout are unchanged for now.
- **Settings → Appearance → Colour shows by genre** (off by default).
- **Settings, the welcome screen and Add playlist redesigned** (upstream Tiviate 0.9.2): sections with icons, grouped rows with their help line under the name, a calmer Add playlist page where rarely used fields fold under "Optional". Our player engine, menu order, user-agent presets, daily count and "Set up later" are kept.

- **Phones** (upstream Tiviate 0.9.2): on Live the playlist comes first in the row under the video, with a channel search right there (the video keeps playing); a calmer TV guide with one straight line for the time now, short shows joined and an hour on screen by default; a steady Movies carousel; the bottom tabs stay on Search and Settings; Add playlist keeps its button within reach.

### Fixed
- **Subtitles stay off in the VLC engine** unless you pick one.
- **Channels from iptv-org playlists found no guide**: their ids carry the feed ("arte.de@SD") and guides write "ARTE.de"; they now match (upstream #114).
- **Device sync emptied the guide** on the other device when the playlists differed: the guide now loads again after the channels. A TV waking from sleep also checks for an old guide, as at start.
- **Catch-up showed the programme on air now** in the info bar; it now shows the programme being watched.
- **Films played with live TV's Display setting**: films and episodes now keep their own Display mode.
- **"Always open channels in another player"** asks which player only the first time, then goes straight to the one you picked (the "Other player" option still asks).
- **Back from a channel played in Search or Sports** reopens the guide on that channel's own group; Back from a search result returns to that result.
- **A car screen's system bar** covered the video and the menu; the app now keeps clear of bars that can't hide.
- **The crash report offer**: Back closes it as "Not now".

### Added
- **Settings → Appearance → Show video and sound details**: hides the resolution and sound badges in the info bar.

## 0.9.37 — 2026-12-16

This is the first stable release since 0.9.19; it brings together everything from the test builds 0.9.20 to 0.9.36.

### Added
- **Daily user count** (Settings → About, **on by default**, can be turned off): once a day Dayı Player sends an anonymous "in use today" ping, a random number made on the device plus the version, nothing else. It is used only to see how many people use Dayı Player each day. Details: [PRIVACY.md](PRIVACY.md).
- **Player engine (Settings → Playback)**: ExoPlayer stays the default; choose VLC (libVLC 3.7) or Automatic (ExoPlayer first, VLC when it gives up on a channel). Protected (DRM) channels and Multi-view always use ExoPlayer; VLC has no live rewind or quality list. The APK grows by about 100 MB because libVLC is inside it; devices with x86 chips keep ExoPlayer only.
- **Series: "Recently added"**: a row on the Series home with the series the provider updated most recently, like the one for films. Settings → Other → Movies & Series can limit it to the last 7, 30 or 90 days. Series updated in the last 7 days carry a **New** tag, and a **Top rated** row lists the series with the best provider rating.
- **Choose an external player**: the player chooser is shown everywhere when "Always open channels in another player" is on (phone guide, phone home list, search results, the player's programme list).
- **The seek line in the archive steps by the skip set in Settings** ("Skip with Left/Right in the archive").
- A **Mb/s** network speed on the info bar and options screen, and a much fuller event diary (stalls, frame drops, decoder, playlist switching) for reports.

### Fixed
- **The playing channel no longer stops when you open another playlist**, and switching playlist opens on its first group instead of "All channels".
- **App froze after switching playlist** on a large list (logo prefetch held the database); the VLC engine no longer freezes the app when a channel is changed.
- **A recording that could neither be stopped nor deleted**: Stop cuts the connection at once, Delete works on a running recording, and entries left "recording" after the app was killed are settled.
- **No QR code on a TV box that is online** (report #35): the phone-entry address is read from Android's network information first, and any private or carrier-grade IPv4 address counts.
- The stall watchdog ignores a frozen process, so it no longer reports an hours-long "stall" that was not one.

## 0.9.36 — 2026-12-15

### Fixed
- **No QR code on a TV box that is online** (report #35, Xiaomi Mi Box 3): the phone-entry address is now read from Android's own network information first (Wi-Fi, Ethernet, any non-VPN network), then from the interfaces, and any private or carrier-grade IPv4 address counts. The panel looks again every few seconds, so the QR code appears once the network is up. Reports now include a short "Network:" section (interfaces and the address found).

## 0.9.35 — 2026-12-15

### Fixed
- **A recording that could neither be stopped nor deleted**: Stop now cuts the connection at once (it used to wait for the stream to send data), the entry is settled right away, and Delete is available on a running recording too. Entries left "recording" after the app was killed are settled when Recordings opens, so they can be deleted.

## 0.9.34 — 2026-12-15

### Added
- **Series: "Recently added"**: a row on the Series home (also in the groups menu and the Show all chips) with the series the provider updated most recently, like the one for films. Settings → Other → Movies & Series can limit it to series updated in the last 7, 30 or 90 days. Series updated in the last 7 days there carry a **New** tag, and a **Top rated** row lists the series with the best provider rating.

## 0.9.33 — 2026-12-15

### Fixed
- **The VLC engine no longer freezes the app when a channel is changed** (report #33): libVLC waits for the previous stream to close, which took seconds on a stalled connection and ran on the main thread. Its calls now run on their own thread.

## 0.9.32 — 2026-12-15

### Added
- **Player engine (Settings → Playback)**: ExoPlayer stays the default; choose VLC (libVLC 3.7) or Automatic (ExoPlayer first, VLC when it gives up on a channel). Protected (DRM) channels and Multi-view always use ExoPlayer; VLC has no live rewind or quality list. The APK grows by about 100 MB because libVLC is inside it; devices with x86 chips keep ExoPlayer only.

## 0.9.31 — 2026-12-15

### Fixed
- **"Always open channels in another player" shows the player chooser everywhere**: the phone guide, the phone home list, search results and the player's programme list used to play the channel inside Dayı Player instead.

## 0.9.30 — 2026-12-15

### Fixed
- **The seek line in the archive steps by the skip set in Settings** ("Skip with Left/Right in the archive") instead of a fixed 10 seconds.

## 0.9.29 — 2026-12-15

### Changed
- **More in the event diary about how a picture plays** (for the reports of stuttering raw channels): when it started ("Started in 0.8 s"), a channel that has shown nothing 5 seconds after it was asked for, each time frames were dropped, and a line every 30 seconds and when a channel ends: the speed, frames shown and dropped, the gaps between frame timestamps (uneven or repeated ones), the decoder and the buffer.

## 0.9.28 — 2026-12-15

### Changed
- **The event diary notes each stall of a playing channel**: how long it waited, how much was buffered when it began, the speed read meanwhile, the frames dropped and the decoder. A report of "the picture stutters" now shows whether it was the network, the buffer or the decoder.

## 0.9.27 — 2026-12-14

### Changed
- The event diary is written by a background thread, so each focus step and key press in the guide no longer writes a file on the main thread.

### Fixed
- **The options screen (OK / Down) shows the real picture size and the Mb/s**, as the banner does when switching channels. The speed is now only measured while the banner or options are on screen.

## 0.9.26 — 2026-12-14

### Changed
- The stall watchdog ignores a frozen process (an emulator that was paused, a cached app), so it no longer reports an hours-long "stall" that was not one.
- **Network speed is shown in Mb/s (megabits)** instead of MB/s, converted from the bytes read (x8), not just relabelled.
- **The info bar opened with an arrow key shows the speed (and picture size) at once**, the same as when switching channels, instead of starting empty for a second.

## 0.9.25 — 2026-12-14

### Changed
- **Switching playlist opens on its first group** instead of "All channels", which is a list of 100,000 channels in some playlists (guide and full-screen player). A playlist without groups still opens on All channels.

## 0.9.24 — 2026-12-14

### Changed
- The event diary now records each D-pad press in the guide's groups column (every 10th while held) with the list size and how much of it is on screen, so a report shows whether the keys arrive.

## 0.9.23 — 2026-12-14

### Changed
- The event diary now records each step of switching playlist in the guide and each focus step in the groups column, so a report shows where it gets stuck.

## 0.9.22 — 2026-12-14

### Changed
- **Stall diagnostics:** when the app stops answering for 5 seconds, the stacks of the main thread and of busy threads are written to the event diary (and sent as a problem report when automatic reports are on), so a freeze can be traced.
- Interim main-APK-only builds are published as pre-releases.

## 0.9.21 — 2026-12-14

### Fixed
- **App froze after switching playlist** on a large list: the logo prefetch read the whole playlist and held the database for over a minute. It now reads only the first 600 channels.
- Channels with the same key in two playlists are told apart, so picking one after switching playlist plays it instead of counting as already playing.


## 0.9.20 — 2026-12-14

### Fixed
- **The playing channel no longer stops when you open another playlist** (left-left / back-left in the guide, or the next/previous playlist key in full screen). The old channel and the preview keep playing until you pick a channel from the new list.

### Changed
- The Release workflow has a `main_only` option for interim builds: only the main APK is built and attached.

## 0.9.19 — 2026-12-14

### Changed
- **Report relay address fixed and its rate limit deployed**: reports now go to the deployed relay (the address in the app was wrong).
- **Automatic crash and problem reports are on by default.** A new install has "Send crash and problem reports automatically" turned on, and an earlier install has it turned on once by this update (it saved the setting as off with every other setting, so a deliberate "off" from before can't be told apart). Turn it off in Settings → About and it stays off. PRIVACY.md and the text under the switch say so.

## 0.9.18 — 2026-12-14

### Fixed
- **Radio background video froze** when a new video was due (up/right in full screen, a station change, or the end of a video): the video view stayed attached to the previous, released player. A new video now shows right away.

## 0.9.17 — 2026-12-14

### Added
- **Type any box with your phone (TV)**: when a text box has the focus, a small QR button appears beside it. Scan it, type on the phone's own keyboard and the text fills the box. Password and key boxes stay hidden on the phone too.

### Changed
- **Radio background video**: a new video starts by itself when you change the station (it no longer waits for a key press). In full screen, up, down and right start a new video; only left brings the radio list back.
- **Safer "Easier with your phone" link**: the code is now 6 letters and digits (no look-alikes), the TV listens only on its Wi-Fi or Ethernet address, the page takes only a few connections at a time and shuts for a minute after many wrong codes, and changes need a header that other websites' pages cannot send. Syncing between devices keeps its old 4-digit code so older versions still work. Ideas from reading aura-tv's phone link (MIT); no code was copied.

## 0.9.16 — 2026-12-14

### Added
- **Remote buttons → "Programme details"**: a new action that opens the guide's programme details window (title, time, description, cast) for the programme on air, from fullscreen. Back closes it.

### Changed
- **Radio background video**: the dark layer in front of the video is gone, so the video shows at its full brightness and colour.
- **QR / phone entry for more key and secret fields**: Pixabay and Pexels keys, Google Drive client ID and secret, WebDAV login, guide link, UDP proxy and a custom User-Agent can now be sent from a phone, like the TMDB, OMDb and OpenSubtitles keys.

## 0.9.15 — 2026-12-14

### Changed
- **TVphile 1.2.4**: the Google Play build takes upstream's version label (1.2.4); no other change.

## 0.9.14 — 2026-12-14

### Changed
- **Upstream Tiviate 0.9.1** merged (TV guide fixes for long programmes, same-Wi-Fi sync, ".m3u8" crash, archive links with a token, Live button on the progress bar, reminders that switch channel, Global favorites in your own order, filter in Manage groups, TV guide font size, multi-view with two pictures, Stalker username/password, guide preview quality, Reload in Option cards, and more). See upstream's CHANGELOG for the full list. The database moves to version 10 (favorites gain a `globalPosition` column).

## 0.9.13 — 2026-12-14

### Changed
- **Radio with the background video on**: only the video shows at first. Spectrum, Bars, Oscilloscope, VU Meter and Scenery are toggles: press one to show it over the video, press it again to switch it off, so Full screen can show either the video alone or with a visualiser. With the setting off nothing changes.

## 0.9.12 — 2026-12-14

### Added
- **Radio background video**: a silent scenery video plays behind the Radio screen while a station plays, with a dark layer so the controls stay readable. Videos are picked at random (day 07-19, night otherwise), never the same twice in a row; if one fails to load the radio keeps playing and another is tried, and after 5 failures in a row the plain background stays. The player is released when the radio stops, you leave the screen or the app goes to the background. Turn it off in Settings → Appearance → Background video.
- The video list is Apple's aerials list from Aerial for Windows (MIT), taken via cookedzera/aura-tv, plus Apple's three public root certificates, trusted for `sylvan.apple.com` only. The videos themselves are streamed from Apple, never stored.

## 0.9.11 — 2026-12-13

### Changed
- **Radio → Scenery**: the Full screen button now sits beside Pin in the Previous / Next / Pin row. In full screen, up shows the next scene and down the previous one; left (or any other key or a tap) leaves full screen and shows the radio menu.

## 0.9.10 — 2026-12-13

### Added
- **User-Agent list**: when adding or editing a playlist (M3U link, Xtream, Stalker) and in Settings → General, the User-Agent is picked from a list (Default, TiviMate, VLC, IPTVSmarters, Lavf, okhttp, Kodi, Chrome mobile) or set to Custom to type your own. A User-Agent you saved earlier shows as Custom and is kept.

### Fixed
- **Switching playlist on TV**: playback stops again when you switch (the 0.9.9 change that kept the old channel playing left the guide with a preview but no channel list), nothing of the new list starts by itself, and the player opens the new list's channel list.
- **Films and series**: the playlist picker stays whenever more than one playlist is enabled.
- **A redirect to https that lands on a non-TLS port** now falls back to plain http instead of failing.

## 0.9.9 — 2026-12-13

### Fixed
- **Switching playlist no longer starts a channel by itself**: the channel that is playing keeps playing and the new playlist only opens its list; nothing of it plays until you pick a channel (phone and TV).
- **Phones: Radio is back in the bottom bar** (next to TV guide) when a playlist is added; the bar scrolls sideways when its tabs no longer fit. It was only in the TV side menu, so phone and upright-tablet layouts had no way to open it (not shown on kids profiles).

## 0.9.8 — 2026-12-13

### Added
- **Phones: "Set up later" is reachable** on the first-run screen (it scrolls, so the button is no longer pushed off small screens).
- **Update the guide every** now offers 2, 4, 8, 16, 24, 48, 72, 96, 120, 144 and 168 hours, and nothing else.

### Changed
- **Pixabay scenery**: searches are cut to Pixabay's 100-character limit, pause after a rate-limit (429) answer, and words that are not Turkish are also searched in the app's language when Pixabay supports it.
- **Update playlists** now offers every time Dayı Player starts, or every 2, 4, 8, 16, 24, 48, 72, 96, 120, 144 or 168 hours (was start / day / week / month). A saved day setting becomes 24 hours; week and month become 168 hours.

## 0.9.7 — 2026-12-13

### Added
- **Films and series: a Stats button** with the same overlay as live TV (codec, real picture size, frame rate, bitrate, sound, buffer, dropped frames, connection Mbps and MB/s, decoder in use).
- **Films and series: an info bar above the controls** (picture size, frame rate, sound, network speed), and new buttons: Quality, Display, Zoom, Audio sync, Decoder (hardware or software), Sleep timer, Reload and Other player.

### Changed
- The network speed (MB/s) is no longer shown at the far right of the film and series player; it is in the info bar and the Stats overlay.

## 0.9.6 — 2026-12-12 (pre-release, experiment)

### Added
- **Settings → Playback → Advanced → Compatible video mode**: for a picture that freezes (or stutters) while the sound goes on, seen on
  Google TV Streamer with 1080p50 H.264 live channels that play fine in other players. It reads MPEG-TS the library's plain way (no
  non-IDR keyframes or access-unit detection), leaves the surface size to the TV (no fixed-size buffer) and skips the frame-rate
  listener. Off by default.

## 0.9.5 — 2026-12-12

### Added
- **"Set up later" on the first-run screen**: Dayi Player can be entered without a playlist. A home screen then offers Radio
  (opens on Radio Browser), Settings and an Add a playlist button; Live TV, Movies and Series say they need a playlist.
  The choice is remembered, so the setup screen does not come back at every start.
- **Scenery: Previous / Next buttons** under the picture, for touch and TV remote. Changes still use the slow crossfade
  (repeat presses within 1.5 s are ignored) and the automatic change timer restarts after each manual one.
- **Scenery: Pin** button. A pinned picture stays for good and a pinned video keeps looping; the button looks switched on while pinned.
  Previous / Next while pinned move the pin to the new scene; pressing Pin again unpins and the normal cycle resumes.
- **Radio: Full screen** button. The visualiser fills the screen while the radio keeps playing; any remote key or touch brings the list and controls back.
- **Settings → Appearance → Radio scenery: photos and videos, photos only, or videos only** for the Pixabay, Pexels and own-link scenes (default both).
- **Scenery search words start with only nature (doğa)**; add others (fireplace, lake, ...) in Settings. Saved word lists are unchanged.
- **Player: real picture size badge setting and live network speed (MB/s) readout** (see the player settings).

## 0.9.4 — 2026-12-12

### Changed
- **Radio visualisers restyled**: Spectrum is now a dot-matrix (sage at the bottom turning amber at the top), a new Bars
  tab shows rounded pill bars with a sage-to-amber gradient and slowly sinking peak dots, the Oscilloscope has a dotted
  grid, a soft blue line and two faint secondary traces, and the VU meters have a muted cream face in a dark housing
  with a sage scale, an amber end zone, a dark needle and two LED strips under each dial. Same calm rules as before
  (WCAG 2.3.1): no flashing, no glow, no pure white or black, every motion eased, colours fixed to position.

## 0.9.3 — 2026-12-12

### Added
- **Pixabay scenery** (your own free key, Settings → Appearance → Radio scenery; the main picture source): the same words
  fetch videos and photos from Pixabay, credited on screen as "Pixabay · Photo/Video: name". Turkish words are searched in
  Turkish (Pixabay's `lang=tr`) and in English, and the results are merged; English comes from a built-in dictionary of about
  250 common words (şömine, rakı, keyif, sofra, orman…) or, for other words, one free keyless MyMemory lookup that is cached
  for good (only the word is sent). Answers are kept 24 hours as Pixabay requires. Nothing is added to the app's size.
- **Pexels** is now the optional second source next to Pixabay; unknown Turkish words are also translated for it.

## 0.9.2 — 2026-12-12

### Added
- **Radio → Scenery tab**: calm pictures and short muted video loops (fires, nature, landscapes) that dissolve into each
  other through a 3-second crossfade, at most every 4 seconds (WCAG 2.3.1; no flashes, only a 6 % zoom over the hold time).
  Four small generated pictures (about 20 KB in all, no third-party licence) ship with the app and take over when a link
  is unreachable or offline.
- **Pexels scenery** (your own free key, Settings → Appearance → Radio scenery): fireplace, rakı, cosy, dinner-table, forest, lake,
  mountain and sea videos and pictures from Pexels, with "Photos provided by Pexels" and the photographer on screen. Turkish
  search words (şömine, rakı, keyif, sofra…) are translated; the word list is editable. Answers are kept 12 hours; offline, a
  bad key or the rate limit fall back to the bundled pictures. The key is only sent to api.pexels.com.
- **Settings → Appearance → Radio scenery**: add your own https picture or video links; they show before the built-in ones.

### Changed
- **Radio visualisers replaced by three calm, photosensitive-safe ones** (WCAG 2.3.1): Spectrum (32 soft bars), Oscilloscope
  (a thin, slow sine-like line) and an analog stereo VU meter. Matte anthracite background with sage, amber and sky-blue,
  no glow, no flashes, no peak lamp; every value is eased (0.1 per frame, spring needles) so nothing moves faster than
  about once a second. They start with the radio on their own; with no sound (stopped, buffering) or audio that cannot be
  read, a very slow breathing wave plays instead. The twelve old effects, their beat flash and the effect "Auto" are gone.

## 0.9.1 — 2026-12-12

### Fixed
- **Movies & Series missing for some playlists**: the entry stays in the menu while the playlist in use is an Xtream login set
  to load them, even when the films have not loaded or failed to load (the empty tab says why and offers Try again);
  a failed films load is tried once more after 45 seconds.
- **QR code on the Add playlist screen**: it now sits right under the title; the explanation moved below it, so large
  text or a short screen no longer pushes it out of sight.
- **Deleting a playlist** (GitHub #90): the playlist disappears from the list at once; Delete waits at most 3 seconds for a
  running load.

## 0.9.0 — 2026-12-11

### Fixed
- **A playlist stuck on "Connecting to your provider", and playlists that couldn't be deleted** (GitHub #90): a big TV
  guide still downloading held up loading and deleting every playlist; guides, playlists and films now load side by
  side, and Delete no longer waits for a load that hangs.
- **HD channels that never opened** (TOX3, report #166): their HLS playlist describes other tracks than the stream has;
  Dayi Player now reads the stream itself instead of trying a link form the provider refuses.
- **Channels with MPEG Layer 2 sound** (GitHub #88, Fire TV Stick 4K Max): when the box's own sound decoder fails,
  Dayi Player plays the channel again with its software decoder.
- **Leaving the app while a channel loads** (GitHub #86): back in Dayi Player, the channel plays again instead of "Tap a
  channel".
- **Same-Wi-Fi sync** (GitHub #92): it says why it failed (wrong code, or the other device didn't answer), and works
  when the network gives the other device an IPv6 address.
- **Backups on TVs without a Download folder** (GitHub #92, Dune): saved in Documents/Dayi Player, which a file manager opens,
  instead of Dayi Player's own hidden folder.
- **A playlist file on a USB drive** (report #162, Android 9): the drives are listed in the file browser once storage
  access is allowed.
- **The TV guide while scrolling** (GitHub #89): titles no longer re-wrap on every frame, and slivers too narrow for a
  title show no lone "…".

### Added
- **Reload** (GitHub #87): in the player's options, over the video on phones, and for a remote button: a frozen stream
  starts again without zapping away.
- **Largest text** (discussion #20): Settings → Appearance → Font size → Largest, with taller TV guide rows.
- **Start times in the phone's TV guide** (GitHub #89), under each title.
- **Manage Favorites from Global favorites**: moves the favourites of the channel's playlist.
- **Car steering-wheel Next/Previous through Android Auto** (GitHub #76, PR #91 by slzn): the media buttons session now
  has a title, which Android Auto needs.

## 0.8.16 — 2026-12-11

### Added
- Movies & Series: when more than one playlist has films or series, a button beside the Movies and Series tabs shows
  which playlist is shown; pressing it lists the others and switches to the one you pick.

## 0.8.15 — 2026-12-11

### Added
- Settings → Appearance → "Order of the home screen menu": put Search, TV, Sports, Radar, Radio, Movies & Series and
  Recordings in your own order in the main screen's side menu.

### Fixed
- The home screen's side menu scrolls, so "Settings" at the bottom no longer disappears on a short screen when the menu
  has many entries.

## 0.8.14 — 2026-12-11

### Added
- Settings → Appearance → "Order of the settings menu": change the order of the sections in Settings' left menu
  (remote: OK picks, Up/Down move; touch: ▲ ▼). The order is kept, and sections added later appear in their default place.

### Fixed
- The in-app update now installs the regular APK, not the F-Droid one, which had no update check: About lost
  "Check for updates" after updating. Test builds now look at this project's releases.

## 0.8.13 — 2026-12-11

### Fixed
- Down now changes channel like Up by default (previous channel), on Android TV and Fire TV. The old
  "Up: next channel · Down: options" behaviour is still available in Settings → Remote control.

## 0.8.12 — 2026-12-11

### Fixed
- Radio visual effects no longer sit at 100%: the audio analysis is now properly normalised with an automatic gain,
  so the bars follow the real loudness of the music, with a faster attack and decay and quicker beat detection.

## 0.8.11 — 2026-12-11

### Added
- **Radio Browser** (Radio screen, second tab): the radio-browser.info directory by country (Turkey first), with search,
  most listened first and broken links left out. Stations play like any channel, with the same visual effects.
- **Twelve visual effects** for the radio, more flashy and more sensitive to the music: Neon bars, Mirror, Radial, Pulse,
  Tunnel, Wave, Particles, Starfield, Aurora, Plasma, Lightning, and Auto (changes style on the beat).

### Fixed
- Settings: Up on the first row scrolls to the very top (About's heading and maker card were cut off).

## 0.8.10 — 2026-12-11

### Added
- **Radio** (side menu, next to TV, Sports and Radar): radio stations found in the playlist by group, name and
  stream link, with five rhythm-driven visual effects (Bars, Pulse, Wave, Particles, Aurora) that follow the music.

## 0.8.9 — 2026-12-11

### Added
- **Playlists as sections in the groups** (Reddit, LAUNCHdano): with several playlists, the groups start with **All
  playlists** (Global favorites and **Recent from all playlists**), then each playlist as a section: the one in use open
  with its groups, the others closed (OK switches to one). OK on the open one closes it, and opens it again. In the TV
  guide, the player's channel list and the phone's Groups sheet; Settings → Appearance can turn it off.
- **The channel's programmes beside the channel list** (GitHub #83, #84; TV): Right goes to them, with what the channel
  aired (when its archive has it) above what's on now and later. OK plays an aired one from the archive, the one on now,
  or sets a reminder for a later one; Left or Back returns to the channel. Settings → Appearance can turn it off.
- **Search looks in every playlist** (Reddit, n8th8n): channels, programmes, films and series of the other enabled
  playlists come after the one in use, with the playlist's name.
- **Movies & Series from the playlist that has them** (n8th8n): live TV from an M3U link and films from an Xtream
  account beside it now work together.
- **Series in the phone's bottom bar** (report #159), next to Movies.
- **Lock groups in Movies & Series** (Reddit, WillingObscurity): Manage groups → Lock groups; their films and series
  ask for the PIN.
- **The TV guide stays in the player's options with the guide turned off** (Reddit, Vincenz-G), when the playlist has
  one; Right and Back keep their guide-less ways.
- **Films and series point to TMDB**: without a key, the details say what a free TMDB key adds (descriptions, pictures,
  cast) and open Settings → API keys.

- **Phones: Manage groups from the Groups list** (Reddit, opolanin26), to put them in order quickly.
- **Backup server addresses** for Xtream accounts (Add/Edit playlist): when the server doesn't answer, Dayı Player tries the
  provider's other addresses, for the playlist's update and for a channel that can't connect; the one that answers
  becomes the server.
- **Record series**: hold OK on a programme (Menu in the guide) → Record series, every airing or skipping repeats; the
  show's coming airings on that channel are booked as the guide lists them.
- **Download a whole season**, now or tonight at 2:00, one episode after another (Settings → Recording → downloads on).
- **Mark season watched**, and **Episodes** in the film/episode player to jump to any episode.
- **Goal alerts for my teams** (Settings → Sports, with scores on): while Dayı Player is open, a goal of a team you follow
  (football, hockey) shows for a few seconds.
- **A PIN on a grown-up profile** (Settings → Profiles → a profile → Ask for the PIN).
- **"New" on first showings** in the guide, when the guide marks them (XMLTV `<new/>`).
- **Test builds** (Settings → About): early versions with the newest fixes, before the release.
- **Multi-view**: the layout (one big and three small, or four equal) from a tile's OK menu.
- **Tidier Settings** (discussion #83): Playback's options under Picture and sound, Live TV and the archive, Films and
  series and More; the rarely needed ones folded under Advanced. In Appearance, App icon and Clock fold away.

### Fixed
- **The picture stretched for a moment when changing channels** on phones wider than 16:9 (Reddit, alex-young5808).
- **The update prompt's Install sat under the phone's Android buttons** (Reddit, gilvicentefc), and so could the PIN pad
  and other popups drawn over every screen.

## 0.8.8 — 2026-12-11

### Fixed
- **Crashes in 0.8.7** (reports): restoring a backup from a file on a Fire TV (it has no file picker; Dayı Player now says
  so), the volume swipe on an Android 17 Samsung, and a list scrolling to the open group on a Huawei phone.
- **"Back to live" left the remote doing nothing** (#82): the focus now goes to Play/Pause.
- **HD channels without sound** (TOX3 box): when an HLS playlist names only its video, Dayı Player reads the stream itself
  once and finds the sound.
- **A playlist file on a USB drive** (report #154): Add playlist → Local file has **Browse folders (USB drives)**, and
  the folder browser reaches the drives.
- **The device's storage after a TV guide update** (discussion #50): the database's log is cut back after each update.

### Added
- **Left on a channel with an archive opens what it aired** (reports #154 #155, as in TiviMate): with Settings → Remote
  control → "Left goes back to aired programmes" on, also in the channel list; hold Left for the groups.
- **Holding Left/Right in an archive goes faster** (#81): the set skip, then a minute, then five minutes at a time.
- **Brightness and volume swipes in films and episodes** (phones), as on live TV.
- **Phones: Groups** (report #151): a button before Favorites opens every group as a list, one under the other, with a
  search at the top, for playlists with hundreds of groups; the row of chips stays.

## 0.8.7 — 2026-12-10

### Added
- **Sync between devices** (Settings → Sync; Reddit): your playlists, favorites, groups, watch progress and settings
  stay the same on your devices, without an account with us. Four ways: **the same Wi-Fi** (no server: pick the other
  device and type the code it shows), **your own Google Drive** (a hidden folder only Dayı Player sees; it needs your own
  free key, see docs/API_KEYS.md), **WebDAV** (Nextcloud, ownCloud, a NAS) or **a folder** another app keeps the same
  (Syncthing, Dropbox, a USB drive). It syncs by itself when the app opens and when you leave it, or with Sync now.
  What changed on one device goes to the other; a change on each device to different things (a favorite here, a
  setting there) keeps both; two set-up devices syncing for the first time ask which setup to keep. Where each device
  is (its last channel and group, its profile, its folders) stays its own.
- **A clock after a channel's name** in the channel list and the TV guide when it has an archive (report #149).
- **Channel counts beside the groups can be turned off** (Settings → Appearance; Reddit).

### Fixed
- **Car screens and other touch screens in the TV layout** (#79): tapping the group's name above the channel list (now
  with a back arrow) opens the groups, as Left does on a remote.
- **Phones: Record in a programme's details** recorded nothing when the sheet closed straight away; it now records, and
  the button then offers Cancel recording.
- **Stalker portals**: the logs show the shape of the stream link a portal gives (its server and form, nothing
  personal), to find out why some portals' streams don't start (report #150).

## 0.8.6 — 2026-12-10

### Added
- **Switch playlists from the home screen** (#70): with two or more playlists, the TV's side menu (Left, Left in the TV
  guide) starts with the playlist's name, and OK lists them to pick another; on phones the row of groups starts with it.
- **Radar** (#77): what started in the last half hour and what starts in the next two hours, across your channels, from
  your TV guide; pick a kind (Sports, Movies, Series, News, Kids, Documentaries) or see all. OK plays what's on, or sets a
  reminder for what's coming. In the side menu (TV) and on the Search page (phones), when the playlist has a guide.
- **Movies & Series groups in your own order** (Reddit): Manage groups → Reorder groups (Reset order puts the provider's
  back); backups keep it.
- **Sports: your provider's event channels** (Reddit): channels of "LIVE EVENTS" or "PPV" groups named after their game
  show under **Events** (idle ones such as "PPV 07" or "NO EVENT" are left out), and **Live events only** leaves out the
  games that start later.

## 0.8.5 — 2026-12-10

### Fixed
- **Picture froze while the sound went on** on Android 14 TVs that switch their refresh rate by themselves (QMS, e.g.
  Google TV Streamer; Reddit): Dayı Player asks the TV for the video's frame rate only with Settings → Playback → Match
  refresh rate on.
- **An empty group trapped the remote** (Reddit): in an empty group (Catch-up without archives, Favorites before the
  first one), Left and OK lead back to the groups. Catch-up only shows when a channel has an archive, and a saved empty
  Catch-up group opens on All channels.
- **Phones, "This channel"**: tapping the programme on now of the channel playing shows its details (#72).
- **Phones held upright**: the status bar (clock, battery) stays visible; fullscreen video still hides it (#73; Settings
  → Playback to turn it off).
- **Phones: brightness and volume swipes** follow the finger smoothly, show their own level and are on by default (in
  Settings → Playback; reports #137 #139 #143).
- **TV guide**: rows are sized so the last one isn't cut in half (discussion #78).
- **"Show playlist and group name"** also shows on phones: in the options and above the channels.
- **Stalker portals whose stream server cut every connection** (reports #135 #136; they played in TiviMate): a portal's
  stream now goes out with the MAG box's details (its model, the MAC and the portal), as a MAG box sends them.
- **Sports**: the empty space beside the preview shows the highlighted game: channel, time and description (Reddit).

### Added
- **Loop lists** (Settings → Remote control, on): Down on the last channel or TV guide row goes back to the first, and
  the channel list and the option cards also go round the other way (Reddit, a viewer's email).
- **OK shows the info bar** (Settings → Remote control): OK shows what's on and the bar hides by itself (a viewer's email).
- **Media buttons change channel** (Settings → Remote control, off by default): Next and Previous on headphones, Bluetooth
  remotes and car steering wheels switch channels (#76).
- **Screen off** option card: the picture goes black and the sound goes on, for music channels; any button brings it back
  (Reddit).
- **Stalker portals: serial number and device ID** for portals that check them (Reddit).
- **The channel list shows what's on later** on the highlighted channel, under now and next (a viewer's email).
- **Delete a backup** from Settings → Other (Reddit), and **Clear history** in the Recent group's menu.
- **American English**: "program", "favorite" and "color" on devices set to English (US) (Reddit).

## 0.8.4 — 2026-12-08

### Fixed
- **A channel with an rtsp:// link closed Dayı Player** (crash report): such channels now play. A link of a kind Dayı Player
  can't play shows "This device can't play this channel" instead of closing the app.
- **Search**: Down goes through every channel found, moving on to the next column by itself (Right still jumps a column;
  #52).
- **"Play the last channel when Dayı Player opens"** played the playlist's first channel when the last one was a favourite
  from another playlist; it plays that channel again (#70).
- **Multi-view**: Back in a tile's channel list goes up to the playlist's groups (with their channel counts), then to your
  playlists, so a channel from another playlist is quick to find (Reddit).

### Added
- **Speed for archive programmes**: a Speed card in the options while watching from the archive, and 1.1×, 1.15× and
  1.2× steps for films, episodes and the archive (a viewer's email).
- **Backups carry more**: where you stopped in films and episodes, watched marks, and each title's sound and subtitle
  choice, as well as everything they had before.
- Reports say more when a channel won't start (the server it tried to reach), to fix Stalker portals that don't play.

## 0.8.3 — 2026-12-07

### Added
- **Turn with the device, even with auto-rotate off** (phones, Settings → Playback, off by default; discussion #69):
  sideways goes fullscreen and upright brings back the list and the TV guide, whatever the rotation lock says.
- **Show Sports** (Settings → Sports, on by default): off takes Sports out of the menus and the games out of an empty
  Search, for viewers who don't watch any (Reddit).
- **Send a report to the developer** has an optional "How can I reach you?" box, so the developer can answer.

### Fixed
- **Stalker portals: channels loaded but wouldn't play** on portals whose stream servers only serve MAG boxes:
  a portal channel's stream now goes out as the MAG box the portal knows, unless the playlist sets its own User-Agent
  (Reddit).
- **Phones: turning the phone in Settings** jumped back to General; the open section stays open.
- **TV dialogs**: an empty text box is visible before you type in it.

## 0.8.2 — 2026-12-07

### Fixed
- **Search showed "Nothing found" for up to 15 seconds** on TVs with big TV guides (#52): channels now show at once,
  the guide's programmes follow, it says "Searching…" meanwhile, and the guide is read once instead of three times.
  The archive part of the results now lists a programme's latest airings first.
- **Back up now failed on some TVs** with "Unknown URL content://media/external/downloads": those TVs don't let apps
  save in Download, so the backup goes to Dayı Player's own folder, says so, and is offered for Restore (Reddit).
- **Settings**: Left from a section's settings returns to that section, not the one beside it (Reddit).
- **Organise from your phone on TVs**: the panel opened below the screen and Down couldn't reach its code; it now
  scrolls into view (Reddit).
- **Settings with the channel playing** opens in one go: the switches no longer flip as it opens and the picture no
  longer shows through for a moment (Reddit).
- **An archive the server ignores** (Markíza, #31): when a channel's server answers an archive request with live TV,
  Dayı Player tries the programme's next link, then plays the channel live and says there's no archive for it.
- **Phones: Send a report to the developer** opened a see-through sliver of a sheet; it opens the whole sheet.
- **Rewind live TV made some channels silent**: a channel that sends its sound as separate audio lists (HD sports
  channels with several languages) was kept without them, so it had no sound and no language to pick. Such a channel
  now plays as usual, with its sound and languages (TOX3 reports). A recording of one is refused with the reason
  instead of being saved without sound.
- **A channel that stopped for a moment**: when a channel that was playing answers "not found" for a few seconds,
  Dayı Player keeps reconnecting for about 30 seconds instead of 4 before it shows the error (TOX3 report).
- **Send logs**: the share screen can show the log's preview again.

### Added
- **Back in the TV guide returns to the channel** (Settings → General, off by default; #63): Back then goes between
  the channel and the TV guide, and Exit Dayı Player in the options leaves the app.
- **Air mouse and other pointers on TV boxes** (TOX3 report): in the TV guide a click picks a programme and a second
  click plays it, dragging moves through time, and the TV guide / This channel tabs and that list take clicks; a click
  on a text field (playlist address, login, Search) starts typing.
- **Reports say what played**: the tracks of each channel (codec, channels, language, which one plays, which the
  device can't play), the audio picked, and the settings that change the sound, so one report shows why a channel is
  silent.

## 0.8.1 — 2026-12-07

Fixes from the first crash reports sent by Dayı Player itself (113 reports in two days).

### Fixed
- **Holding Up or Down in the TV guide closed Dayı Player** when the group had no channels (an empty Favorites, the
  Catch-up group with no archive channels) or was still loading. This one crash was 95 of the 106 crash reports.
- **Rewind live TV closed Dayı Player** on channels that send stream tables longer than their packet (Xiaomi MiTV, AZW
  GTKing and others); such a table is now skipped.
- A very long channel list (9,000+ channels) could close Dayı Player while the guide updated; the list is now read in one go.
- A full device no longer closes Dayı Player when a setting can't be saved.
- An empty crash record no longer sends a crash report with nothing in it.
- **Tunneled playback**: changing the audio or video track no longer breaks playback; the stream restarts where it
  was with the new track (Reddit).
- **Back up now** said "Couldn't read this backup" when saving failed; it now says it couldn't save, and why (Reddit).
- **Search on TVs**: the field filled the whole screen in 0.8.0 and hid the results; it's one line again (#52).
- **The question after a crash** (and other choice dialogs) keeps the remote on slow TVs, where the guide behind it
  could take the focus and leave nothing highlighted (#67).
- **Exit Dayı Player** is in the options on every screen size: a car box with a small screen counted as a phone and only
  had Exit fullscreen (discussion #43).
- Phones: opening on the playing channel scrolls on the screen's own thread (#68, thanks @yuxi1989).

### Added
- **Recent channels in the options**: after **Previous channel**, up to three cards for the channels you watched before
  it. They show, hide and move with Previous channel in **Settings → Remote control → Option cards** (Reddit).

## 0.8.0 — 2026-12-05

### Added
- **Send a report to the developer** (Settings → About): what happened, in your words, goes to the developer with
  Dayı Player's own recent events, so problems can be fixed without attaching logs. After a crash, the same choice is
  offered. **Send crash and problem reports automatically** (off until you turn it on) sends crashes, and problems
  Dayı Player notices itself (a stream it can't decode, a broken search index; at most one a day), without asking. What a
  report holds and where it goes: [PRIVACY.md](PRIVACY.md). The relay that files reports is in `report-relay/`.
- **Closed captions (CC)** on live channels: captions carried inside the video are offered in **Subtitles** even when
  the stream doesn't announce them. They stay off until chosen (**Turn on for all channels** keeps them on) (Reddit).
- **Smaller video preview in the TV guide** (Settings → Appearance): more channels and programmes in view (Reddit).
- **Turn off a TV guide source** (Settings → TV guide): a playlist's own guide can be turned off, so the guide you
  added is used for its channels instead (#54).
- **Number every group 1, 2, 3…** (Settings → Playlists): each group counts its channels from 1 in the list, the TV
  guide and the channel banner, and the number keys pick from the group you are in (discussion #56).
- From @yuxi1989's pull requests:
  - **Catch-up badge**: watching from the archive, a small "Catch-up" in the corner says it isn't live (#59).
  - **Brightness and volume gestures** for phones and tablets (Settings → Playback, off until turned on): swipe up
    or down at the left edge for brightness, at the right edge for volume (#60).
  - **Phone**: the TV guide and the channel list open on the playing channel (#61, #62).
  - **Search**: on phones the field is visible again (it sat under the keyboard), with a clear button and a Search
    key (#64); a channel's repeats fold into one result when they play as its sources (#65); a note says when the
    matches stop at 50 (#66).

### Fixed
- **Back in the TV guide opened while watching** (Right, the Guide key or the Archive card) returns to the video
  instead of asking to exit; backing out of the video into the guide still leaves with two Backs (#63).
- **Subtitles** on a channel without any say so, instead of showing a lone "Off" (Reddit).
- **Archive**: when the first link for a programme is refused (HTTP 403, a server that can't be reached), Dayı Player tries
  the programme's other links before giving up; before, a refusal stopped there (#31).
- **Catch-up**: the "on now" progress line no longer shows next to the archive's seek bar (#57), and an archive link
  with `playseek=` is no longer swapped to `.ts`, which some servers refuse (#58).

## 0.7.9 — 2026-12-05

### Fixed
- **Archive closed Dayı Player on Android 7 boxes** (Amlogic TX9S, Formuler Z8 Pro): the archive links and the seek bar
  used `java.time`, which Android only has from version 8. They use Android 7's own time classes now. The same went
  for **ClearKey** channels (`java.util.Base64`). A test now fails if app code uses either again (#55).

## 0.7.8 — 2026-12-05

### Added
- **Organise from your phone** takes a **Stalker portal** too (portal address and MAC address): before, the phone page had
  only Xtream Codes and M3U, so a portal never reached the TV (Reddit).

### Fixed
- **Remote buttons**: Back in a button's press list went to Settings instead of one step back; Left took the focus out
  of the list (in every list dialog on a TV, now kept in the list); and the channel stopped there although **Keep the
  channel playing in Settings** was on (it now covers Remote buttons, Option cards and the group managers too) (Reddit).
- **Multi-view**: a tile the device can't decode (a TV box often plays one or two pictures at once) says so instead of
  "connection limit?", and the event log names the reason (Reddit).

## 0.7.7 — 2026-12-04

### Added
- **Left/Right skip in the archive**: watching a programme from the archive, Left and Right jump back and ahead (the
  channel list and TV guide are in the options). How far: **Settings → Playback → Skip with Left/Right in the archive**,
  5 s to 5 min; the remote's rewind and fast-forward keys use it too (#53).
- **Movies & Series**: Left (also on the Movies tab) opens the menu (Search, TV, Sports, Movies & Series, Recordings,
  Settings) beside the groups, as in the TV guide; Back from Movies & Series returns to that menu, and a remote button
  can open Movies & Series (Settings → Remote buttons). From a viewer's email.
- **Dayı Player keeps its own event log** for bug reports: what played, the archive links it tried and the servers'
  answers, playlist and guide updates, errors (logins and links taken out). **Send logs** includes it: a phone's system
  log kept only minutes of other apps' noise (#31).
- **Send a report to the developer** (Settings → About) and a question after a crash, with an opt-in **Send crash
  reports automatically**; reports go through a small open relay (`report-relay/`) to the developer's private reports.
  Shown once the relay is running. What a report holds: [PRIVACY.md](PRIVACY.md).

### Changed
- **On by default** (most viewers never open Settings): favourite channels first in search, the Catch-up group, tidier
  channel names, matching guides more loosely, the best quality first in Sports, Continue watching on the Android TV
  home screen, the Speed and Download buttons for films and episodes. Earlier installs get them once; turn any off in
  Settings.

### Fixed
- **Search** found nothing for a channel that was there (a TV searching "ТНТ"): when the search index misses channels
  whose names match, it is built again and the search runs once more (#52).
- **TV guide**: a guide that spells a channel's id with other capitals in its programmes than in its channel list
  (common in guides merged from several files) showed no programmes for that channel, although it was linked
  (discussion #19).

## 0.7.6 — 2026-12-04

### Changed
- **Search** shows the channels found in columns of three instead of one long row, so a TV screen shows many more at
  once (#46).

### Fixed
- **Archive on EDEM links** (`/iptv/<token>/<id>/index.m3u8` with `tvg-rec`) played live TV: the server answers other
  archive file names with the live stream, so its own `?utc=` form is now tried first (#47).
- **A device whose clock isn't set** (one TV said March 2007) no longer empties the TV guide with an update: the guide
  stays as it is, and Settings → TV guide says the date is wrong (#51).
- **Send logs** now names each archive link tried and what the server answered, by file name and times only (no server
  address or login), to find why an archive doesn't play (#31).

## 0.7.5 — 2026-12-04

### Added
- **Sort favorites** (Settings → Playlists): My order, Name or Number (r/DayiPlayer).
- **Number favorites 1, 2, 3…** (Settings → Playlists, off by default): in Favorites the list counts from 1 and the
  remote's number keys pick from it (r/DayiPlayer).

### Changed
- **Moving through the groups** (channel list and TV guide) is smooth: a group's channels load once you stop on it for a
  moment, not for every group on the way; Right or OK loads it at once.
- **Sports**: the preview names its channel, and OK on it, or a second OK on the game playing, goes fullscreen; from
  Sports opened in the guide it went back to the guide.
- Phones: **one tap on the video opens the full menu** with the programme on now, Channels, TV guide and a new
  **Exit fullscreen** card, instead of a small row of buttons first (#48).
- TVs: the options open with **Channels, TV guide and a new Exit Dayı Player card** in view (the row no longer starts
  scrolled past them); Exit also gives touch screens in the TV layout a way out (#48, discussion #43).
- **Update guide now** shows how far it is (a percentage, or the programmes read so far) and keeps showing it when you
  leave Settings and come back, instead of offering to start another update (#44).

### Fixed
- Turning on **Match guides more loosely** or **Match guides by channel id only** no longer closes Dayı Player (#50).
- **Restoring a backup** no longer waits for every guide to download: the channels come back, the screens restart, and
  the guides and Movies & Series load in the background. Back closes the restore question on a TV, a restore cut short
  loads the playlists at the next start, and reopening Dayı Player from Recents no longer asks again (#45).
- **Movies & Series**: a focused poster no longer pushes its row's name under the featured title (#49).
- Rows of cards (Movies & Series, Sports, Search, film and person pages) no longer cut off the edge of the focused card.
- Android 9 TVs (Fire TV, Mi Box): a series with very many episodes no longer fails to show where you stopped in them
  (found on a TV emulator: that Android's database takes at most 999 values in one query).

## 0.7.4 — 2026-12-03

Everything new is **off until you turn it on** in Settings (or is a new choice in a menu), so nothing changes by itself.

### Added
- **Profiles** (Settings → Profiles): each person's own favourites, recent channels, Continue watching, My list and
  followed teams; *Who's watching?* when Dayı Player starts and from the side menu. A **kids profile** shows only the
  groups you choose, everywhere, and needs the PIN to leave it or to open anything but live TV, the guide, Search
  and Sports.
- **Rewind live TV** on any channel (Settings → Playback; keep 15, 30, 60 or 120 minutes): Dayı Player keeps the stream
  on the device while you watch, so you can pause and go back even where the provider has no archive.
- **Organise from your phone** (Settings → Playlists): hide, rename and move groups and channels, favourite channels
  and add a guide link from a phone on the same Wi-Fi with the TV's code; **copy the setup to another TV** (backup
  to the phone, restore there).
- **Downloads** (Settings → Recording): films and episodes, kept and played with the recordings; a stopped download
  goes on where it stopped.
- **Sports**: **best quality first** (4K, FHD, HD, SD by the names), **spoiler-free scores** (all games or the teams
  you follow), **Game details** (hold OK: goals and cards, line-ups, form, the league table), a **preview** of a live
  game while you choose, **Watch in multi-view**; **rugby**, **golf**, **NASCAR**, football's **lower divisions,
  cups and international tournaments** (pick them in Settings → Sports).
- **Multi-view: one big and three small**, with *Make main picture*.
- **Speed button** for films and episodes (0.5× to 2×).
- **Recording padding**: start early and end late by the minutes you choose (1 and 2 by default, as before).
- **Your own channel numbers** (hold OK → Change number): a taken number swaps, the number keys use them, and they
  stay through playlist updates and in backups.
- **Catch-up group** with every channel that has an archive; **Continue watching** in the Android TV home screen's
  Watch Next row.
- **Tidier channel names** (styled letters made plain, separator rows hidden), **match guides more loosely**, **guide
  time per channel**, *No guide* and what's on now in *Assign guide*, **Choose countries**, **What to load** per
  account (Live TV, Movies, Series).
- A **recovery word** for a forgotten parental PIN; a **crash report** kept for the next start (logins taken out, sent
  only if you choose).
- **Held Up/Down** scrolls the channel list and the guide smoothly, faster the longer it is held, and stops when you let
  go (yuxi1989, #35).
- Long programme titles wrap onto up to three lines in the guide's *This channel* list (#33).
- **Match guides by channel id only** (Settings → Playlists, off): for a guide made for your list, a channel gets a guide
  only by its `tvg-id`, never by its name (#19).
- **Try catch-up even when the playlist says nothing about it** (Settings → Playback, off): many servers keep an archive
  anyway; the guide's ↺, *This channel* and *Archive* follow it (yuxi1989, #39).
- Phones: **Play the last channel when Dayı Player opens** (Settings → General, off) resumes it upright, below the list
  (#42).

### Changed
- *Favorites from all playlists* is now called **Global favorites**, as short as the other groups (kilbonitz, Reddit).

### Fixed
- **Match refresh rate** now works on live MPEG-TS channels, which don't state their frame rate (Mi Box S, Reddit):
  Dayı Player measures it from the frames, also on boxes that drop frames.
- Going back in a short live rewind window jumped to live instead.
- CH± and the number keys no longer change the channel behind the channel menu (yuxi1989, #34).
- **The options menu and the channel list hide after 10 s** without a key by default (Settings → Appearance can keep them
  open); a phone's tap controls hide after 5 s unless paused (#42).
- **Multi-view's channel list** has a channel selected again on long playlists, so the remote can pick one (#38).
- Phones: turning off **Show the TV guide** also removes the TV guide tab and chip (#42).
- The **seek bar** of a channel you can rewind sits right above the channel info, not across the middle of the picture
  (phones held sideways).
- Catch-up on Huawei/ZTE links (most China IPTV lists) without a catch-up type: their `playseek` form is tried first
  (yuxi1989, #36).

## 0.7.3 — 2026-12-03

### Added
- **Fully customisable remote** (Settings → Remote buttons): every button can have its own action for a **press**, a
  **double press** and a **hold**. **Advanced mode** adds OK, the arrows and CH±, behind a clear warning. Holding
  **Back for 5 seconds** on any screen always brings the normal keys back, so nobody can lock themselves out. New
  actions: next / previous channel in the list, and **next / previous playlist**.
- **Favorites from all playlists**: one list with the favourites of every enabled playlist, next to Favorites (shown
  when you have more than one playlist). Each channel plays with its own playlist's settings.
- In fullscreen, **Left keeps going**: the channel list, the groups, then the other playlists. In the TV guide's
  groups, a **long Left** jumps straight to the other playlists at the end of the list.
- **Repeats as sources** (Settings → Playback, off by default): a channel listed several times (multi-source lists)
  shows once and plays its other links as sources; a **Sources** card picks a link, and a link that fails moves to
  the next one. **One number for repeats** (Settings → Playlists, off by default) (thanks to PR #26, #27).
- The **Archive** card has the guide's ↺ icon (GitHub #16).

### Fixed
- **Catch-up that played live** (EDEM and other providers whose archive arrives as a live-style list): it now starts
  at the programme's start (GitHub #16).
- `catchup="shift"` with a **`catchup-source` link of its own** (often on another server) uses that link, then the
  live link's form (GitHub #31).
- **Channel search** finds Cyrillic, Greek and accented names whatever the case typed (GitHub #32).
- **TV guide**: a programme the guide lists twice, a few seconds apart and once with a "." added, shows once (GitHub
  #29). Run Settings → TV guide → Update guide now to clean an existing guide.

## 0.7.2 — 2026-12-02

### Added
- **Archive** in the player options (channels with catch-up): opens this channel's programmes in the TV guide on the
  one that aired last, ready to play from the archive (GitHub #16).
- **Use TextureView for the video** (Settings → Playback, off by default): keeps the last picture on screen while
  switching, for TVs that flash green; tunnelling stays off while it is on (thanks to PR #28).

### Changed
- **Catch-up** plays a past programme as the finished recording it is, with its full length to seek in, when the
  server sends it as a live playlist (thanks to PR #23).
- The catch-up seek bar spans the programme the guide announced, with the time of day at both ends (thanks to PR #24).
- Holding Left or Right on the seek bar sweeps faster the longer it is held, instead of inching (thanks to PR #25).

## 0.7.1 — 2026-12-02

### Fixed
- **TV guide**: a channel named with a space before its number ("HBO 2", "Sport 1") now finds the guide's channel
  written without one ("HBO2", "Sport1"), and the other way round (GitHub #9, #19).
- **Catch-up links with TiviMate's `${(b)yyyyMMddHHmmss}` / `${(e)…}` templates** are filled in, in the device's own
  time, as those archives expect; `{local:…}`, `{localend:…}` and `{localnow:…}` do the same. The UTC forms are
  unchanged (GitHub #21).
- On slow TV boxes a menu that slides in (the channel menu) takes the focus reliably (thanks to PR #22).

### Added
- **Remote buttons**: Rewind and Fast forward can get their own action, and any button can **Exit Dayı Player**.
- **Restore a backup** on the first screen, after a reinstall or on a new TV (GitHub discussion #15).
- **Extra large** text and **Bigger channel logos** (Settings → Appearance), for reading from the sofa (discussion #20).
- Sports: Eredivisie, Belgian Pro League, Süper Lig and Saudi Pro League.
- Settings reopen on the section you used last (thanks to PR #22).
- **Close the PIN screen after** 30 s, 1 or 2 min without a key (Parental control): it goes back where it came from.

## 0.7.0 — 2026-11-30

### Added
- **Keep playing in the background** (phones and tablets; Settings → Playback, off by default): leaving Dayı Player or
  turning the screen off keeps the sound playing, with play/pause and stop in a media notification. Opening
  Dayı Player brings the picture back. Not on TVs.
- **Remote buttons** (Settings → Remote buttons): give the remote's extra keys (colour keys, Menu, Info, Guide, Record,
  Bookmark, Subtitles, Audio and more) your own action in fullscreen; Restore defaults puts them back.
- **Loading spinner on/off** and **Allow recording on/off** (removes Record from the player options and the guide).
- **Reminders**: choose how early they come (1–15 min), a countdown in the reminder, and Settings lists your reminders
  (OK cancels one).
- **Search**: recent searches under the empty field, Favorites first (setting), Movies & Series results, programmes
  you watched lately (OK replays one from catch-up when the channel has it), and a voice-search button where the device
  has a speech recognizer.
- **Channels and groups**: Remove from Recent, watch time in the channel menu, Reset order (channels and groups),
  Invert in the visibility and group managers, remove several favourites one after another, Show Favorites only.
- **Playlists**: turn a playlist off (kept, but not updated, switched to or used as a backup), move playlists up and
  down, and update a playlist when switching to it (setting).
- **TV guide**: order of added guide links (the higher one wins), Clear guide data, Channels without a guide (OK picks
  one by hand), and Programme descriptions off to save space on big guides.
- **Logos**: prefer the guide's channel logos (setting), and a logos folder whose pictures, named like a channel,
  replace its logo.
- **Parental control**: Stay unlocked for 10–120 minutes or ask for the PIN every time, and a one-minute pause after
  5 wrong PINs. Settings → General and Parental control now say that the PIN can lock Settings too.
- **Keep the channel playing in Settings** (Settings → General, off by default): a small picture beside the sections.
- **Playback**: prefer the software audio decoder, an audio passthrough switch (on as before; turn it off if a soundbar
  gives no sound), and a UDP proxy (udpxy) for udp:// and rtp:// channels.
- **Send logs** (Settings → About) for bug reports: links are cut down to their server name and logins are taken out.
- Opening a Dayı Player backup from a file manager offers to restore it (the PIN first when Settings are locked).
- Clear picture cache (Settings → Appearance).

### Changed
- The loading screen's channel count is translated.

## 0.6.3 — 2026-11-30

### Fixed
- **Screens looked too dark** with Animations turned off (Settings → Appearance): the guide, Movies & Series,
  Settings and other screens could stay at about 60 % brightness, because a screen's fade-in was cut short and
  never finished.
- **Phones: "Open last channel fullscreen on start"** now really opens it fullscreen (landscape); Back goes to the
  Live screen with the channel still playing. With "Show the TV guide" off, the Live screen starts on the channels
  instead of the guide it showed last time.
- **Phones and tablets: Manage Favorites, Reorder channels, group and option-card order** couldn't be changed
  without a remote. Tap an item to pick it, then ▲ / ▼ move it; tap it again to put it down.

### Changed
- Ready for F-Droid: F-Droid builds leave out the in-app updater (F-Droid installs the updates), and the APK no
  longer carries Google's encrypted list of dependencies.

## 0.6.2 — 2026-11-29

### Fixed
- **Series stayed empty** with some providers (XUI.one panels, for example), with the message "Expected a name but
  was STRING at path $[0].release_date". They send a series' year under two names, and Dayı Player stopped reading the
  list at the second one.
- **Films showed no description, cast or year** with the same providers, which send the plot and the cast under two
  names each. Series pages and episodes had the same problem.
- With a TMDB key, films got no details from TMDB either: TMDB sends a film's IMDb id twice.
- Subtitle search failed when one of the results came in two files (CD1 and CD2).

## 0.6.1 — 2026-11-29

### Added
- **Stalker portals**: add a portal with its address and the MAC address your provider registered (Welcome, or
  Settings → Playlists). Channels load in the portal's groups, and each channel asks the portal for a fresh link
  when it plays. For the TV guide, add your provider's XMLTV link in Settings → TV guide.

### Fixed
- Posters and backdrops loaded slowly with providers whose pictures are only on http: each one waited for a
  secure (https) attempt first. Dayı Player now learns which servers answer over http.

## 0.6.0 — 2026-11-29

### Added
- **Sports** in the side menu (and in Search on phones): the games on now and later today, found in your own TV
  guide. OK plays a game (with a choice when several channels show it); OK on a later game sets a reminder.
  - **Scores and fixtures, if you turn them on** (Settings → Sports, off by default): live scores, kick-off times and
    results for yesterday, today and tomorrow in the leagues you pick, with the channels that show each game
    (*SHOWING IT* when your guide names both teams, *MAYBE* otherwise). Hold OK on a game to follow a team: its games
    come first, under **My teams**.
- **Play from another playlist**: when a channel can't play, Dayı Player plays the same channel from one of your other
  playlists and says so ("Playing from …"). The channel list stays where it was. Settings → Playback can turn it off.
- **Multi-view counts your connections**: a tile no longer opens a stream that your provider account has no room
  for. It plays the channel from another playlist, or says the account is full.
- **Movies & Series for M3U links** from Xtream panels (…/get.php?username=…&password=…). The playlist stays M3U,
  with its channels and favorites as they were.
- **Continue watching keeps your series**: after the last episode you watched, the card offers the next one.
  **Hold OK** on a card to remove it (watching it again brings it back).
- **Still watching?** after three episodes in a row with no key pressed, before playing on all night.
- **Hide Movies & Series groups**: *Manage groups* is first in the groups (Left on the TV), with Hide all and Show
  all. Hidden groups leave the rows, the lists and search; your lists keep their titles.
- **App icon**: Settings → Appearance → App icon, eight to choose from (Classic, TV, Retro TV, Play, Satellite,
  Mono, Blue, Dark). The new icon shows once you leave Dayı Player.
- **Movies & Series on the TV: Left opens the groups**, as in Live TV; OK opens one.
- **Hold OK on a group** (the guide's groups, or the categories in the player) for its menu: rename, hide, lock,
  sort, Manage groups (#14).
- **Support Dayı Player**: Settings → About shows PayPal and UPI QR codes on the TV (buttons on phones).

### Fixed
- **Holding OK** on a channel opened its menu, and letting go picked the menu's first item (Add to favorites), so
  the menu closed at once (#14). The menu now stays open, and when it closes the channel you held is highlighted
  again. Holding OK on a film no longer pauses it as the controls appear.
- **Player options**: after you used a card (Audio, Subtitles, Sleep timer…), the row of cards jumped when you came
  back. It now stays where it was, on the same card.
- **Switching playlists**: Settings → Playlists has **Use this playlist** on the other playlists. Before, tapping a
  playlist did nothing and the only way was a chip at the very end of the groups.
- **Movies & Series**:
  - Series (and film descriptions) stayed empty with some providers: older panels send a notice before the data,
    or the list as an object instead of an array. Both now load. Films and series also load separately (one failing
    no longer stops the other), big lists get more time, and an empty tab says why, with **Try again**.
  - **Up** on the home went to *Watch now* instead of the row above.
- Settings → Option cards showed the **Record** and **Multi-view** cards as "option_record" and "option_multiview",
  in every language.
- Continue watching: leaving a film before it had started forgot where you had stopped; the row now shows what it
  knows at once, stays in view when new rows arrive above, and keeps the focus when you remove a card.
- A guide link that failed to update emptied its channels' programmes; they now stay until it loads again.
- Search showed channels (and their programmes) from groups you had hidden; it no longer does. The categories'
  *Search* and *Settings* are translated.

### Changed
- European Portuguese translation revised (thanks, Ricardo Simões, #13). New text is translated into all 40
  languages.

## 0.5.10 — 2026-11-27

### Changed
- **Left while watching opens the channel list**; Left again opens the categories (with Search and Settings), as in
  TiviMate. Before, one Left opened both, on the categories.
- The channel list is slimmer, and the categories column follows **Panel transparency** too (before, only the
  channel list did, so the setting seemed to do nothing).

### Fixed
- After a film or an episode played to its end, the next one opened closed straight away.
- **Sound behind Settings, Movies & Series**: live TV went on playing behind screens without the video. It now
  stops there and the same channel plays again, live, when you come back.

### Added
- **A new Movies & Series**:
  - **Home**: a large picture of the highlighted title at the top (until you move, recent titles take turns), with
    *Watch now* and *More info*; rows for Continue watching, Recently added, My list, Favorites and each group, with
    *Show all*. Search by name for films and series.
  - **Pages**: the provider's backdrop behind the details, **Trailer**, **My list** and **Favorite**; series show
    their seasons in a column and each episode with its picture, air date and description; **Go to episode** in long
    seasons.
  - **Show all**: sort by newest, A–Z or rating; series by genre. On the TV, the highlighted title's description
    shows beside the posters.
  - **Watching**: the next episode plays by itself (Settings → Player can turn it off); **Skip intro** once you mark
    where a series' intro ends; the sound and subtitles you pick are kept per film or series; **New episodes** on a
    series you watch.
- **Optional extras with your own free keys** (Settings → API keys, with a step-by-step guide; [docs/API_KEYS.md](docs/API_KEYS.md)):
  IMDb and Rotten Tomatoes ratings, the cast and their pages, **Top 10 today**, **Because you watched…** (TMDB and
  OMDb), and **subtitles from the internet** in the film player (OpenSubtitles). Nothing is sent without a key.
- **Easier with your phone**: on Add playlist and Settings → API keys, the TV shows a QR code, its address and a code.
  Scan it with the phone (same Wi-Fi) and send the login, a link, an M3U file or your keys; the playlist then loads.
- **Manage groups → Hide all / Show all**: for playlists with many groups.
- **Settings → Playlists → Don't load hidden groups**: channels in groups you hide (Manage groups, or hold OK →
  Hide group) are left out when a playlist loads, guide included. Much faster with very big playlists (tens of
  thousands of channels). Hidden groups stay in Manage groups; showing one again reloads the playlist. Off by
  default.

## 0.5.9 — 2026-11-26

### Added
- **Settings → Remote control → OK opens the channel list** (GitHub issue #10): OK while watching opens the channel
  list on the playing channel, as in TiviMate; hold OK or press Menu for the player options. Off by default.
- **European Portuguese** (Português, Portugal): thanks to Ricardo Simões (pull request #11). Choose it in Settings →
  General → Language; phones and TVs set to Portuguese outside Brazil use it by themselves (before, they showed
  English).

## 0.5.8 — 2026-11-25

### Fixed: This channel in the TV guide (GitHub issue #7)
- **This channel** listed the top row's channel, because the tabs sit above the top row. It now lists the channel
  playing in the preview.
- **Any channel's programmes:** hold OK on a channel in the guide and pick **Programmes**.

### Added
- **Settings → Remote control → Swap channel up and down**: Up and CH+ go to the previous channel, Down and CH− to
  the next. Off by default.
- **Settings → Appearance → Groups list → Manage groups**: show, hide and reorder groups (also in a channel's menu,
  hold OK).

## 0.5.7 — 2026-11-24

### Fixed
- **Settings on TV**: the last section, **About**, showed as a blank row. On a TV screen the list of sections didn't
  fit, and the last one got no room for its name. The list now scrolls to whichever section is selected.

### Also
- A 60-second video shows Dayı Player: on the [website](https://ozdek.github.io/dayi-player/#video) and at the top of the
  README.

## 0.5.6 — 2026-11-24

### Fixed: guide gone after an update (GitHub issue #9)
- When several guides know a channel, the one with programmes for it now wins over one that only names it. Since
  0.5.2 Dayı Player reads every guide link a playlist lists; a playlist's own guides come first, so one that named the
  channel but had no programmes could take it from the guide you added ("No EPG", channel logos gone).

### Fixed: archives and doubled programmes (GitHub issue #7)
- Archives a playlist states **for all its channels** on its first line (`#EXTM3U catchup="…" catchup-days="…"
  catchup-source="…"`) and archive **days without a type** (`tvg-rec="3"`, `timeshift="3"`) now count. With days
  only, the link decides: Xtream links use Xtream's archive, Flussonic-style links Flussonic's, others the common
  `?utc=` form (tried in turn). `tvg-rec="0"` keeps a channel out of the playlist's archive.
- Guides that list every programme twice (once with a "." added) show it once.

### Fixed: phones held upright (GitHub issue #8)
- **Open last channel fullscreen on start** (Settings → General) plays the last channel on the Live screen too, in
  the video on top.
- **Picture-in-picture when Home is pressed** (Settings → Playback) works from the Live screen too.

## 0.5.5 — 2026-11-23

### Added: any channel's programmes as a list on phones (GitHub issue #6)
- **Tap a channel's logo** in the channel list to see that channel's programmes below the video, while the channel
  you watch keeps playing. A tap on the rest of the row still plays the channel, as before.
- The **long-press menu** has **Programmes** too.
- In the list, a tap on what's **on now** plays it (or **Watch** at the top); the other programmes open their card:
  watch what aired from the archive (↺), or set a reminder or record what's coming.

## 0.5.4 — 2026-11-23

### Fixed (GitHub issue #4)
- **Screen saver while watching**: the screen now stays on whenever something plays, on every screen (full screen,
  the TV guide, search, multi-view, films, the phone's Live screen). Before, only the full-screen player and the guide
  kept it on, so the screen saver could start on other screens while a channel played. While paused it may start, as
  Android TV asks of apps.
- **TV guide**: after moving back (or ahead) in time, **Back** returns to the programme on air instead of offering to
  exit.

## 0.5.3 — 2026-11-23

### Added: watching while browsing and searching (GitHub issue #5)
- **Phones**: below the video, switch between **Channels**, **This channel** (its programmes: what aired, with ↺ to
  watch again from the archive, what's on and what's next) and the **TV guide**. The video keeps playing; the
  bottom bar's TV guide opens the guide right there, and a channel's logo in it plays that channel above.
- **TV**: in the guide, Up on the top row reaches **TV guide · This channel**; This channel lists the channel's
  programmes (OK plays, what aired from the archive; long OK: remind, record). The remote's Guide key switches to
  it too, where the TV passes that key on. Back returns to the timetable.
- **Search** keeps the playing channel in view (on top on phones, beside the title on TV). A result plays there
  and the search stays open; the channel already playing takes you back to watching.

## 0.5.2 — 2026-11-23

### Fixed: programme archives, part 2 (GitHub issue #4)
- Channel names in **Cyrillic, Greek and other alphabets** find their programmes in the guide when the playlist has
  no `tvg-id`. Before, Dayı Player only compared Latin letters, so every "… HD" name looked the same ("НТВ HD" showed
  another channel's programmes, or none).
- New setting, off by default: **Settings → Remote control → Left goes back to aired programmes**. In the TV guide,
  on channels with an archive, Left then moves to programmes you can watch again (↺); hold Left for the groups.
  Without it, hold Left or press Rewind to go back in time, as before.

### Fixed: playlists with several guide links
- When a playlist's header lists several guide links (`x-tvg-url="a, b, c"`), Dayı Player now reads all of them, each
  channel's programmes once. Before, only the first link was read: the Free-TV playlist, for example, got
  programmes for its Albanian channels only. A link that fails no longer stops the others.

## 0.5.1 — 2026-11-22

### Fixed: programme archives (GitHub issue #4)
- **Flussonic** archives (`catchup="flussonic"` or `"fs"`) play whatever the channel's link looks like. Servers name
  their archive links differently, so when one is refused Dayı Player tries the next.
- The guide goes back **as far as the archive does** (`catchup-days`, up to 14 days) instead of one day.
- Programmes that aired **stay in the guide** after a refresh, also when the provider's guide no longer lists them.
- **Past half hours without programme information** can be played from the archive too.
- Playlists reload **once after an app update**, so what a new version reads from them works right away.

## 0.5.0 — 2026-11-21

### Added: DRM-protected channels (GitHub issue #3)
- Channels protected with **Widevine**, **ClearKey** or **PlayReady** now play when your playlist describes them
  with Kodi-style `#KODIPROP` lines (before or after `#EXTINF`):
  - `inputstream.adaptive.license_type` = `com.widevine.alpha`, `clearkey` / `org.w3.clearkey` or `com.microsoft.playready`
  - `inputstream.adaptive.license_key` = a licence server (`https://…|Header=value&…`), or ClearKey keys
    (`kid:key`, several separated by commas, or JSON)
  - `inputstream.adaptive.manifest_type=mpd` for DASH links without ".mpd"; `inputstream.adaptive.drm_legacy` works too
- **DASH (.mpd)** streams play, with or without DRM.
- When a channel's licence or keys are refused, Dayı Player says so clearly instead of "Playback stopped".
- Dayı Player unlocks channels only the way the playlist says (the provider's licence server or its keys), through
  Android's own DRM; nothing is bypassed.

### Good to know
- Protected and DASH channels can't be recorded.

## 0.4.1 — 2026-11-20

### Phones and tablets
- Menus and choices now open as **bottom sheets**: the long-press menu on a channel, the player's choices (audio,
  subtitles, display, sleep timer…), rename and group dialogs, the PIN pad, reminders and the update offer.
  Drag the handle down, tap above the sheet or press Back to close it.
- **Fixed**: Back on the long-press menu closed Dayı Player instead of the menu.
- The phone's long-press menu starts with the channel (Search and Settings are in the bottom bar).

TVs are unchanged.

## 0.4.0 — 2026-11-20

### Added
- **Catch-up**: on channels whose provider keeps an archive (Xtream accounts, or M3U playlists with `catchup`),
  programmes that already aired show ↺ in the TV guide; OK plays them. Options → *Back to live* returns to the channel.
- **Movies & Series** (Xtream accounts): posters by group, Continue watching, details, seasons and episodes. Films and
  episodes carry on where you stopped. TV: guide → side menu → *Movies & Series*; phones: the *Movies* tab.
- **Recording**: record the channel you are watching (Options → *Record*) or a programme from the TV guide
  (long-press OK → *Record*), to the device or a USB drive. *Recordings* (guide side menu, or Settings → Recording)
  to watch or delete them; a REC badge shows while the channel on screen records.
- **Multi-view**: up to four channels at once (Options → *Multi-view*). The selected one has the sound; Back shows it
  fullscreen.
- **Parental control**: a PIN locks the channels and groups you choose (long-press → *Lock*), and Settings if you
  want. Settings → Parental control.
- **Reminders**: *Remind me* on programmes still to come (guide menu, a phone's programme card, Search); when it
  starts, Dayı Player offers to switch to it.
- **Search** now also finds programmes later this week and ones you can still watch from the archive.
- **TV guide time offset** for guides in the wrong time zone: Settings → TV guide → a source → −1 h / +1 h.

### Good to know
- Recording and multi-view each use one of your provider's connections while they run.

## 0.3.3 — 2026-11-20

### Added: channels on the Android TV home screen (GitHub issue #2)
- Your Favorites and Recent channels now appear as rows on the Android TV home screen (Android 8.0 and newer).
  Pick a channel there and Dayı Player opens fullscreen on it.
- The Favorites row is added by itself. Android TV lets an app add only one row automatically, so turn on the
  Recent row once: home screen → Customize channels → Dayı Player → Recent.
- The rows follow the active playlist and update as you add favourites and watch channels.
- Fire TV and phones have no such rows, so nothing changes there.

## 0.3.2 — 2026-11-19

### Added: seek bar
- Films and series in your playlist, and live channels whose provider keeps a rewind window, now show a seek
  bar with the time played and the total length (live: how far behind live, and a tap on "Live" goes back).
- Phones and tablets: tap the video for the controls, then drag the dot, tap anywhere on the line, or use the
  10-second back and forward buttons.
- TV: in the options (Down), press Up to reach the seek bar, then Left/Right to move 10 seconds. The remote's
  rewind and fast-forward keys also move 10 seconds.
- Ordinary live channels can't be moved through, so they show no bar.

### Fixed
- A film paused for a while carries on from where it was (it used to start again from the beginning), and a
  film that reconnects after a network hiccup keeps its place.

## 0.3.1 — 2026-11-19

### Fixed on phones and tablets
- Tapping a text box now opens the keyboard everywhere (adding a playlist, Search, Settings). Before, taps on
  text boxes did nothing.
- The M3U link, Xtream Codes and Local file screens fit a phone: the explanation on top, full-width boxes below.
- The screen moves up above the keyboard, so the box you type in stays visible.

### Added
- A Paste button at the end of every text box on phones and tablets: copy a playlist link or login, tap Paste.

## 0.3.0 — 2026-11-19

### Added: phones and tablets (GitHub issue #1)
- Dayı Player now works with touch. Taps, long-presses and scrolling work on every screen, with haptic feedback.
- The right layout is picked automatically: TV, phone or tablet, and again whenever the device is turned.
- Phones held upright: the video on top, what's on now, the groups as chips, the channel list, and a bottom
  bar with Live, TV guide, Search and Settings. Turn the phone (or tap Fullscreen) for fullscreen video.
- A touch TV guide: drag sideways through time, scroll through channels, tap a programme for its details and Watch.
- Every player option (audio, subtitles, display, zoom, quality, sleep timer…) is one tap away with Options.
- Tablets: upright they use the phone layout with what's on next beside each channel; sideways they use the
  TV layout, with touch.
- Settings on phones: a list of sections, each opening full width.
- Gesture navigation and three-button navigation both work: the app draws edge to edge and keeps clear of the
  system bars and camera cut-outs; fullscreen video hides the bars.

### Unchanged
- The TV app: same screens and remote keys. The TV test suite still passes.

## 0.2.5 — 2026-11-19

### Added (requested by viewers)
- Settings → Remote control → Left / Right change channel: Left and Right switch to the previous and next
  channel while watching. The channel list and groups are then on OK → Channels. Off by default.
- Settings → General → Show the TV guide: turn it off and Dayı Player opens fullscreen, Right and the Guide key
  open the channel list, the TV guide card is hidden and Back leaves the app. On by default.

### Changed
- The "Always highest quality" setting is now translated into all 40 languages.

## 0.2.4 — 2026-10-29

### Fixed — your data
- An empty answer or an error page from the provider no longer wipes the playlist: channels, hidden/renamed
  channels and favourites are kept and the error is shown. Xtream without its group list keeps the groups.
- "Change details" after a failed edit no longer deletes the playlist.
- A failed restore changes nothing (it used to leave the app empty); backups from newer versions restore.
- Editing a playlist while it updates is no longer undone. Deleting a playlist always finishes.
- Channels assigned to a guide by hand now get their programmes, also after a restore.

### Fixed — playback
- A stream the provider closes is reconnected (it used to freeze on the last picture).
- A short error no longer locks a channel onto a link that doesn't work; "Try again" starts fresh.
- A playlist update no longer undoes a working .ts/.m3u8 choice.
- Pressing Home during a channel change no longer starts sound behind the home screen.
- The sleep timer no longer closes the app the next time it opens.
- Fast CH+/CH- presses land on the right channel; CH+/CH- follow the group picked in the guide.
- Pause during "Reconnecting…" stays paused. A failed save (storage full) no longer crashes the app.

### Fixed — remote and focus
- The channel list keeps the focus after choosing a group without the playing channel.
- The guide has focus on an empty group (no favourites yet, Recent cleared).
- Right or Back straight after moving to a group shows that group; switching playlist starts on All channels.
- A renamed custom group keeps its place; a deleted one falls back to All channels.
- The focus comes back after closing the update dialog.

## 0.2.3 — 2026-10-29

### Changed
- The channel selected with Up/Down in the guide has a big yellow frame around its name and programmes,
  and its name turns yellow, so it is noticed at once. The playing channel's outline is a lighter green.

### Fixed
- Pressing Back from the side menu no longer switches the guide to Favorites; it returns to the group you were on.

## 0.2.2 — 2026-10-24

### Added
- Settings → Playback → Always highest quality (on by default): the best stream quality the TV supports.
  Turn it off for automatic quality that follows your connection.

### Faster
- Moving through the guide on a Fire TV: about 46 ms → 14 ms per frame (libraries compiled ahead of time).
- Logos already saved on the TV are not loaded again at start; missing ones load later, a few at a time.
- No more stutter 5 s after each channel change (watch history no longer reloads the channel lists).
- Zapping and browsing groups no longer redraw every screen; the start-up guide refresh waits 45 s.

## 0.2.1 — 2026-10-24

### Changed
- The groups column (Left in the guide) sits beside the guide and pushes it right, instead of covering
  the channels.
- Moving through the groups shows each group's channels right away, in the guide and in the player's
  channel list; no OK needed.

### Fixed
- Xtream groups now show in the provider's category order (as the provider lists them), not in the order
  their first channel appears. Update the playlist once to apply it.

## 0.2.0 — 2026-10-24

### Added
- Updates inside the app from GitHub Releases: daily check (can be turned off), "Check for updates" in About,
  download with progress, install; "Later" skips that version. Fire TV gets a hint for allowing installs.
- Backup and restore (Settings → Other): playlists with logins, favorites, recent, own groups, channel choices,
  guide links and settings, saved to `Download/Dayı Player`; restore from the list or any file.
- Automatic TS ↔ HLS fallback when a channel fails, remembered per channel for the session.
- Baseline profile: cold start on a Fire TV went from about 0.69 s to about 0.49 s.

### Fixed
- Pressing Install in the update dialog no longer changes the channel behind it.

## 0.1.0 — 2026-10-24

First public release, by Amit Kumar. Fork: Dayı Player by ozdek.

### Playback
- Media3 engine with hardware decoding, software fallback, auto-reconnect and clear error messages.
- FFmpeg audio decoder for AC3 / E-AC3 / DTS.
- One shared video surface: no black flash between fullscreen and the guide; the picture glides between them.
- Player options on OK: Channels, TV guide, Pause / Back to live, Audio, Subtitles, Display, Zoom, Quality,
  Audio sync, Stats, Sleep timer, Favorite, PiP, Other player, Channel options, Search, Settings.
- Subtitles on by default for English channels, off for Hindi and other channels (switchable).

### Guide and browsing
- TV guide with live preview, minutes left, empty slots shown as "No information", the playing channel marked
  in green, a clock-following focus, and an automatic refresh when the provider's guide runs out.
- Groups column with icons and counts, side menu, channel list, favorites, recent, own groups, search.
- Opens on the last group used; nothing plays until you press OK.

### Organising, playlists, look
- Long-press menus, hide/rename/reorder, names editor, sort modes, manual guide links.
- M3U, Xtream Codes and local files; playlist updates on start / daily / weekly / monthly.
- Modern TV design, 12 accent colours, font sizes, clock options, 40 languages.
- About screen with the author and a legal notice.
