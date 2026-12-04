#!/usr/bin/env bash
# Measures GET latency of one API path: warmup requests are discarded, then p50/p95 are printed.
# Usage: VACATIME_ACCESS_TOKEN=<token> scripts/benchmark.sh /api/analytics/summary [warmup] [measured]
set -euo pipefail

path=${1:?API path is required, for example /api/analytics/summary}
warmup=${2:-5}
measured=${3:-100}
base_url=${BASE_URL:-http://localhost:8080}
: "${VACATIME_ACCESS_TOKEN:?Set VACATIME_ACCESS_TOKEN to a valid access token}"

samples=$(mktemp)
trap 'rm -f "$samples"' EXIT

for ((i = 0; i < warmup + measured; i++)); do
    seconds=$(curl -sf -o /dev/null -w '%{time_total}' \
        -H "Authorization: Bearer $VACATIME_ACCESS_TOKEN" "$base_url$path")
    if ((i >= warmup)); then
        echo "$seconds" >>"$samples"
    fi
done

sort -n "$samples" | awk '
    { ms[NR] = $1 * 1000 }
    END {
        p50 = ms[int(NR * 0.50 + 0.999)]
        p95 = ms[int(NR * 0.95 + 0.999)]
        printf "samples=%d p50_ms=%.1f p95_ms=%.1f\n", NR, p50, p95
    }'
