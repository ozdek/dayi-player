# Changelog

All notable changes to Dayı Player. Versions follow `versionName` in `app/build.gradle.kts`.
0.9.70 and earlier are in [CHANGELOG-ARCHIVE.md](CHANGELOG-ARCHIVE.md).

## Unreleased

## 0.9.87.6 — 2027-01-02

Everything since 0.9.87.5.

### Changed
- The exit window is smaller, with smaller text, on TV, phone and tablet.
- Settings > Playlists: each playlist is now one compact line. Press OK on it for its buttons (update, on/off, edit and so on), which are now small and side by side.
- Sports looks for a match's channels in all your playlists, not just one (unless you pick one in Settings → Sports).
- With Sports scores on, the channels are looked up shortly after the app starts, so there is less waiting when you open Sports.

### Added
- "Choose a channel" for a match lists the channels the app recognised first, and "All channels" lets you pick any channel from any playlist.
- The channel you choose for a match is remembered until a few hours after it starts.

## 0.9.87.5 — 2027-01-01

Everything since 0.9.87.4.

### Changed
- Settings: every card on the first screen is the same size, and About and help comes last.

### Fixed
- Live TV stuck loading with "Rewind live TV" on, until the channel was changed.
- Back from live TV, the menu has all its entries at once instead of a few first and the rest a moment later.
- A TV guide update that never finished on slow boxes, which also held up channel changes.
- The app closing with very big guides or very long playlists.
- Slow motion that never ended on a box a little too slow for a channel.
- Rewind mixing in the channel you just left after quick channel changes.
- Stalker portals that stop after a day or show no channels.
- Channels ending on damaged Dolby Digital sound: the damaged parts are now left out.
- Live channels and recordings that stop with some providers.
- The TV staying in HDR or Dolby Vision in the menus after a film.
- A player that is only slow to start being taken for a stuck one, and broken pictures after some channel changes.

## 0.9.87.4 — 2027-01-01

Everything since 0.9.87.3.

### Added
- Simkl rows on the home page: your Plan to watch films and series, and what is trending on Simkl this week (films, series, anime). Turn them on in Settings → Menus → Home page sections. They show the titles your playlists have; trending needs no Simkl account.
- More ratings on a film's or series' page: Metacritic (with your OMDb key), and TMDB's score beside IMDb's.
- A free MDBList key (Settings → API keys) adds Rotten Tomatoes' audience score, Letterboxd and Trakt ratings.
- Descriptions, genres and cast can be in another language than the app: Settings → Films and series → Language of film and series information.

### Changed
- The Dayı Player logo at the top left of the home page is bigger, on TVs, phones and tablets.

### Fixed
- On TVs, going back up the home page one press at a time now reaches the big banner with Up.
- The TMDB rows on the home page appear sooner: the last ones show at once and refresh behind, and a failed connection is tried again instead of leaving the page empty.
- In a full top bar, the name "Ask Dayı Player" no longer pushes the other icons aside.

## 0.9.87.3 — 2026-12-31

Everything since 0.9.87.2.

### Changed
- Films and Series on TVs and tablets no longer have the "All" button at the top. To leave My list, press it again or press Back.

## 0.9.87.2 — 2026-12-31

Everything since 0.9.87.1.

### Changed
- **Picking playlists for films and series now works like Live TV.** Open **Groups**: the button above the list of groups shows which playlists are in use, and you tick the ones you want there. On TV, phones and tablets.
- **The row of group buttons on the "Show all" page of Movies and Series is gone.** Groups are picked from **Groups**, where **All** and **Recently added** are too.
- **Films and series no longer turn the screen sideways on phones and tablets.** They play the way you hold the device, upright too. The new button next to Close turns the screen.

### Fixed
- **The buttons of the "What's new" window are no longer cut off on TVs.** A long list now scrolls (Up and Down) and the buttons stay whole.
- **Back on Movies and Series puts the page where it was.** Coming back from a title, the page could stand a little off, with the row's name cut at the top.

## 0.9.87.1 — 2026-12-31

Everything since 0.9.87.

### Added
- **A backup before every update.** When you press Install on a new version, everything you set up is first saved to **Download/Dayi Player** (playlists, favourites, channel changes, film progress and settings). If an update goes wrong, restore it in **Settings → Backup** or on the first screen. The last two are kept. This starts with updates made from this version onwards, and only for updates installed from inside the app.
- **EuroLeague in Sports.** Games, scores, the table and your team's season, from the EuroLeague's own data, on TV, phones and tablets. It is on by itself in Türkiye, Spain, Greece, Italy, France, Lithuania, Serbia and Israel; if you picked your leagues yourself, or live elsewhere, turn it on in **Settings → Sports → Leagues**.
- **Eight more logos to choose from** (Settings → Look and start-up → Theme and background → App icon), including blue and gold rings. The one you pick changes the app's icon, the TV banner and the logo inside the app. The classic logo stays the default. On TV, phones and tablets.
- **Stalker portals show when the subscription ends**, in Settings → Playlists, when the portal says so.
- **Only games my channels show** (Settings → Sports): leaves out games none of your channels shows; results stay. Off unless you turn it on.
- **Whole pictures for the video decoder** (Settings → Playback → Advanced): `.ts` channels hand the video decoder each picture in one piece, which may cure jerky pictures on some boxes. On by default; turn it off if a channel that played well no longer does.

### Changed
- Holding a Continue watching card (OK on the remote, or a long press) now opens the same menu on TV, phone and tablet, from the home page too: go to details, play from the start, mark as watched (also at Simkl) or remove.
- **A simpler Live screen on upright phones and tablets.** Below the video there are now just **Groups** and **Search**. The row of groups that slid sideways, the playlist button and the Channels, This channel and TV guide buttons are gone. Choose a playlist in **Groups**, open a channel's programmes with the arrow on its row, and find the TV guide in the menu bar. Back returns to the channels.
- **A calmer Settings screen.** Related pages are now one page each (21 instead of 28): Groups and channel list, Channels, logos and numbers, Audio and subtitles, Catch-up and recordings, Theme and background, Menus and search, Connected services and AI. Every setting is still there, and the search still finds the old page names. On TV and tablets the five subjects are down the left, with the everyday pages as cards and the rest one line each. On phones each subject is one list.

