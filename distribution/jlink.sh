#!/usr/bin/env sh
set -eu

output="$1"
script_dir=$(cd "$(dirname "$0")" && pwd)
modules=$(sed -e 's/#.*//' -e 's/[[:space:]]//g' -e '/^$/d' "$script_dir/modules.txt" | paste -sd, -)
jlink_command="jlink"
if [ -n "${JAVA_HOME:-}" ]; then
  jlink_command="$JAVA_HOME/bin/jlink"
fi

rm -rf "$output"
"$jlink_command" \
  --add-modules "$modules" \
  --strip-debug \
  --no-header-files \
  --no-man-pages \
  --compress=zip-6 \
  --output "$output"
