#!/bin/sh
set -eu
unset CDPATH

output="$1"
script_dir=$(cd -P -- "$(dirname -- "$0")" && pwd -P)
jlink_command="jlink"
if [ -n "${JAVA_HOME:-}" ]; then
  jlink_command="$JAVA_HOME/bin/jlink"
fi
modules=$(sh "$script_dir/runtime-modules.sh" | paste -sd, -)

rm -rf "$output"
"$jlink_command" \
  --add-modules "$modules" \
  --strip-debug \
  --no-header-files \
  --no-man-pages \
  --compress=zip-6 \
  --output "$output"
