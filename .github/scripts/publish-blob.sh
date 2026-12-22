#!/usr/bin/env bash
# Store a build output as an unreferenced git blob (no branch, tag or release changes) so it can be
# fetched through the GitHub API, and print its id as an annotation.
set -euo pipefail
file="$1"
title="$2"
[ -f "$file" ] || { echo "::warning::$file not found"; exit 0; }
python3 - "$file" <<'PY'
import base64, json, sys
data = base64.b64encode(open(sys.argv[1], 'rb').read()).decode()
json.dump({'content': data, 'encoding': 'base64'}, open('blob.json', 'w'))
PY
sha=$(gh api "repos/$GITHUB_REPOSITORY/git/blobs" --input blob.json --jq .sha)
rm blob.json
echo "::notice title=$title::$sha $(stat -c %s "$file") $(sha256sum "$file" | cut -d' ' -f1)"
