# Changes for Mochy itself

These are small changes to [Mochy Music](https://github.com/realidkroo/Mochy-Music), not to this pack. A pack can't make them, so they are kept here to be offered to Mochy.

## search-stays-on-service.patch

**What's wrong:** with Podcasts (or any service) next to YouTube Music in search, tapping a show or a publisher in the Podcasts results starts a new search for it. Mochy opens every new search on the first source of the search stack, so you land on YouTube Music results for the show's name and have to tap **Podcasts** again.

**What it changes:** the search page remembers which source it was started from (an optional `source` in the search route, the same way other Mochy pages take optional arguments). A search started from a service's own rows opens on that service again. Every other search opens like before.

4 files, 14 lines. Made against Mochy `main` at commit 1d42419a (10.1.0 plus translations). Apply it in a Mochy checkout with:

```sh
git apply search-stays-on-service.patch
```

It has not been built in this repository, which has no Android SDK, so build Mochy once after applying it.
