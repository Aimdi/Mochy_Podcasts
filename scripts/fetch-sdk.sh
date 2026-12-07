#!/bin/sh
# gets the mochypck SDK at the commit this project is tested against, into sdk/mochypck
set -e
cd "$(dirname "$0")/.."

SDK_REPO="https://github.com/realidkroo/mochypck.git"
SDK_COMMIT="d5f80e93a5fb65c5f901b893fe2272ed1a6a3790"

if [ ! -d sdk/mochypck/.git ]; then
  mkdir -p sdk
  git clone "$SDK_REPO" sdk/mochypck
fi
git -C sdk/mochypck fetch --quiet origin
git -C sdk/mochypck checkout --quiet "$SDK_COMMIT"
echo "mochypck SDK ready at sdk/mochypck ($SDK_COMMIT)"