### Fixed
- With "Start Dayi Player when the TV turns on", a slow TV no longer freezes the app for some seconds right after start-up.
- **Movies and Series:** on slow devices, the “Continue watching” and “Recently added” rows could end up out of sight above the categories. The page now stays at the top and shows them.
- On a TV, the card you return to with Back could be left without its highlight. It is now marked as usual.
- On a phone, the account window could sometimes open without your playlists and buttons.
- **A damaged database no longer takes every playlist with it.** Playlists, favourites, groups and watch progress are saved first and come back at the next start.
- **Recordings** on channels whose server sends each viewer to its own address no longer stop within seconds; a dropped first connection is tried again; a Stalker channel no longer records nothing.
- **Frozen or missing picture:** a new decoder is tried before the slower software one, a stuck decoder no longer holds up the next channels, and HLS channels that played sound only now show a picture.
- **Fewer channels end with an error:** timeouts, an unreadable sound track and "This device can't play this channel" mid-stream now reconnect.
- **Crashes and freezes** on very big playlists, when the guide opened or updated, and in search.
- **Deleted playlists came back** after a restart with very big playlists.
- **Guides** with a relative address in the playlist, or times written with a colon, now load.
- **Films** match the screen's refresh rate too, and no longer start over when the player is rebuilt. A long rewind of live TV no longer jumps back to live.
- **Lists:** typed channel numbers, assigning a guide, Up on the first channel, looping groups and hiding a channel work as they should.
- **Phones:** sheets no longer cover the video or hide the status bar, and programme details are no longer squeezed.
- **Updates:** a broken download goes on where it stopped, and a failed one says so.
- Also: Sync on a fresh install asks for the code once, Dropbox links load as playlists, the AI assistant explains its errors better, and more small fixes.

## 0.9.87 — 2026-12-31

Everything since 0.9.86.7.

### Added
- **You can arrange the home page** (Settings → Appearance → Home page sections): turn each section on or off and move it up or down. On TV, phones and tablets.
- Home page rows from TMDB, off until you turn them on: trending today, films in cinemas, popular and top rated films and series, and series on air. You can also add your own public TMDB list by its link (on TV, from your phone with a QR code). The rows show the titles your playlists have, and need a free TMDB key.
- **You choose what is in the top and the bottom bar.** On TV, phones and tablets, buttons can move between the top bar and a bar at the bottom, and the top ones can sit on the left, in the middle or on the right (on phones this is the home page). Nothing changes until you move something.
- Settings → Menus and groups → **Button order** orders every button of each bar: the top menu, the round buttons at the top and the bottom bar.
- Settings → Menus and groups → **Weather and date** puts the weather and date at the top or the bottom of the page, and **Weather and date side** on the left or the right.
- **Phones and tablets get the programme list beside the channel list.** Tap the › (or the logo) beside a channel to see its programmes without switching to it, and tap an aired one to play it from the archive (channels with catch-up). Tap a later one for a reminder, hold one for its description.
- **Films and series: holding Left or Right now runs through the film.** The longer you hold, the faster it goes, and it jumps there when you let go, instead of getting stuck on the way.
- New switch under Settings → Menus and groups: "Show the TV guide" hides the TV guide from the top and bottom bars, and you can still open it from live TV. The old switch that turns the guide screen off altogether is now called "Use the TV guide screen".

### Changed
- TV and tablets: the top menu bar (and the bottom one, if you use it) is shorter.
- On phones, the bottom bar now floats over the page like a pane of glass, as the top bar does on the TV.
- The menu bars now show the selected icon by its colour alone, with no box or frame.
- Leaving Dayı Player now asks in a new window in the middle of the screen, with Yes and No side by side.
- With two or more playlists, film and series groups now carry the short playlist mark, as channels do.
- The account button has a new icon, a list with a play mark.

### Fixed
- Search no longer freezes while showing many matching channels. It now draws only the channels on screen, which matters most with several playlists on a slow TV box.
- On phones and tablets, Back on Series, Films, Radio and the other menu pages now goes to the home page, and one more Back asks whether to leave. Before, it went to Live TV and the next Back could close Dayı Player without asking.
- On the Movies and Series pages, "Watch now" and "More info" now open the title the banner is showing, not the one it showed first. The home page's "Watch now" too.
- The banner's picture is no longer drawn twice while it loads.
- Wide banner pictures are no longer cut off at the top.

## 0.9.86.9 — 2026-12-30

Everything since 0.9.86.8.

### Added
- On phones you can choose which buttons are at the top of the home page and which are in the bottom bar, and put the top ones on the left, in the middle or on the right (Settings → Appearance → Menus and groups).
- TV and tablets have the same choice: any entry of the top bar, Search, Settings and the account too, can move to a bar at the bottom, and the top bar can be kept together on the left, in the middle or on the right. Nothing changes until you move something.
- **Phones and tablets get the programme list beside the channel list.** Tap the › (or the logo) beside a channel to see its programmes without switching to it, and tap an aired one to play it from the archive (channels with catch-up). Tap a later one for a reminder, hold one for its description.

### Changed
- Leaving Dayı Player now asks in a new window in the middle of the screen, with Yes and No side by side, the same on TV, phones and tablets.
- The menu bars now show the selected icon by its colour alone, with no box or frame, on the TV, tablets and phones.

### Fixed
- On the Movies and Series pages, "Watch now" and "More info" now open the title the banner is showing, not the one it showed first. The home page's "Watch now" too.
- The banner's picture is no longer drawn twice while it loads.
- Wide banner pictures are no longer cut off at the top.

## 0.9.86.8 — 2026-12-30

Everything since 0.9.86.7.

### Changed
- On phones, the bottom bar now floats over the page like a pane of glass, as the top bar does on the TV, and the page you are on is marked with the same highlighted box.
- New switch under Settings → Menus and groups: "Show the TV guide" hides the TV guide from the top and bottom bars, and you can still open it from live TV. The old switch that turns the guide screen off altogether is now called "Use the TV guide screen".
- With two or more playlists, film and series groups now carry the short playlist mark, as channels do. It follows the setting "Playlist abbreviation beside channel names".

## 0.9.86.7 — 2026-12-30

Everything since 0.9.86.6.

### Fixed
- On Movies and Series, the large picture at the top now also follows the title highlighted in Continue watching (TV and tablets).
- On Movies, Series and the film and series pages, the picture now reaches up behind the top menu, as on the home page (TV and tablets).

