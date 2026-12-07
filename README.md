# Mochy Podcasts

A module pack that brings podcasts to [Mochy Music](https://github.com/realidkroo/Mochy-Music).

Search for shows, browse the charts, follow the ones you like and play their episodes in Mochy's own player. It is free, has no ads and needs no account.

## What you get

- **Search** for shows, episodes and publishers. Results come in a **Podcasts** section and an **Episodes** section. Matching shows appear while you type, and a show's link pasted into the search box opens that show.
- **Home** with new episodes from the shows you follow, your shows, the top podcasts in your country and a few shelves by topic.
- **Explore** with charts and 19 topics (News, Comedy, True Crime, ...).
- **Follow with one tap** from a show's page (see below).
- **Show pages** with the description and the episode list. In Mochy a show looks like an album and its episodes like songs.
- **Up next** continues with the following episode of the same show.

## Install

1. Get `mochy-podcasts-<version>.mochypck` from this repository's [Releases](https://github.com/aimdi/mochy_podcasts/releases) page (or build it yourself, see below).
2. In Mochy open **Settings → Modules → Module packs** and add the file. You can also paste this repository's link there.
3. Turn the pack on and **drag it to the top of the list**.

Step 3 matters: Mochy shows one catalog at a time, the first one in the list. While Podcasts is on top, Home, Search and Explore show podcasts. Drag your music pack back to the top to get music again. Nothing is lost when you switch.

## Following a show

The quick way: open the show and tap the **save** button on its page, the same one that saves a music album. The show is now followed, its new episodes get a row on Home, and it also sits with your saved albums in Mochy's library. Tap save again to unfollow.

You can also follow from the module's own page (Settings → Modules → Podcasts → Shows you follow) by typing into the add box:

- the show's **name**, and the best match is followed,
- its **Apple Podcasts link**,
- or its **RSS feed address**.

Moving from another podcast app? Export its OPML file and add that file there.

## Settings

| Setting | What it does |
| --- | --- |
| Country | Which country's charts and search results you see. "Automatic" follows the app. |
| Episodes per show | How many episodes a show page lists: 100, 300, 1000 or all of them. |
| Episode order | Newest first or oldest first. |

## Where the data comes from

- The show directory, search and charts come from Apple's public podcast directory (the iTunes Search API). No key or sign-in is involved.
- Episodes come straight from each show's own RSS feed, and the audio is played from the address the show's publisher put in that feed.

The pack runs in Mochy's sandbox for community packs. It cannot touch files, and what it stores is only the list of shows you follow plus a small index for finding episodes again.

## Limits to know about

- **Tested without a phone.** The pack is covered by 54 automated tests, including ones that drive it through the same bridge Mochy uses, and the built file passes the SDK's own check. It has not yet been run inside the app on a real device, and the tests use hand-written sample answers in Apple's format rather than the live service. Please open an issue if something misbehaves.
- Mochy caps a single download at 10 MB. For shows with an enormous feed the pack loads the first 8 MB, and if that fails it falls back to the latest 200 episodes from Apple.
- Podcasts replace the music catalog while the pack is on top (see Install). Mochy has no way yet to show two catalogs side by side.
- Video-only episodes are skipped.
- The chips above the search results (Music, Artist, Album, ...) belong to Mochy and a pack cannot rename them or add one. With this pack, **Music** lists episodes, **Artist** lists publishers, and **Album**, **Playlist** and **Featured** list podcasts.

## Build it yourself

You need Git and JDK 21. No Android Studio or Android SDK is required.

```sh
./scripts/fetch-sdk.sh        # gets the mochypck SDK at the tested commit
./gradlew :provider:pack      # runs the tests, builds and checks the pack
```

The result is `provider/build/pack/mochy-podcasts-<version>.mochypck`.

If you already have a checkout of the SDK, skip the first step and pass `-PmochypckDir=/path/to/mochypck`.

### Layout

| Path | What is in it |
| --- | --- |
| `pack/pack.json` | The pack's name, version and what it can do |
| `pack/assets/` | Icon and banner |
| `provider/src/main/kotlin/` | The module: Apple directory client, RSS and OPML readers, the catalog itself |
| `provider/src/test/` | Tests and their sample data |
| `scripts/fetch-sdk.sh` | Downloads the SDK the pack is built with |

## Credits

- [Mochy Music](https://github.com/realidkroo/Mochy-Music) and the [mochypck SDK](https://github.com/realidkroo/mochypck) by realidkroo. This pack only exists because of them.
- Podcast directory data by Apple. This project is not affiliated with or endorsed by Apple, and "Apple Podcasts" and "iTunes" are their trademarks.

## License

GPL-3.0, the same as Mochy Music and its SDK. See [LICENSE](LICENSE).
