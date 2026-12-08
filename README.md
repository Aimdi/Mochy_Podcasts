# Mochy Podcasts

A module pack that brings podcasts to [Mochy Music](https://github.com/realidkroo/Mochy-Music).

Search for shows, browse the charts, follow the ones you like and play their episodes in Mochy's own player. It is free, has no ads and needs no account.

## What you need

- **Mochy 10.1.0 or newer.** Mochy 10.0 ("Beta 10") can install the pack but only lets Spotify, Apple Music and Navidrome sit next to the music, so Podcasts shows up nowhere there. Update Mochy first (Settings → About, or Mochy's GitHub releases).
- Android 8 or newer (Mochy runs community packs like this one in a locked sandbox, which needs it).

## Install and set up (once, about a minute)

1. **Add the pack.** In Mochy open **Settings → Modules → Module packs** and add `mochy-podcasts-<version>.mochypck` from this repository's [Releases](https://github.com/aimdi/mochy_podcasts/releases/latest), or paste `https://github.com/aimdi/mochy_podcasts` there and Mochy fetches the newest release itself (and tells you about updates). Mochy says it's a community pack. Tap add.
2. **Let episodes play.** Open **Settings → App Manager → Stream** and drag **Podcasts** to the **top**, above "InnerTube Catalog & Streams". Mochy asks the sources in that list from the top and stops at YouTube Music's, so without this an episode YouTube doesn't have won't play. Music isn't slowed down: Podcasts says "not mine" to a song at once, without going online.
3. **Let episodes follow episodes.** In **App Manager → Up next**, drag **Podcasts** to the top too. After an episode, the next one plays (the one that came out after it, then the newest of your other shows); after a song Podcasts steps aside and the music goes on as before.
4. Optional: in **App Manager → Share links**, put Podcasts above YouTube Music, so sharing an episode copies the episode's own link.

Mochy puts Podcasts into **Search** and **Home & algorithm** by itself (below your music). Check they're there in App Manager if you don't see it.

Already had an older version of this pack? From 1.6.0 it has a new name inside Mochy, because Mochy 10.1 skips packs that were installed before it was updated: it lists them but never puts them in Search or Home. The new version is placed properly. Shows you followed with the old one need following again (in the settings, see below).

## Where Podcasts shows up

- **Search:** type something and press search. Above the result kinds (Songs, Videos, Albums, ...) there's a row with **YouTube Music** and **Podcasts**: tap **Podcasts**. Episodes are under the songs heading, starting with the three newest of the show that matches best (ten for a show you typed the exact name of, which also gets the big card on top), shows under the albums heading. Under each show it says **✓ Following**, or its topic.
  - Tapping a show searches for it again, and Mochy opens every new search on YouTube Music: tap **Podcasts** once more. (If you mostly search for podcasts, put Podcasts first under App Manager → Search. A small change to Mochy that keeps you on Podcasts is in [`mochy-patches/`](mochy-patches/).)
- **Home:** below your music, a row of **new episodes** from the shows you follow (until you follow one: from the shows you've listened to) and a row of **popular shows**. After you've listened to a few episodes Mochy may add a "Because you like …" row.
- **Its own page:** Settings → Modules → **Podcasts**. **Albums** lists the shows you follow, **Playlists** has their newest episodes, **Module settings** is where you follow shows and change the settings. Don't use the import buttons there: they try to turn episodes into YouTube Music songs.
- **Library:** Mochy's Library tabs are fixed by the app, and a pack can't add one. Your podcasts live in the three places above.

## Following a show

In Settings → Modules → Podcasts → Module settings → **Shows you follow**, type into the add box:

- the show's **name**, and the best match is followed,
- its **Apple Podcasts link**,
- or its **RSS feed address**.

Moving from another podcast app? Export its OPML file and add that file there.

## Settings

| Setting | What it does |
| --- | --- |
| Country | Which country's charts and search results you see. "Automatic" follows the app. |
| Episodes per show | How many episodes a show lists on the Podcasts page: 50, 100, 300, 1000 or all of them. A shorter list opens faster. |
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

Mochy is a music player, and a pack can only fill in what Mochy asks for. These are decided by the app:

- **No resume.** Mochy does not remember where you stopped in an episode, except for the one that was playing when you closed the app. It has no "played" mark either.
- **Music wording and no show page.** Mochy shows a service's results under its own music headings (songs, albums), and tapping a show runs a new search rather than opening a page.
- **YouTube first.** Before playing an episode from Podcasts, Mochy looks for it on YouTube Music. A podcast that is also on YouTube may play from there.
- **The setup steps above.** Mochy files a newly added pack under YouTube Music in the Stream and Up next lists, where it isn't asked. That's why those two drags are needed. [`mochy-patches/`](mochy-patches/) has the one-line change to Mochy that would make them unnecessary.
- **No whole-catalog mode any more.** Up to 1.5.7 the pack could also replace YouTube Music as Mochy's entire catalog. Mochy picks its catalog by the order of the module list, which moves with the Stream list, so with that mode in the pack, step 2 turned Mochy podcast-only. It was taken out so step 2 is safe.

And some that come from the pack or from podcasts themselves:

- **Not tried on a phone by me.** The pack is covered by about 100 automated tests, including ones that drive it through the same bridge Mochy uses, the built file passes the SDK's own check, and its code was checked against Android 8's library. It was also run against the real services (Apple's directory and charts, fyyd, gpodder, real feeds from NPR, the BBC, the New York Times, Megaphone and Simplecast). How it behaves inside the app was worked out by reading Mochy's source code. Please open an issue if something misbehaves.
- Mochy caps a single download at 10 MB. For shows with an enormous feed the pack loads the first 8 MB, and if that fails it falls back to the latest 200 episodes from Apple.
- Mochy's player does not open plain `http` links or follow a redirect from `https` to `http`. The pack asks for every feed and episode over `https`, which nearly all podcast hosts support; the rare one that does not will not play.
- Video-only episodes are skipped.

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
| `provider/src/main/kotlin/` | The module: Apple directory client, RSS and OPML readers, the service Mochy loads (`PodcastsService`) and the code behind it |
| `provider/src/test/` | Tests and their sample data |
| `scripts/fetch-sdk.sh` | Downloads the SDK and the parts of Mochy the pack is built with |

## Credits

- [Mochy Music](https://github.com/realidkroo/Mochy-Music) and the [mochypck SDK](https://github.com/realidkroo/mochypck) by realidkroo. This pack only exists because of them.
- Podcast directory data by Apple. This project is not affiliated with or endorsed by Apple, and "Apple Podcasts" and "iTunes" are their trademarks.

## License

GPL-3.0, the same as Mochy Music and its SDK. See [LICENSE](LICENSE).
