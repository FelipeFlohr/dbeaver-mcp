#!/bin/sh
set -eu

distribution=$(cd -P -- "$(dirname -- "$0")/.." && pwd -P)
work=$(mktemp -d)
failures=0
trap 'rm -rf "$work"' EXIT

fail() {
  printf 'FAIL: %s\n' "$1"
  failures=$((failures + 1))
}

new_installation() {
  mkdir -p "$1/bin" "$1/app"
  cp "$distribution/bin/dbeaver-mcp" "$1/bin/"
  chmod +x "$1/bin/dbeaver-mcp"
  ln -s "$JAVA_HOME" "$1/runtime"
  cp "$work/quarkus-run.jar" "$1/app/"
}

run_launcher() {
  launcher="$1"
  shift
  rm -f "$work/report.txt"
  (cd /tmp && LAUNCHER_TEST_REPORT="$work/report.txt" "$launcher" "$@" > "$work/stdout.txt" 2> "$work/stderr.txt")
}

reported() {
  grep -Fxq -- "$1" "$work/report.txt"
}

"$JAVA_HOME/bin/javac" -d "$work/classes" "$distribution/test/fake-app/LauncherReport.java"
"$JAVA_HOME/bin/jar" --create --file "$work/quarkus-run.jar" --main-class LauncherReport -C "$work/classes" .

plain=$(cd -P -- "$work" && pwd -P)/plain
new_installation "$plain"

run_launcher "$plain/bin/dbeaver-mcp" --first second || fail "launcher exited with $?"
reported "install-dir=$plain" || fail "install-dir from another working directory: $(head -1 "$work/report.txt")"
reported "argument=--first" && reported "argument=second" || fail "plain arguments were not forwarded"
[ ! -s "$work/stdout.txt" ] || fail "stdout was not empty: $(cat "$work/stdout.txt")"
reported "max-heap-size=268435456" || fail "default max heap: $(grep max-heap-size "$work/report.txt")"

export DBEAVER_MCP_JAVA_OPTS=-Xmx512m
run_launcher "$plain/bin/dbeaver-mcp" || fail "launcher with DBEAVER_MCP_JAVA_OPTS exited with $?"
unset DBEAVER_MCP_JAVA_OPTS
reported "max-heap-size=536870912" || fail "DBEAVER_MCP_JAVA_OPTS did not override the max heap: $(grep max-heap-size "$work/report.txt")"

run_launcher "$plain/bin/dbeaver-mcp" "--dbeavermcp.dbeaver.workspace-dir=/tmp/a b" || fail "launcher exited with $?"
reported "argument=--dbeavermcp.dbeaver.workspace-dir=/tmp/a b" || fail "argument with a space arrived as $(tail -n +2 "$work/report.txt")"

mkdir -p "$work/links"
ln -s "$plain/bin/dbeaver-mcp" "$work/links/dbeaver-mcp"
ln -s "$work/links/dbeaver-mcp" "$work/links/chained"
run_launcher "$work/links/chained" || fail "launcher through a link exited with $?"
reported "install-dir=$plain" || fail "install-dir through a symbolic link: $(head -1 "$work/report.txt")"

accented="$(cd -P -- "$work" && pwd -P)/dbeaver mcp ção"
new_installation "$accented"
run_launcher "$accented/bin/dbeaver-mcp" || fail "launcher in a folder with a space and an accent exited with $?"
reported "install-dir=$accented" || fail "install-dir with a space and an accent: $(head -1 "$work/report.txt")"

rm -f "$work/report.txt"
(cd /tmp && env -i HOME="$HOME" PATH=/usr/bin:/bin LAUNCHER_TEST_REPORT="$work/report.txt" "$accented/bin/dbeaver-mcp" > "$work/stdout.txt" 2> "$work/stderr.txt") || fail "launcher in an accented folder without LANG exited with $?: $(head -3 "$work/stderr.txt")"
reported "install-dir=$accented" || fail "install-dir in an accented folder without LANG: $(head -1 "$work/report.txt" 2>/dev/null)"

if [ "$failures" -gt 0 ]; then
  exit 1
fi
echo 'LAUNCHER TESTS OK'