### Changed
- **A Genres button on Films and Series,** beside Groups and opening the same way: drama, comedy and the rest with how many titles each has. It takes the place of the row of genre chips. TV, phones and tablets. If your provider gives a film's genre only film by film, the list offers to collect them.
- **One search for everything.** Films and Series no longer have a search box of their own: use Search, which also finds films and series. On phones a magnifier sits beside the Groups and Genres buttons.
- On TV and tablets, the icons in the top bar now sit exactly in the middle of the bar, with the name below, and the selection box goes around both.
- On TV and tablets, the top bar now follows the theme like the round buttons beside it, for example as glass in Liquid glass.
- **More radio stations fit on the screen.** The station list has thinner rows, and the sources, the country and the search sit on one line. On phones the player is now a small card above the list; its full screen button opens the pictures, with Stop and the visualiser choices. TV and tablets keep the list beside the player.
- On phones, only the home page keeps the round Search, Settings, account and assistant buttons at the top. Other pages have no top row, and Live TV shows its name instead (with the home page turned off, the buttons sit beside it). The bottom bar is now see-through like those buttons.

## 0.9.86.6 — 2026-12-29

Everything since 0.9.86.5.

### New
- **Continue watching follows Simkl.** With Simkl connected, the next episode is the first one you haven't watched there, whichever app or device you watched on. A newly aired episode that your playlist adds shows up as the next one, and a film you finished elsewhere leaves the row. A film or episode you paused elsewhere resumes at that place (Simkl keeps it for 7 days on free accounts, 30 with PRO and 90 with VIP; a place the app has seen once stays on your device after that). Series and film pages offer the same. TV, phones and tablets.
- **Player layout, anywhere on the screen.** Settings → Player layout now places each item at the top (left, centre, right), at the left or right side, or in the bar, the same way for live TV and for films and series. Move items on a drawing of the screen with the remote or your finger, choose their size, and copy the layout from one player to the other. On phones and tablets the live info bar moves to the bottom once something is placed around the screen.

### Changed
- **Trakt support is removed.** It allowed only one device at a time, which was confusing. Simkl stays and works as before; a Trakt sign-in kept on the device is deleted.
- **Back from live TV goes straight to the home page.** Back on the guide's group list now opens the home page with the home button selected on the top bar, without stopping on the guide's button first. If the home page is turned off, it goes to the top bar as before.
- **The radio uses less battery on phones and tablets.** With a station on, the screen now turns off as usual and the sound goes on, also with "Keep playing in the background" off. The radio's background video now starts off; you can turn it on under Radio in Settings.
- **A new top row on phones.** Every page now has Search, Settings, your account and the assistant at the top, with the weather and the date. The bottom bar is now a rounded bar that holds only the sections. In Settings, its order is now called "Menu order" on phones.
- **Opening Sports, Radar or Search no longer starts a channel by itself.** A channel that is already playing still shows there. TV, phones and tablets.
- **A bigger picture in Sports on tablets.** Held sideways, the picture grows with the screen.

### Fixed
- **Sports on an upright tablet shows the live picture again,** across the top of the page and on a game's own page.
- **Back on the home page leaves the app on phones and tablets.** It no longer opens live TV first. If "Confirm before exiting the app" is on, it asks first.
- **XGIMI projectors: a try against restarts when changing channels.** Each channel now opens the picture decoder afresh, and quick changes wait up to 1.5 seconds. Changing channels can be a little slower there. We could not test it on such a projector.
- **If a device restarts while you watch, the log now says so.** Send the log afterwards (Settings → About): it shows when it happened and which channel was opened last.

## 0.9.86.5 — 2026-12-29

Everything since 0.9.86.4.

### Changed
- **A compact account window.** "My account" (the button at the top) now shows each playlist in two lines: connection and connections in use, what it holds and when it expires. "All playlists" at the top shows live TV, films and series from every playlist at once, and "Add list" and "Edit lists" take you straight to the playlist settings.
- **Searching is faster, mostly on big playlists.** A channel name that only a few channels have is found much sooner. On the Movies and Series pages the search now waits until you pause typing and looks only through the page you are on. On the Search page the guide no longer waits for films and series. Channels there appear sooner after you stop typing. Films and series are also found sooner; for that the app takes a little more storage (about 8 MB with 200,000 titles).
- **The app takes less space.** Programme descriptions in the guide are now kept only for yesterday, today and tomorrow. Other days still show the titles, and their descriptions arrive with a later guide update. With a big guide this frees a good part of the app's storage after the next guide update.
- **Deleting a playlist sent from your phone also deletes its file.** Files left behind by playlists deleted earlier are cleared away when the app starts.
- **Films play with less going on behind them.** With a large library, the search for other copies of titles now waits while a film or episode is playing, and carries on when you leave it. TV, phones and tablets.

## 0.9.86.4 — 2026-12-29

Everything since 0.9.86.3.

### New
- **Double tap to skip on phones and tablets.** Tap twice on the right side of the picture to go 10 seconds forward, or on the left side to go back. Keep tapping to go further. It works in films, series, recordings and the archive, and on live channels that can be rewound.

### Changed
- The buttons of the film and series player now use the same filled icons as the menus.

### Fixed
- Settings → Order of the top bar now works as it shows: it lists the bar's own entries in their order (Home can be moved too), Live and TV guide separately, and no longer offers Search or hidden sections on a TV or tablet.
- Stalker portals: channel logos that the portal gives as a file name only now show. Refresh the playlist once.

## 0.9.86.3 — 2026-12-29

Everything since 0.9.86.2.

### Fixed
- **Films and series banner buttons.** The words in "Watch now" and "More info" are no longer cut off at the bottom on TV screens with little room above the posters.

## 0.9.86.2 — 2026-12-29

Everything since 0.9.86.1.

### Added
- **Choose the buttons of the live player.** Hold OK on a button (hold it with a finger on a phone or tablet) to move it under "More", add it to the bar, move it left or right, or hide it. Settings > Remote and touch > Player buttons shows the bar, "More" and the hidden ones together, where you can carry buttons between them.

