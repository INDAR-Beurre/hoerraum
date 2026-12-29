#!/bin/sh
# Stamps the CSS and JS links in index.html with a content hash, so browsers
# never combine a new page with a cached older stylesheet or script.
set -e
cd "$(dirname "$0")"
for file in styles.css app.js; do
  hash=$(sha256sum "$file" | cut -c1-10)
  sed -i "s#\"$file\(?v=[0-9a-f]*\)\{0,1\}\"#\"$file?v=$hash\"#" index.html
  grep -q "\"$file?v=$hash\"" index.html
done
