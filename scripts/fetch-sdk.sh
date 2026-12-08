#!/bin/sh
# gets what the pack is built against, at the commits this project is tested with:
#   sdk/mochypck     the mochypck SDK, for its pack compiler
#   sdk/mochy-music  Mochy's own module api and bridge (only those two folders), which since Mochy 10.1 know
#                    "service integrations": what lets Podcasts sit next to YouTube Music in search and on Home
set -e
cd "$(dirname "$0")/.."

SDK_REPO="https://github.com/realidkroo/mochypck.git"
SDK_COMMIT="d5f80e93a5fb65c5f901b893fe2272ed1a6a3790"

APP_REPO="https://github.com/realidkroo/mochy-music.git"
# mochy-10.1.0
APP_COMMIT="c534cb8566d544e48a311062b4d08c0df84c5171"

if [ ! -d sdk/mochypck/.git ]; then
  mkdir -p sdk
  git clone "$SDK_REPO" sdk/mochypck
fi
git -C sdk/mochypck fetch --quiet origin
git -C sdk/mochypck checkout --quiet "$SDK_COMMIT"
echo "mochypck SDK ready at sdk/mochypck ($SDK_COMMIT)"

if [ ! -d sdk/mochy-music/.git ]; then
  rm -rf sdk/mochy-music
  # the app is big: only the two folders a pack needs are checked out, and only the files of the one commit
  git clone --quiet --filter=blob:none --no-checkout "$APP_REPO" sdk/mochy-music
  git -C sdk/mochy-music sparse-checkout set modules/api modules/bridge
fi
git -C sdk/mochy-music fetch --quiet --filter=blob:none origin "$APP_COMMIT"
git -C sdk/mochy-music checkout --quiet "$APP_COMMIT"
echo "Mochy's module api ready at sdk/mochy-music ($APP_COMMIT)"