### Changed
- **Settings are grouped by subject.** The columns are now Channels and guide, Player, Films, sports and radio, Look and start-up, and Personal and system. Groups and Films and series have pages of their own, related settings sit together, and long lists (guide sources, leagues, teams, radio scenery) open on their own screens. TV, phones and tablets.
- **One name in the top bar.** Only the icon you are on is named, or the open page's when you are not in the bar. The bar keeps its size and no icon moves. TV and tablets.
- **Settings → “Confirm before exiting the app”** is the new name of “Confirm exit with a second Back”: with the top bar, the app now asks in a window.
- **Back in the channel list returns to the video.** Before, it opened the groups. Left still goes to the groups, and Back in the groups returns to the channels.
- **Left in the groups no longer leaves live TV.** A further Left used to jump to the guide; now it does nothing.
- **Left and Right skip while live TV is paused or rewound**, just as in the archive (10 seconds, or your setting). The channel list and guide are on the player bar until you are live again.
- **Football match details in your language.** Goals, cards and substitutions are written by the app as short lines in the language you chose, and team stats, match status, recent form and injury status are translated too. TV, phones and tablets.

### Fixed
- **Series and film pages open at once.** After a playlist refresh, opening one could wait many seconds with a large library while the app looked for the other copies of titles. The page now opens first and the other sources are added when they are found.
- **Dates and times in your language.** Day and month names, for example in the day strip on Sports, the guide, the clock and the home page, followed the device's language instead of the one chosen in the app.

## 0.9.86.1 — 2026-12-29

### Fixed
- **The small picture on Sports and Radar is whole again.** Below the top bar its upper half was covered; Search, match pages and Settings had the same fault.

## 0.9.86 — 2026-12-29

Everything since 0.9.85.

### Added
- **Lay out the player your way.** Settings → Info bar and clock → "Player layout" places every item of the info bar on its own line and side, or turns it off: logo, playlist, group, channel, "Live", picture and sound details, video codec, network speed, programmes, clock and progress bar. "Films and series" does the same for their player. TV, phones and tablets.
- **Which playlist a channel is from.** With two or more playlists, a short mark in the playlist's colour sits beside each channel name. Turn it off in Settings → Appearance → Logos and names.
- **Turn a playlist off without deleting it**, with the “Playlist on” switch in Settings → Playlists.
- **Turn the big banner yourself**: swipe it on phones and tablets, or use left and right on the TV remote.
- **More accent colours, White among them**, picked from a list with a sample of each.
- **Recently watched on a remote button.** Settings → Remote buttons can give a button the "Recent" action.
- **What your M3U link was added as**: a short notice says whether it became an Xtream playlist or stayed M3U.

### Changed
- **The home page's top bar on every page, and no side menu.** On TVs and tablets the bar with Home, Live TV, Movies, Series and the other sections stays at the top of every page, with Search, Settings and your account beside it. Sections you turn off in Settings are left out. On a TV, press Back, or Up from the top of a page, to reach it; Down returns to the page. Back on the bar goes to Home, and Back there leaves the app, asking first unless you turned that off. In the TV guide the bar makes room for the channels while you browse them. Full screen video is as before, and phones keep their bottom bar.
- **Profile, playlist and app update are in the account window**, which opens from the account button in the top bar.
- **One big poster instead of the small one** on the home page, the Movies and Series pages and the film and series pages.
- **A tidier home page**: no frame around the banner, a shorter banner on phones and upright tablets, and smaller Continue watching cards.
- **No big banner on the Movies and Series pages of phones.**

### Fixed
- Playback error (“UNSUPPORTED_FORMAT”) after the picture froze on some TV boxes.
- Frame rate missing from the info bar on some devices.
- The old picture showed for a moment when going between live TV and a film or episode.
- Home showed its lower rows first, then jumped to the banner.
- Film and series pages on TV and tablets show all their buttons.
- Edges of the settings pages in see-through themes.
- Settings → API keys no longer asks for an OpenSubtitles key.

## 0.9.85.2 — 2026-12-28

### Changed
- **The big poster instead of the small one.** The banners on the home page and the Movies and Series pages, and the film and series pages, no longer show a small poster inside a bigger picture. On phones, and on tablets held upright, the poster fills the top. On TVs and screens held sideways the wide picture fills it, or without one the poster stands full height on the right.
- **The TV opens on Home in the top menu**, not on the big banner's Watch now. Press Down for the banner. Coming back from a film or a channel still returns to where you were.
- **Smaller Continue watching cards on the home page**, so more of the page is in sight. TV, phones and tablets.
- **Back on the home page opens the side menu**, as Left does. Press Back once more to leave the page. TV, phones and tablets.

### Added
- **Lay out the film and series player too.** Settings → Info bar and clock → "Player layout" → "Films and series": put the playlist and group, clock, title, season and episode, end time, time left, resolution, frame rate, codecs, languages, next episode, poster and progress bar where you like, or turn them off. The new default shows the playlist and group top left, the clock top right and the technical details above the progress bar; "As before" brings the old screen back. TV, phones and tablets.
- **Put anything anywhere in the info bar.** Settings → Info bar and clock → "Player layout" now places every item on its own: logo, playlist, group, channel number and name, "Live", resolution, frame rate, video and audio codec, languages, network speed, programme, next programme, clock, time left and progress bar. Pick its line, its side (left, middle or right) and its order, or turn it off. "Two lines" and "Three lines" make a shorter bar in one press, and an order you had set before is kept. TV, phones and tablets.
- **What your M3U link was added as.** When you add one, a short notice says whether it became an Xtream playlist or stayed M3U, and why. TV, phones and tablets.

## 0.9.85.1 — 2026-12-28

### Added
- **Turn the big banner yourself.** On the home page and the Movies and Series pages, swipe it left or right on phones and tablets; with a TV remote, press Right past "More info" or Left past "Watch now". Left or a right swipe on the first title still opens the menu (the groups on Movies and Series), and dots show where you are.
- **The menu at the top of the home page on TV.** Home, Live, TV guide, Movies, Series and the other sections you have turned on now sit in a bar between the app name and the buttons; with many of them on, they show as icons. Back takes you to it from anywhere on the page, and Back again leaves the page. The weather there is beside the time, without the town's name.
- **The side menu on the home page.** Press Left on the first item of a row or of the top menu, or swipe right on phones and tablets, and the main menu slides in.
- **Turn a playlist off without deleting it.** Settings → Playlists has a “Playlist on” switch on each playlist. While it is off, its channels, movies, series and guide are hidden and not updated, and its details stay saved.
- **Recently watched on a remote button.** Under Settings > Remote buttons you can give a button the "Recent" action: it opens your recently watched channels in fullscreen.
- **Arrange the info bar your way.** Settings → Info bar and clock → "Info bar layout" sets the order of the playlist, channel name, video and sound details, programme and next programme, and where the logo, clock, channel number, "Live" label and progress bar go (or turns them off). A preview shows the result, on TV, phones and tablets.
- **Video codec in the info bar.** The details now name the picture's codec (H.264, H.265…) beside the resolution, frame rate and sound, and you can put these four in your own order. On upright phones, where there is no room beside the name, they now show under it.
- **Which playlist a channel is from.** Where channels from several playlists are together (the home page, recently watched and favourites from all lists, all channels, your own groups), a short mark in the playlist's colour sits beside each one.

