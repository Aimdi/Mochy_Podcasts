# Mochy Podcasts

A module pack that brings podcasts to [Mochy Music](https://github.com/realidkroo/Mochy-Music).

Search for shows, browse the charts, follow the ones you like and play their episodes in Mochy's own player. It is free, has no ads and needs no account.

## What you get

- **Search** for shows, episodes and publishers. Results come in a **Podcasts** section and an **Episodes** section, matching shows appear while you type, and a show's link pasted into the search box opens that show.
- **Home** that starts with the new episodes of the shows you follow, then the top podcasts in your country and shelves by topic, with the topics of your own shows first. Your shows also sit behind the big card at the top of Home.
- **Show pages** with the description, the episode list with **each episode's date**, and similar shows underneath. In Mochy a show looks like an album and its episodes like songs.
- **Follow with one tap** from a show's page (see below).
- **Up next** continues with the episode that came out after the one you're hearing. After a show's newest episode it moves on to the newest episodes of your other shows.
- **Topics** (News, Comedy, True Crime, ...) in the Search tab, each opening that topic's chart.
- English and German wording, following the language Mochy is set to.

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
- Episodes come straight from each show's own RSS feed, and the audio is played from the address the show's publisher put in that feed.

The pack runs in Mochy's sandbox for community packs. It cannot touch files, and what it stores is only the list of shows you follow plus a small index for finding episodes again.

## Limits to know about

Mochy is a music player, and a pack can only fill in what Mochy asks for. These things are decided by the app and cannot be changed from a pack:

- **No resume.** Mochy does not remember where you stopped in an episode, except for the one that was playing when you closed the app. It has no "played" mark either.
- **Music wording.** A show page says "songs" and "Album", and a publisher's page says "Albums".
- **Sharing** an episode or show from Mochy's menus copies a YouTube Music link that leads nowhere. Mochy builds that link itself.
- **Podcasts replace the music catalog** while the pack is on top (see Install). Mochy cannot show two catalogs side by side.
- **Other audio sources go first.** If you have source packs ordered above the catalog in Mochy's source list, they are asked for every episode before this pack is, and one of them may play a song with a similar title instead. Keep the catalog first in that list while listening to podcasts.
- **At the bottom of a show page** Mochy lists the "artists" of its songs, which here are the dates. Turning off "Show each episode's date" removes that.

And some that come from the pack or from podcasts themselves:

- **Tested without a phone.** The pack is covered by 61 automated tests, including ones that drive it through the same bridge Mochy uses, and the built file passes the SDK's own check. How it behaves in the app was worked out by reading Mochy's source code, not by running it, and the tests use hand-written sample answers in Apple's format rather than the live service. Please open an issue if something misbehaves.
- Mochy caps a single download at 10 MB. For shows with an enormous feed the pack loads the first 8 MB, and if that fails it falls back to the latest 200 episodes from Apple.
- Mochy's player does not open plain `http` links or follow a redirect from `https` to `http`. The pack asks for every feed and episode over `https`, which nearly all podcast hosts support; the rare one that does not will not play.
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
