#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
for spec in mdpi:48 hdpi:72 xhdpi:96 xxhdpi:144 xxxhdpi:192; do
    dir=app/src/main/res/mipmap-${spec%:*}
    mkdir -p "$dir"
    inkscape brand/launcher.svg -w "${spec#*:}" -o "$PWD/$dir/shengjian_package.png"
done