### Fixed
- **OpenSubtitles under API keys.** Settings → API keys no longer asks for an OpenSubtitles key: your username and password under Settings → Subtitles are enough.
- **Edges on the settings pages.** In see-through themes such as Liquid glass, the title, the section buttons and the help box now line up with the cards, and the help box no longer looks as if it runs off the screen.
- **Film and series pages show all their buttons.** On TV and tablets the buttons under the story no longer run off the right edge: they are shared between two lines. On TV, Down from Play now goes to the buttons instead of skipping past them.

## 0.9.85 — 2026-12-28

### Added
- **All your playlists' groups on Live TV at once.** Press the button above the groups and choose all playlists, or tick some. Each playlist's groups sit under its own name, which folds them away. On TV, phones, tablets and in the player's list.
- **A new home page.** A large banner turns through the newest films and series, with Watch now and More info, and two rows show what was added last. At the top are the app's name, Settings, Search, your account details, the clock and the date. On phones and tablets too.
- **Account details at a glance.** The new account button shows each playlist's state, expiry date and days left, connections in use and how many channels, films and series it has.
- **Weather on the home page.** Choose your city under Settings > Menus and groups; only the city's position is sent. Weather data by Open-Meteo.com (CC BY 4.0).
- **A calmer channel list.** Turn off Settings > Appearance > Channel list > "Buttons above the channel list" to hide the playlist, view and group buttons on phones and upright tablets (small Groups and Search buttons stay beside the channel's name), and the two tabs above the guide on TV.
- **Subtitles from OpenSubtitles are easier to set up.** Settings → Viewing → Subtitles now takes your OpenSubtitles username and password, with a Test button and a short guide; you no longer need an API key of your own. With your account signed in, downloads count on your account. "Search online…" now always shows in the subtitle list of films and series.
- Films and series can now come from several of your playlists, or all of them (Settings → Viewing → Rewind, films and series, or the playlist button on the Movies and Series screens).
- New "Sources" button on a film's or series' page and in its player: pick the same title in another quality or from another playlist.
- New setting "Merge copies of a film or series": a title you have in 4K and HD, or in two playlists, shows once.

### Fixed
- **Android 7: no more picture-in-picture button that only showed a message.** It needs Android 8, so the button and its setting are now hidden on older devices.

## 0.9.84 — 2026-12-27

### Fixed
- **Android 7.0: channel logos and checking for updates work again.** Android 7.0 does not know Let's Encrypt's certificates by itself, so logos, playlists and the update check failed on servers that use them, GitHub's among them. Such a device has to install this version once with a browser or Downloader.
- **With Test builds on, the newest version is found again.** The app took the first entry of GitHub's list, which is not always the newest (0.9.83.9 came before 0.9.83.11). Versions up to 0.9.83.11 still have this: turn Test builds off, or install the new version by hand once.

## 0.9.83.11 — 2026-12-27

### Added
- **24/7 channels without a logo now show a poster.** When such a channel is named after a series or a film in your account's Movies & Series, that title's picture stands in for the missing logo. It also replaces a stock picture your provider repeats on many such channels.

### Fixed
- Channel logos and posters that some providers refused to send to the app: a refused picture is now asked for once more in a second way.

## 0.9.83.10 — 2026-12-27

### Fixed
- **A picture decoder that gets stuck no longer has to take the app with it.** On some TV boxes the picture stopped loading, and leaving the channel then froze the app for several seconds. A stuck decoder is now closed and a new one opened when the channel reconnects.

## 0.9.83.9 — 2026-12-27

### Fixed
- **Phones: channel names can be read again in the list with the small video window.** Held sideways, the list was so narrow that only the first few letters of a name showed; it is wider now.

## 0.9.83.8 — 2026-12-27

### Changed
- **Swipe all the way to the main screen** on phones and tablets: from full-screen video, one swipe to the right opens the channel list, the next its groups, and one more now takes you to the main screen.

### Fixed
- **Back returns to where you were.** After opening a film, a series, an episode or a recording from a list and pressing Back, the list is at the same place, on the one you opened: recently added and the other rows, search results, Continue watching, "More like this", the cast, a person's titles, recordings and Radar.
- **Back from a channel returns to Sports**, on upright phones and tablets too: the video now fills the screen, and Back takes you to Sports instead of the channel list.
- **Sports remembers where you were** when you come back from a channel you picked in the TV guide's sport, among the event channels or in Sports Mode's Live TV.
- **Films and series are matched even when the name says how the copy sounds**, such as "(TR Dublaj)" or "(Altyazılı)" in brackets.

## 0.9.83.7 — 2026-12-26

### Fixed
- **No more freezing with very big playlists** when you change guide settings or open the Radio screen.

## 0.9.83.6 — 2026-12-26

### Added
- **"New version" in the menu.** While there is a version you haven't installed, the menu shows it, on TV, phones and tablets. Press it to install.

### Changed
- **Updates reach you sooner.** The app looks for a new version when you open it or come back to it, at most every 3 hours, instead of once a day.
- **The update is downloaded before you are asked**, in the background and gently, so **Install** opens the installer right away. On mobile data nothing is downloaded until you press **Install**.
- **Later now means tomorrow.** It used to skip that version for good. The switch **Settings → About → Check for updates automatically** turns all of this off.

## 0.9.83.5 — 2026-12-26

### Added
- **MotoGP in Sports.** Every weekend's practice, qualifying, sprint and race, with the channels that show them, reminders and recording. The 2027 race dates are already in, from the opening race in Thailand on 7 March; the session times follow when they are published. MotoGP has a calendar only: no results or standings. If you picked your leagues yourself, turn it on in **Settings → Sports → Leagues**.
- **Many more sports and leagues to pick** in **Settings → Sports → Leagues**, on TV, phones and tablets:
  - Motorsport and fighting: Formula 2, Formula 3, IndyCar, two more NASCAR series and PFL.
  - New sports: volleyball (US colleges), Australian football and lacrosse.
  - Women's football: the Champions League, the World Cup, the European Championship and the leagues of England, Spain, France and the US.
  - Football: the leagues of Greece, Austria, Denmark, Sweden, Norway, Russia, Cyprus, Argentina, Colombia, Chile, Uruguay, Peru, Ecuador, Japan, China and South Africa (on by themselves in their own country), more cups and super cups, and friendlies of countries and clubs.
  - Basketball, baseball, ice hockey, rugby, cricket and golf: the Basketball World Cup, the G League, Australia's NBL, the World Baseball Classic, college hockey, the Challenge Cup, the T20 Blast and more.

### Changed
- **Problem reports say more about a freeze.** When the app stops answering, it now notes where it is stuck twice, a second apart, so the cause is easier to find.

### Improved
- **A new player screen for live TV.** OK now opens a short bar with what you use most: pause, watch from start, sources, audio and subtitles, record, multi-view and the game that is on. Everything else is one step away under **More**, sorted into groups, so there is no long row to scroll through. TV, phone and tablet.
- **Audio, subtitles and their timing in one place.** Choose the audio and the subtitles side by side and shift either of them right there, while the picture keeps playing.
- **You can see whether you are live.** The programme has one progress bar instead of two, and in the archive or behind live, **Back to live** is right at the front.
- **On phones and tablets**, play and the 10-second jumps are in the middle of the picture.
- Buttons you had moved to the front or hidden stay that way.

## 0.9.83.4 — 2026-12-26

### Fixed
- **Back from a game returns to Sports.** A game started in Sports Mode or on the Sports page and opened fullscreen now goes back to Sports, on the same game, day and tab, instead of to the channel list. On TV, phones and tablets.

## 0.9.83.3 — 2026-12-26

### Added
- **A new Sports section, all on one page.** Games, My teams and Standings are now three tabs of one page: pick a sport at the top, a day below it, and see that day's games league by league, with your teams' games first. The channel you are watching stays in a small picture that never gets in the remote's way. TV, phone and tablet.
- **A page for every game.** Instead of a window full of text, a game opens on its own page: the score, buttons to watch, record or set a reminder, and tabs for the summary, statistics, line-ups and standings.
- **A new Sports Mode.** The game plays large, with the other games beside it (below it on a phone): OK on another one switches to it, and OK again goes fullscreen.
- **Link a channel by hand in Sources.** When another playlist has the same channel under a different name, open Sources while you watch and choose **Add a channel**: search for it, pick it once, and it stays in Sources from then on, in both directions. The app also moves to it when the channel stops working. "Remove an added channel" undoes it, and your links go along with backup and sync. TV, phone and tablet.

### Improved
- **Sources finds more copies of a channel.** Endings such as "(Raw)", "Full HD", "Ultra HD", "Backup", "Yedek" and "VIP" no longer hide the same channel in your other playlists. "+1" channels stay separate.

### Fixed
- **Sports loads faster.** Games now appear league by league as they arrive, instead of all together once the slowest league has answered. A game shows at once and its channels follow.
- **Moving around Sports with the small player open.** The remote no longer jumps between the small player and the left side: the arrows go through the sports, tabs, days and games only.
- **Formula 1 and other sports between seasons.** A sport you follow no longer disappears from Sports when it has nothing these days: it stays in the list with its next event and date.

## 0.9.83.2 — 2026-12-26

### Fixed
- **Choppy picture until the app was restarted.** On some Fire TV devices the picture could drop to about 10 frames a second and stay so on every channel, though the connection was fine. The app now notices this after about 10 seconds and restarts its player by itself.
- **Picture stopping when the guide opens.** On the same devices the picture could freeze as the guide opened, and the channel then moved to the software decoder. The app now starts the channel again on the device's own decoder, and uses the software one only if the picture keeps freezing.

## 0.9.83.1 — 2026-12-26

### Added
- **Match schedule.** Sports has a new page with every game of the leagues you follow, from yesterday to six days ahead: each day shows how many games it has, a game shows the channels that have it, and OK and held OK work as they do on the Sports screen (watch, set a reminder, record, follow a team). Filter by sport, and open the standings from the same page. TV, phone and tablet.
- **Name your synced devices.** In Settings > Sync, press OK on a device in the list and give it a name, such as "Living room TV". You can do it from any of your devices, and all of them show the new name.
- **See each device's version.** The same list shows which version of Dayı Player each device has. If you use your own sync server, it needs no new setup for this.
- **Match a film or series by hand.** When a film has a translated or unusual name, its details can be missing and Trakt or Simkl may not know it. Press **Match** on its page, on TV, phone or tablet, and pick the right title. The search uses your TMDB key or your Simkl connection. "Automatic" undoes it, and the choice goes along with backup and sync.

### Fixed
- **Trakt and Simkl: films with a translated name.** The film's TMDB number or original name from your provider is now used when there is one, so "Günah Tohumu" is sent as "Carrie". Settings → API keys shows what was last sent, and which title wasn't found there.
- **Simkl: quick pause and play.** Simkl accepts one message at a time; the app now waits and sends again instead of losing it.

## 0.9.83 — 2026-12-26

### Before you update
- **You sync several devices? Update all of them.** An older version doesn't know groups with channels of several playlists, and can remove some of their channels.
- **You use your own sync server?** Set it up once more (Settings > Sync > Set up your own server) so that it knows one-time codes. What is on it stays.

### Added
- **Add a device with a one-time code.** Settings > Sync now makes a short code (and a QR code) for a new device. It works once, for 10 minutes, so you no longer have to show or type your long permanent code. The permanent code is still there if you want it.
- **See which devices sync.** Settings > Sync lists your devices with the time each last synced. You can remove one: it stops syncing and keeps what it has. A new device shows up in the list by itself while you wait.
- **Change the code** if somebody else got to see it or a device is lost. Your other devices then stop syncing until you add them again.
- **Subtitles out of step with the sound?** "Subtitle sync" shifts them earlier or later, in live TV, films and series, on TV, phone and tablet. It is in the Subtitles list while something plays, can be put on a remote button, and is remembered for each channel, film and series. A starting value for everything is in Settings > Viewing > Subtitles.
- **Skip intro, Skip recap and Next episode at the credits** for well-known series, with times from IntroDB (introdb.app). Off by default: turn it on in Settings > Viewing > Rewind, films and series. It needs a TMDB key. An intro you marked yourself always comes first.
- The **Sources** card of the player options can be hidden and moved like the others: Settings > System > Remote control > Option cards.
- **Recordings on a network folder.** Finished recordings can go to a shared folder on your network (SMB: a NAS, a router's drive or a computer) and play from there, so they don't fill the device. Turn it on in Settings > Content > Recording and downloads > Network folder, and check it with **Test**. A recording leaves the device only once its copy is checked, and Recordings says where each one is. Downloaded films and episodes stay on the device.
- **Trakt and Simkl**: connect your account with a code (*Settings → API keys → Trakt and Simkl*). Films and episodes you watch are marked watched there, what you watched elsewhere is ticked here, and your watchlist is a row in Movies & Series. Off until you connect. Simkl needs nothing but your account. For Trakt you need your own free client ID for now; the page says how to get it.
- **Mark watched** and **Mark unwatched** on a film's page.
- **Record a game.** The menu of a game in Sports (hold OK, or a long press) has a new Record option, and with **Record my teams' games** (Settings → Content → Sports, off by default) every game of the teams you follow is booked by itself.
- **The right channel for a game.** Pick the channel you want for a game, or for all games of a team, and it is remembered. Sports says why it suggests a channel, or why it found none. You can put countries first and look for games in another playlist (Settings → Content → Sports).
- **This game** in the player's options: the score and details of the game on the channel you are watching. When you add a channel to multi-view, **Live now** lists the games being played.
- **My teams**: a page with your teams' places in their leagues and their games of the season. You can also follow a team, or stop following it, with OK in the Standings.
- **Game details** show the scores of each period, team statistics and injuries, and renew themselves every minute during the game.
- **Sports alerts when Dayı Player is closed** (Settings → Content → Sports, off by default): notifications for your teams' kick-offs, goals and results. Android lets the app look every 15 minutes, so they can come up to 15 minutes late.
- **Sports Mode** (Settings → Content → Sports, off by default): Dayı Player opens on a simple page with today's games and your sports channels.
- EuroLeague, EuroCup and Liga ACB games from your TV guide, and scores for the WNBA, the CFL and the PWHL.
- **Notify me on a series.** A button on a series' page (TV, phone and tablet). The app looks once a day, also while it is closed, and tells you when a new episode is added. The series gets the "New episodes" tag too, now also in Continue watching. Needs a playlist with series information.
- **What's new after an update.** The first time a new version opens, a short window says what it brings. It can be turned off there, or in Settings → About and help.
- **Try it without a playlist.** The first screen has "Try free demo channels": five open movies of the Blender Foundation. Delete the Demo playlist like any other.
- **Fullscreen stays upright** (phones and tablets). A new switch in Settings → Phone: the fullscreen button fills the upright screen instead of turning it sideways.
- **Hide the assistant's buttons.** "Show Ask Dayı Player" in Settings → AI assistant. Your key stays.
- **Look for more sound tracks.** When an HLS channel shows only one sound track, the player's Audio list offers to look for more.
- **Your own groups can hold channels of any playlist.** Long-press a channel in any list, choose "Add to group", and pick one of your groups: the group plays them all, whichever playlist they came from. Groups you already have stay as they are.
- **Lock a playlist with the PIN.** Settings > Content > Playlists > More choices > "Lock with the PIN". Switching to that playlist, playing its channels, films and series, and changing it in Settings then ask for the PIN.

### Changed
- A game's reminder now opens the best channel for that game.
- Playlists in Settings are tidier: "Use this playlist" and "Update now" are always there, and the rest opens with "More choices".

### Fixed
- AI assistant: when the chosen model has been retired by its service, the error now offers "Choose another model" and takes you to that setting.
- Playlists and guides on servers that ask for a "Digest" login (Tvheadend's default) now load.
- A link that is a single stream (.m3u8), added as a playlist, becomes one channel instead of a list of pieces that don't play.
- Searching programmes is faster with many guide sources.
- The channel list over the picture opens on the channel that is playing, also in long groups that are slow to load.
- "Save to Downloads" is no longer offered for recordings kept in many pieces, where it only saved a small list.
- TV sticks with little memory: pictures take less of it, and Dayı Player says so in plain words when memory stays nearly full.

## 0.9.82.5 — 2026-12-24

### Changed
- About: the round "AK" badge next to the developer's name is gone.

### Fixed
- With **Rewind live TV** turned on, a film or an episode could sit for up to 20 seconds before it started. It now starts right away.

## 0.9.82.4 — 2026-12-24

### Added
- League tables show each team's badge, and Turkish clubs are spelled properly (Beşiktaş, Fenerbahçe, Göztepe).

### Fixed
- When the player had to restart itself and the box had not yet let go of the screen, you got a playback error. It now waits a moment and tries once more.

### Changed
- Sports: match cards, goal alerts and the team lists spell Turkish clubs properly too (Kasımpaşa, Fenerbahçe), and games are found in guides that write them either way.

## 0.9.82.3 — 2026-12-24

- **Goal alerts, fixed and testable.** Settings > Content > Sports has a new "Show a test goal alert" button. When two of your teams' games have a goal in the same minute, both are now shown, and with "Hide scores" on the alert says there was a goal without telling the score.
- **League tables in Sports.** A **Standings** button on the Sports screen (TV, phone and tablet) shows the tables of your leagues and of your teams' leagues, with your teams picked out. Needs scores turned on (Settings → Sports). With spoiler-free scores on, the table is shown only when you ask. The table inside Game details is still there.
- **Find a team without reaching ESPN.** The team lists of every league now come with the app, so searching and following teams also works where ESPN can't be reached. They are renewed with every release. Scores still need ESPN.
- **Sports on Android 7.0 and older**: the app now carries the certificate ESPN's address is signed with, which these versions don't have. When scores or team lists can't be loaded, the reason is shown.
- **Radar's kinds fill up.** Turkish guide words (Dizi, Haber, Belgesel, Çocuk, Sinema) are understood, and where the guide gives no category, the channel's name or group says the kind. An empty kind now says so, instead of reading like an empty guide.
- **Connections from the provider's panel**: when your provider has a web panel that lists your devices, the connection count on the playlist's card includes streams open on your other devices. Dayı Player signs in to that panel with the playlist's own username and password.

## 0.9.82.2 — 2026-12-24

- Preferred languages 1, 2 and 3 for sound (Settings → Audio) and for subtitles (Settings → Subtitles). In films and series the information over the picture and the Audio and Subtitles lists show only those languages; the others are one step away under “All audio tracks” and “All subtitles”.
- **Follow a team by searching for it.** Settings > Content > Sports has a new "Find a team" row: type a team's name or browse a league, and press OK to follow it or stop. It no longer has to be playing today.

## 0.9.82.1 — 2026-12-24

### Fixed
- **Connections in use** on a playlist's card is asked from the provider again while the page is open, and counts what Dayı Player itself is playing or recording even when the provider's panel is behind (it showed 0/1 with a channel on).

## 0.9.82 — 2026-12-24

### New
- **Sound and subtitles remembered**: the track you pick on a channel is picked again the next time you watch it.
- **Every sound track on HLS channels**: a switch in Settings for live channels that show one sound track where other players show more.
- **The same channel from your other playlists** is offered under Sources in the player.
- **Guide time offset** can now be moved in 5, 10 and 15 minute steps.
- **PIN by age rating**: films and series rated 12+, 16+ or 18+ can ask for the parental PIN (ratings come from TMDB and need its key; titles without a rating aren't asked about). The age rating shows on the title's page.
- **Volume boost and Night mode**: make quiet channels louder, or soften loud parts and lift speech for watching late.
- **Watch from start**: on a channel with an archive, the programme on air can be played from its beginning, from the player options, the guide's long-OK menu and, on phones and tablets, the line under the video and the programme's card. The rewind key on live TV goes back into the archive too (both need the TV guide).
- **Search by actor or director**: type a person's name in Search to get their films and series that are in your list (needs your TMDB key).
- **Record from the archive**: Record on an archived programme saves that programme to the device or USB drive.
- **Save to Downloads**: a finished recording can be copied to the device's Downloads folder.
- **More multi-view layouts**: one big picture and two small, or a small picture over a big one, and a Sound off button.
- **Order of the leagues** in Sports can be changed in Settings.

### Changed
- **Film and series information from TMDB**: with a TMDB key, the story, genre, year, length, score, director, cast and pictures come from TMDB, in the app's language. What TMDB doesn't have, or a title it can't match, still shows your provider's information.
- **Smoother switch between live TV and the archive**: a card says what is opening instead of a bare spinner, the last picture stays on screen until the new one arrives, and the app remembers which kind of archive address your provider answers, so later programmes open sooner.
- **Bigger, round logo**: the Dayı Player logo in the menu, on the welcome and "No playlist yet" screens and in About has no dark square behind it any more, so the badge itself shows much bigger and sharper.
- **Android TV home screen cards** for favourite and recent channels have a grey background, so dark logos show.

### Fixed
- **Radio**: the live TV channel is no longer heard behind the Radio page; it starts again when you go back to TV.
- **Guide crash**: a programme that runs for weeks no longer closes the app.
- **Crash in Channels without a guide** while a playlist was updating.
- **Deleting a recording** no longer freezes the app; the button shows Deleting while a big file goes.
- **Recording a live channel** starts near what you are watching, not from the oldest part the provider keeps.
- **Samsung phones and tablets**: channels with MP2 sound (often Full HD) now open.
- **Match refresh rate** measures the channel's frame rate more reliably.
- **Links with a user name and password in them** now sign in.
- **Picked subtitles and sound** stay when a live channel lists its tracks anew.
- **Phones**: the system bars no longer stay on screen after turning the phone or coming back to the app.
- **Google Drive sign-in on TV**: if Google refuses the app's hidden folder, the setup is kept in a "Dayi Player" folder instead, and Google's own reason is shown when sign-in fails.
- **Radar and other sections on phones and tablets**: the menu at the bottom now has Radar, Sports, Recordings and Ask Dayı Player, like the TV's menu (Radar needs a TV guide, the assistant has to be turned on). Swipe the menu sideways to reach the rest. It also follows your own menu order and the choice to keep Movies & Series together, and kids profiles no longer see Movies there.
- **Sports, Live events only** no longer lists replays.

## 0.9.81 — 2026-12-24

### Added
- **Film genres**: turn on Settings › Rewind, films and series › Collect film genres, and the Movies page gets genre buttons as Series has. Most providers give the genre only film by film, so Dayı Player asks for them slowly in the background; a big list can take hours.
- **Radio controls**: the Radio page now has Previous, Pause, Stop and Next station buttons under the picture.
- **Swipe while watching live TV**: on phones and tablets, swipe right to open the channel list and again for the groups; swipe left to go back.

### Fixed
- **Search box on Movies and Series**: it now says “Type what you’re looking for”, since it finds actors too, not only titles.
- **Genres and groups on TV**: the Movies and Series pages now have the genre buttons and a Groups button, as on phones and tablets. Inside a group or a genre, Left from the first posters brings the group list back.
- **Group list no longer covers most of the screen**: on phones, and after picking a genre on tablets, the list of groups on Movies and Series is back to its normal width.
- **“All” clears the genre**: on the Movies and Series lists, tapping All now drops the chosen genre and shows everything.

## 0.9.80 — 2026-12-23

### Added
- **Hide the sections you don't use**: Settings › Appearance › Menus and groups now has one list for Home, Sports, Radar, Radio, Movies & Series and Recordings. What you turn off leaves the TV's side menu, the menu at the bottom on phones and tablets, and the options over the picture. With Home off, Dayı Player no longer starts on it either. Nothing is deleted: recordings are still made, and Settings › Recording and downloads still opens them.

### Fixed
- **The app’s name** is now spelled Dayı Player (with a dotless ı) under the icon and inside the app, in every language.

## 0.9.79 — 2026-12-23

### Fixed
- **The menu stays at the bottom on phones and tablets**: Live, Home, TV guide, Radio, Movies, Series, Search and Settings are now on every screen, including the pages you open from them, and on tablets held sideways. It makes way for full-screen video and for the keyboard.
- **Movie and series groups on phones and tablets**: the list of groups on the left only opened with a TV remote. Now swipe to the right, or tap Groups; swipe back or tap beside the list to close it. It also works on a group's own page.
- **Series genres on phones and tablets**: the genres are now on the Series page itself; tap one to see its series.

## 0.9.78 — 2026-12-23

### Fixed
- **Updating from the app on Android 7.0**: the new version was found but never downloaded, because those devices don't know the certificate of GitHub's download server. Dayı Player now brings it along. Devices with this problem need to install this version once with a browser.
- **A failed update says why**: no connection, no free space, an unknown certificate or an installer that didn't open, instead of always "Couldn't check for updates".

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
