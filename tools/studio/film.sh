#!/bin/zsh
# Renders trailer scenes one after the other, each in a Blender of its own.
#
#   zsh tools/studio/film.sh <out folder> <scale> scenes...
#
# One Blender for all of them would be simpler, but the fast engine can wait for ever on its own shaders when it moves to a
# second scene. So: one each, and if no new frame turns up for five minutes that one is stopped and started again.
# Finished frames are never rendered twice.
out=$1; scale=$2; shift 2
cd "${0:A:h}/../.."
blender=${BLENDER:-/Applications/Blender.app/Contents/MacOS/Blender}
count() { ls $out/$1 2>/dev/null | grep -c png }
for scene in $@; do
  for try in 1 2 3 4; do
    nice -n 5 $blender -b -P tools/studio/film.py -- --out $out --scale $scale $scene > $out/$scene.log 2>&1 &
    pid=$!; seen=$(count $scene); quiet=0
    while kill -0 $pid 2>/dev/null; do
      sleep 5; now=$(count $scene)
      if [[ $now -gt $seen ]]; then seen=$now; quiet=0; else quiet=$((quiet + 5)); fi
      if [[ $quiet -ge 300 ]]; then echo "$scene: stuck at $seen, again"; kill -9 $pid; break; fi
    done
    wait $pid 2>/dev/null && { echo "$scene: $(count $scene) frames"; break }
  done
done
