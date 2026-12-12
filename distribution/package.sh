#!/bin/sh
set -eu

if [ "$#" -ne 3 ]; then
  echo "usage: package.sh <version> <system> <architecture>" >&2
  exit 2
fi

version="$1"
system="$2"
architecture="$3"
distribution=$(cd -P -- "$(dirname -- "$0")" && pwd -P)
root=$(dirname -- "$distribution")
dist="$root/target/dist"
tree="$dist/dbeaver-mcp"
archive="$dist/dbeaver-mcp-$version-$system-$architecture.zip"

rm -rf "$tree" "$archive"
mkdir -p "$tree/bin" "$tree/app" "$tree/databases"
cp "$distribution/bin/dbeaver-mcp" "$distribution/bin/dbeaver-mcp.cmd" "$tree/bin/"
chmod +x "$tree/bin/dbeaver-mcp"
"$distribution/jlink.sh" "$tree/runtime"
cp -R "$root/dbeaver-mcp/target/quarkus-app/." "$tree/app/"
cp "$distribution/databases/README.md" "$tree/databases/"
cp -R "$root/examples" "$tree/examples"
cp "$root/LICENSE" "$root/README.md" "$tree/"

(cd "$dist" && zip -qr "$archive" dbeaver-mcp)
echo "$archive"
