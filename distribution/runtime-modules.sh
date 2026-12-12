#!/bin/sh
set -eu
unset CDPATH

script_dir=$(cd -P -- "$(dirname -- "$0")" && pwd -P)
java_command="java"
if [ -n "${JAVA_HOME:-}" ]; then
  java_command="$JAVA_HOME/bin/java"
fi

patterns=$(mktemp)
trap 'rm -f "$patterns"' EXIT
sed -e 's/#.*//' -e 's/[[:space:]]//g' -e '/^$/d' -e 's/\./\\./g' -e 's/\*/.*/g' -e 's/.*/^&$/' "$script_dir/excluded-modules.txt" > "$patterns"
"$java_command" --list-modules | sed 's/@.*//' | grep -v -f "$patterns"
