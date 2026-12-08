# Mochy Podcasts

A module pack that brings podcasts to [Mochy Music](https://github.com/realidkroo/Mochy-Music).

Search for shows, browse the charts, follow the ones you like and play their episodes in Mochy's own player. It is free, has no ads and needs no account.

## Two ways to use it

**Next to your music (Mochy 10.1 and newer, recommended).** Keep YouTube Music (or whichever music pack you use) on top. Podcasts joins as an extra source:

- **Search:** type something, then tap the **Podcasts** chip above the results. Episodes show up under the songs heading, starting with the newest episode of the shows whose name you typed, and shows under the albums heading. The show that matches best brings its three newest episodes right away, and a show you typed the exact name of gets the big card on top (its play button plays its newest episodes) and its ten newest. Under each show it says **✓ Following** if you follow it, or else its topic.
  - Tapping a show in the list searches for that show, but Mochy (up to 10.1) opens every new search on the first source of the search stack, usually YouTube Music: tap **Podcasts** again to see the show's episodes. If you mostly search for podcasts, put Podcasts first under **Settings → App Manager → Search** and it's the other way round. A small change to Mochy that keeps you on Podcasts is in [`mochy-patches/`](mochy-patches/).
- **Home:** under your normal Home feed, Podcasts adds a row of **new episodes from the shows you follow** and a row of **popular shows**. Until you follow a show, the new episodes come from the shows you've been listening to, so Home has your shows on it from the first episode you play. Once you have listened to an episode, Mochy may add a **"Because you like …"** row with more of that show (the pack remembers the last 50 episodes you started, on your phone only).
- **Playing:** episodes play straight from the show's own feed. If the same episode is also on YouTube Music, Mochy may play that copy instead.
- **Your podcasts:** tap Podcasts in Mochy's module list to open its page. The **Albums** tab lists the shows you follow (tap one for its episodes), and **Playlists** has the newest episodes of all of them. **Module settings** on that page is where you follow shows and change the settings. Don't use the import buttons there: they try to turn episodes into YouTube Music songs.
- **Up next:** when an episode ends, the next one plays: the ones that came out after it, then the newest of your other shows. Mochy adds Podcasts under **Up next** in App Manager by itself, below YouTube Music. YouTube has nothing to say about an episode, so Podcasts gets its turn.
- **Sharing:** in **Settings → App Manager → Share links**, move Podcasts above YouTube Music. Sharing an episode then copies the episode's own link instead of a YouTube one that leads nowhere. Music still gets its YouTube Music link.

Mochy adds the pack to these places by itself. To check or reorder them, open **Settings → App Manager**: Podcasts should be listed under **Search** and **Home & algorithm** (below your music), and under **Stream** it should sit **above YouTube Music**. It is placed there when you install it. If you moved it below YouTube Music, episodes that aren't on YouTube won't play.

**As the whole catalog (any Mochy 10).** Drag the pack to the top of the module list and Home, Search and Explore become podcast-only, with more features (see below). Drag your music pack back to the top to get music again. Mochy only ever uses one catalog, the first in the list. That's why podcasts didn't show up while YouTube Music was on top in older versions of this pack.

## What you get as the whole catalog

- **Search** for shows, episodes and publishers. Results come in a **Podcasts** section and an **Episodes** section, matching shows appear while you type, and a show's link pasted into the search box opens that show.
- **Home** that starts with the new episodes of the shows you follow, then the top podcasts in your country and shelves by topic, with the topics of your own shows first. Your shows also sit behind the big card at the top of Home.
- **Show pages** with the description, the episode list with **each episode's date**, and similar shows underneath. In Mochy a show looks like an album and its episodes like songs.
- **Follow with one tap** from a show's page (see below).
- **Up next** continues with the episode that came out after the one you're hearing. After a show's newest episode it moves on to the newest episodes of your other shows.
- **Topics** (News, Comedy, True Crime, ...) in the Search tab, each opening that topic's chart.
- English and German wording, following the language Mochy is set to (next to your music: the phone's language).

## Install

1. Get the newest `mochy-podcasts-<version>.mochypck` from this repository's [Releases](https://github.com/aimdi/mochy_podcasts/releases/latest) page (or build it yourself, see below). Or skip the download: paste `https://github.com/aimdi/mochy_podcasts` in step 2 and Mochy fetches the newest release itself and tells you when there's an update.
2. In Mochy open **Settings → Modules → Module packs** and add the file (or paste the link).
3. Mochy shows what the pack is and that it is a community pack (it runs in Mochy's sandbox, away from your account and files). Tap add.
4. Leave your music pack on top to use podcasts next to your music, or drag Podcasts to the top to make it the whole catalog (see above).

### Can't find it after installing?

Go through these in order; each one is a place you should now see Podcasts:

1. **Settings → Modules:** "Podcasts" is in the list and switched on. If it isn't there at all, the add didn't go through: Mochy needs Android 8 or newer for community packs, and Mochy 10.0 or newer for this pack. Add the file again and read the message Mochy shows.
2. **Search:** type a show, for example `daily`, and press search. Above the usual row of result kinds (Songs, Videos, Albums, ...) there is now a second row with **YouTube Music** and **Podcasts**: tap **Podcasts**. That row only appears when Mochy has more than one search source, so if you see just one row, open **Settings → App Manager → Search** and check that Podcasts is in the stack and not paused.
3. **Home:** scroll down below your music. The **popular shows** row shows up right away; the **new episodes** row needs at least one followed show (see the next section).
4. **Settings → Modules → Podcasts:** the module's own page, with your shows and **Module settings**.

Still nothing? Open an issue here with your Mochy version (Settings → About) and a screenshot of Settings → Modules.

## Following a show

The quick way: open the show and tap the **save** button on its page, the same one that saves a music album. The show is now followed, its new episodes get a row on Home, and it also sits with your saved albums in Mochy's library. Tap save again to unfollow.

Next to your music there is no show page with a save button, so follow from the module's settings instead (in Mochy 10.1: Settings → Modules → Podcasts → Module settings → Shows you follow) by typing into the add box:

- the show's **name**, and the best match is followed,
- its **Apple Podcasts link**,
- or its **RSS feed address**.

Moving from another podcast app? Export its OPML file and add that file there.

## Podcasts in your Library

Mochy's Library tab has fixed tiles (Songs, Playlists, Albums, Artists, ...) and a pack cannot add a "Podcasts" one. Two things do put podcasts there:

- **The "Podcasts: New episodes" playlist.** It lists the latest episodes of every show you follow. Find it as the first tile among your shows on Home, or under the **Playlist** chip of any search. Open it and tap **save**: from then on it sits under **Library → Playlists**, and Mochy reads it afresh each time you open it, so it is always up to date.
- **Shows you save** from their page sit under **Library → Albums**, mixed in with your music albums. To keep a few favourites within reach, long-press a show and choose **Pin to speed dial**: pinned shows appear at the top of the Library and on Home.

## Settings

| Setting | What it does |
| --- | --- |
| Country | Which country's charts and search results you see. "Automatic" follows the app. |
| Episodes per show | How many episodes a show page lists: 50, 100, 300, 1000 or all of them. Mochy rewrites the whole list every time a show is opened, so a shorter list opens faster. |
| Episode order | Newest first or oldest first. |
| Show each episode's date | Mochy has no line for a date, so the pack puts it where a song's artist goes. Turn it off if you scrobble what you play, so the date isn't sent as the artist. |

## Where the data comes from

- The show directory, search and charts come from Apple's public podcast directory (the iTunes Search API). No key or sign-in is involved.
- When Apple has nothing or isn't answering, show search asks two open directories instead: [fyyd](https://fyyd.de) and [gpodder.net](https://gpodder.net). A search that still finds nothing because a directory didn't answer says so, rather than showing a bare "no results".
- Episodes come straight from each show's own RSS feed, and the audio is played from the address the show's publisher put in that feed. Feeds with the usual mistakes (stray `&` signs, web-page words like `&nbsp;`, odd characters, mp3s labelled as "data") are tidied up and read anyway.
- While you type, Mochy asks a service for suggestions after every letter if Podcasts is first in your search order. The pack only looks up show names then, and asks Apple at most six times a minute, so Apple's limit is still free when you press search.
- A feed bigger than Mochy's 10 MB limit (The Daily's is 20 MB) is read from its first 8 MB, which still holds over a thousand episodes. The pack remembers such feeds and asks for the 8 MB straight away next time.
- BBC episodes are asked for over https all the way to the audio file, since Mochy's player refuses the plain http address the BBC would otherwise forward to.
- When Apple is busy, the backup show search puts shows whose names contain the words you typed first, and asks gpodder too when fyyd has none.
- Search starts loading the matching shows' newest episodes as soon as the show list is in, while the episode search is still running.
- Search never waits more than about four seconds for a show's feed. If a feed is slow, the newest episodes come from Apple's directory instead, and the feed keeps loading in the background for when you open the show.
- The top-shows rows use Apple's full charts, including shows marked explicit, and fall back to Apple's newer chart service (rss.marketingtools.apple.com) when the old one has nothing.

The pack runs in Mochy's sandbox for community packs. It cannot touch files, and what it stores is only the list of shows you follow plus a small index for finding episodes again (show names, and the last 300 episodes it showed you, so they play at once after a restart), the last 50 episodes you started, and which feeds are too big to load whole. None of it leaves your phone.

## Limits to know about

Mochy is a music player, and a pack can only fill in what Mochy asks for. These things are decided by the app and cannot be changed from a pack:

- **No resume.** Mochy does not remember where you stopped in an episode, except for the one that was playing when you closed the app. It has no "played" mark either.
- **Music wording.** A show page says "songs" and "Album", and a publisher's page says "Albums".
- **Sharing** an episode from Mochy's menus copies a YouTube Music link that leads nowhere, unless Podcasts is above YouTube Music under **App Manager → Share links** (Mochy 10.1). Sharing a show always gives Mochy's own YouTube link.
- **As the whole catalog, podcasts replace your music** (see "Two ways to use it"). Mochy cannot show two catalogs side by side; next to your music the pack works as a search chip and Home shelves instead.
- **Next to your music** Mochy shows a service's results with its own music headings, has no show page for them, and first tries to find each episode on YouTube Music. A podcast that is also on YouTube may play from there.
- **Other audio sources go first.** If you have source packs ordered above the catalog in Mochy's source list, they are asked for every episode before this pack is, and one of them may play a song with a similar title instead. Keep the catalog first in that list while listening to podcasts.
- **At the bottom of a show page** Mochy lists the "artists" of its songs, which here are the dates. Turning off "Show each episode's date" removes that.

And some that come from the pack or from podcasts themselves:

- **Not yet tried on a phone.** The pack is covered by 86 automated tests, including ones that drive it through the same bridge Mochy uses, and the built file passes the SDK's own check. It was also run against the real services: Apple's directory and charts, fyyd, gpodder and real feeds from NPR, the BBC, the New York Times, Megaphone and Simplecast. Searching, opening shows, following a show and finding the audio file all worked there, next to the music catalog and as the whole catalog. How it behaves inside the app was worked out by reading Mochy's source code. Please open an issue if something misbehaves.
- Mochy caps a single download at 10 MB. For shows with an enormous feed the pack loads the first 8 MB, and if that fails it falls back to the latest 200 episodes from Apple.
- Mochy's player does not open plain `http` links or follow a redirect from `https` to `http`. The pack asks for every feed and episode over `https`, which nearly all podcast hosts support; the rare one that does not will not play.
- Video-only episodes are skipped.
- The chips above the search results (Music, Artist, Album, ...) belong to Mochy and a pack cannot rename them or add one. With this pack, **Music** lists episodes, **Artist** lists publishers, and **Album**, **Playlist** and **Featured** list podcasts.

## Build it yourself

You need Git and JDK 21. No Android Studio or Android SDK is required.

```sh
./scripts/fetch-sdk.sh        # gets the mochypck SDK and Mochy's module api at the tested commits
./gradlew :provider:pack      # runs the tests, builds and checks the pack
```

The result is `provider/build/pack/mochy-podcasts-<version>.mochypck`.

To run it against the real directories and feeds as well (needs the internet), run `LIVE=1 ./gradlew :provider:test --tests '*LiveCheck*' -i`. It prints what a user would see for a few searches, Home, following a show, and where each episode's audio link leads.

The pack is built against Mochy 10.1's own module api and bridge (the script fetches only those two folders of the app), since that's what lets it sit next to the music catalog. If you already have checkouts, skip the first step and pass `-PmochypckDir=/path/to/mochypck -PmochyAppDir=/path/to/mochy-music`.

### Layout

| Path | What is in it |
| --- | --- |
| `pack/pack.json` | The pack's name, version and what it can do |
| `pack/assets/` | Icon and banner |
| `provider/src/main/kotlin/` | The module: Apple directory client, RSS and OPML readers, the catalog and the service |
| `provider/src/test/` | Tests and their sample data |
| `scripts/fetch-sdk.sh` | Downloads the SDK and the parts of Mochy the pack is built with |

## Credits

- [Mochy Music](https://github.com/realidkroo/Mochy-Music) and the [mochypck SDK](https://github.com/realidkroo/mochypck) by realidkroo. This pack only exists because of them.
- Podcast directory data by Apple. This project is not affiliated with or endorsed by Apple, and "Apple Podcasts" and "iTunes" are their trademarks.

## License

GPL-3.0, the same as Mochy Music and its SDK. See [LICENSE](LICENSE).
