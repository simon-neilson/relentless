#!/usr/bin/env bash
# Samples the API's memory, heap after GC and connection pool every 30 seconds while a test runs,
# one JSON line each, for check.py. Usage: svt/sample.sh <out.jsonl> (stop it with kill).
set -u
out="$1"
metric() {
  curl -sf "http://localhost:8081/actuator/metrics/$1" | python3 -c 'import json,sys; print(json.load(sys.stdin)["measurements"][0]["value"])' 2>/dev/null || echo null
}
while true; do
  container=$(docker stats --no-stream --format '{{.MemUsage}}' relentless-svt-api-1 2>/dev/null | cut -d/ -f1 | tr -d ' ')
  printf '{"at":%s,"liveDataBytes":%s,"heapUsedBytes":%s,"poolActive":%s,"poolPending":%s,"poolTimeouts":%s,"container":"%s"}\n' \
    "$(date +%s)" "$(metric jvm.gc.live.data.size)" "$(metric 'jvm.memory.used?tag=area:heap')" \
    "$(metric hikaricp.connections.active)" "$(metric hikaricp.connections.pending)" \
    "$(metric hikaricp.connections.timeout)" "$container" >> "$out"
  sleep 30
done
