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

## new-sources-get-asked.patch

**What's wrong:** Mochy slots a newly installed audio source into the Stream order "just ahead of youtube". But the catalog pack (Mochy Essentials' `mochy.innertube`) sits in that order too, right before `youtube`, and the stream walk stops at the catalog. So a new source lands behind it and is never asked for a song. For Podcasts, that means an episode YouTube doesn't have can't play until you drag Podcasts up by hand.

**What it changes:** a new source goes ahead of the active catalog as well as ahead of `youtube`. 1 file, 4 lines. Made against the same commit as the patch above, and not built here either.

Watch out: Mochy keeps its module list in the Stream order, and takes the first catalog in the module list as the app's catalog. A new source that is also a catalog would take over the app once it's ahead of the current one. Mochy may want to keep catalogs out of this, or stop tying the catalog choice to that order.

## Not a patch: modules installed before 10.1 never get placed

`GraphMigration.build` marks every module already installed as "seen" in every stack (`withSeen(slot, present(slot))`), and only puts the old Home & Search provider and the catalog into Search and Home. `GraphCompiler.placeNew` skips seen modules, so a service integration installed before the update never gets a search chip or Home shelves, and updating the module doesn't change that. Only removing and adding it again (which calls `forget`) does. This pack works around it by changing its module id in 1.6.0. Mochy could put services that can search or fill Home into those stacks during the migration, or leave them out of "seen".
