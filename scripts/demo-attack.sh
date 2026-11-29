#!/usr/bin/env bash
set -euo pipefail

BASE_URL="${1:-http://localhost:8080}"

echo "=== 1. Legitimate traffic (Consistent Hashing across upstreams) ==="
for i in 1 2 3 4; do
  code=$(curl -s -o /dev/null -w "%{http_code}" "${BASE_URL}/?req=${i}")
  echo "  GET /?req=${i} -> HTTP ${code}"
done

echo ""
echo "=== 2. Layer-7 WAF Attack Simulation (Expected: 403 Forbidden) ==="
code_sqli=$(curl -s -o /dev/null -w "%{http_code}" "${BASE_URL}/search?q=1%20UNION%20SELECT%20password")
echo "  SQL Injection      -> HTTP ${code_sqli}"

code_trav=$(curl -s -o /dev/null -w "%{http_code}" "${BASE_URL}/%252e%252e%252fetc/passwd")
echo "  Double-Enc LFI     -> HTTP ${code_trav}"

code_xss=$(curl -s -o /dev/null -w "%{http_code}" -X POST -d '{"bio":"<script>alert(1)</script>"}' "${BASE_URL}/profile")
echo "  XSS Body Payload   -> HTTP ${code_xss}"

echo ""
echo "=== 3. Burst Flood Rate-Limit Test (Expected: 200 -> 429 Too Many Requests) ==="
for i in $(seq 1 12); do
  code=$(curl -s -o /dev/null -w "%{http_code}" "${BASE_URL}/?burst=${i}")
  echo "  Burst #${i} -> HTTP ${code}"
done

echo ""
echo "Open http://localhost:9090/ to inspect live SSE telemetry and circuit states."