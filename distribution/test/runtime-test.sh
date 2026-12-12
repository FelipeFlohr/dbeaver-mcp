#!/bin/sh
set -eu
unset CDPATH

runtime="$1"
distribution=$(cd -P -- "$(dirname -- "$0")/.." && pwd -P)
expected=$(sh "$distribution/runtime-modules.sh")
present=$("$runtime/bin/java" --list-modules | sed 's/@.*//')

missing=0
for module in $expected; do
  if ! printf '%s\n' "$present" | grep -qx "$module"; then
    printf 'MISSING: %s\n' "$module"
    missing=$((missing + 1))
  fi
done
if [ "$missing" -gt 0 ] || [ -z "$expected" ]; then
  exit 1
fi
echo 'RUNTIME TESTS OK'
