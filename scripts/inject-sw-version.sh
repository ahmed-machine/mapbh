#!/bin/bash
# Stamp the build version into the service worker and into the asset URLs of
# public/index.html. Run it AFTER the build: the version tells browsers that
# new files exist, so it must not be published before they do.
#
#   public/sw.js       const CACHE_VERSION = '<version>'
#   public/index.html  every "?v=..." on a stylesheet or script URL
#
# Safe to run more than once: each run replaces the previous version.
set -e

# Generate version string (timestamp + short git hash)
VERSION=$(date +%Y%m%d-%H%M%S)
GIT_HASH=$(git rev-parse --short HEAD 2>/dev/null || echo "dev")
BUILD_VERSION="${VERSION}-${GIT_HASH}"

SW_FILE="public/sw.js"
INDEX_FILE="public/index.html"

for f in "$SW_FILE" "$INDEX_FILE"; do
  if [ ! -f "$f" ]; then
    echo "Error: $f not found (run this from the project root)"
    exit 1
  fi
done

# Service worker: the cache version, and the comment that shows it
sed -E -i.bak \
  -e "s/^const CACHE_VERSION = '[^']*';/const CACHE_VERSION = '${BUILD_VERSION}';/" \
  -e "s/^\/\/ Version: [^ ]+ /\/\/ Version: ${BUILD_VERSION} /" \
  "$SW_FILE"

# index.html: ?v=BUILD_TIMESTAMP, or a version stamped earlier
sed -E -i.bak "s/\?v=[A-Za-z0-9._-]+/?v=${BUILD_VERSION}/g" "$INDEX_FILE"

rm -f "${SW_FILE}.bak" "${INDEX_FILE}.bak"

if ! grep -q "const CACHE_VERSION = '${BUILD_VERSION}';" "$SW_FILE"; then
  echo "Error: could not stamp $SW_FILE"
  exit 1
fi

echo "✓ Build versioned: $BUILD_VERSION"
echo "  Updated: $SW_FILE"
echo "  Updated: $INDEX_FILE ($(grep -o "?v=${BUILD_VERSION}" "$INDEX_FILE" | wc -l | tr -d ' ') URLs)"
