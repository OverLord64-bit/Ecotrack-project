#!/usr/bin/env bash
# Shared helpers for the scripts in this folder. Needs: bash, curl, jq.
# Works on Linux, macOS, and Windows through Git Bash or WSL.

MUNICIPAL="${MUNICIPAL:-http://localhost:8083}"
COLLECTION_ACTUATOR="${COLLECTION_ACTUATOR:-http://localhost:8082}"
FRONTEND="${FRONTEND:-http://localhost:3000}"
GATEWAY="${GATEWAY:-http://localhost:8080}"
REPORT_ACTUATOR="${REPORT_ACTUATOR:-http://localhost:8081}"
API="$GATEWAY/api/v1"

for tool in curl jq; do
  command -v "$tool" >/dev/null || { echo "missing tool: $tool"; exit 2; }
done

pass() { echo "  ok: $*"; }
fail() { echo "  FAIL: $*" >&2; exit 1; }

assert_eq() {  # actual expected label
  [[ "$1" == "$2" ]] && pass "$3" || fail "$3 (expected '$2', got '$1')"
}
assert_contains() {  # haystack needle label
  [[ "$1" == *"$2"* ]] && pass "$3" || { echo "$1" >&2; fail "$3 (missing '$2')"; }
}

wait_for_url() {  # url name [attempts]
  local attempts="${3:-60}"
  for _ in $(seq 1 "$attempts"); do
    curl -fsS -o /dev/null "$1" 2>/dev/null && { pass "$2 is up"; return; }
    sleep 3
  done
  fail "$2 did not become ready"
}

# poll until a command prints the wanted value. usage: wait_until "description" wanted timeout_s command...
wait_until() {
  local label="$1" wanted="$2" timeout="$3"; shift 3
  local end=$((SECONDS + timeout)) got=""
  while (( SECONDS < end )); do
    got="$("$@" 2>/dev/null || true)"
    [[ "$got" == "$wanted" ]] && { pass "$label"; return; }
    sleep 2
  done
  fail "$label (waited ${timeout}s, last value '$got')"
}

uuid() { cat /proc/sys/kernel/random/uuid 2>/dev/null || uuidgen | tr 'A-Z' 'a-z'; }

soap() {  # xml-body-of-envelope -> response (does not fail on SOAP faults)
  curl -sS -X POST "$MUNICIPAL/ws" -H 'Content-Type: text/xml; charset=utf-8' \
    -d "<soapenv:Envelope xmlns:soapenv=\"http://schemas.xmlsoap.org/soap/envelope/\" xmlns:m=\"http://ecotrack.example/municipal\"><soapenv:Header/><soapenv:Body>$1</soapenv:Body></soapenv:Envelope>"
}
soap_record_found() {  # recordId -> "found>true<" when the municipal system knows it
  soap "<m:GetRecordStatusRequest><m:recordId>$1</m:recordId></m:GetRecordStatusRequest>" | grep -o 'found>[a-z]*<' | head -1
}
soap_reference() {  # raw SubmitCollectionRecord response -> the municipal reference it carries
  grep -o 'municipalReference>[^<]*' | head -1 | cut -d'>' -f2
}
soap_submit() {  # recordId reportId -> raw response
  soap "<m:SubmitCollectionRecordRequest><m:recordId>$1</m:recordId><m:reportId>$2</m:reportId><m:collectionId>$1</m:collectionId><m:completedAt>2026-01-01T10:00:00Z</m:completedAt></m:SubmitCollectionRecordRequest>"
}

# ---- REST helpers (through the api-gateway) ----
http_code() {  # curl arguments -> HTTP status code only (never fails on 4xx/5xx)
  curl -sS -o /dev/null -w '%{http_code}' "$@"
}
future_date() {  # ISO-8601 UTC timestamp one hour ahead (GNU date, then BSD/macOS date)
  date -u -d '+1 hour' +%Y-%m-%dT%H:%M:%SZ 2>/dev/null || date -u -v+1H +%Y-%m-%dT%H:%M:%SZ
}
validate_payload() { printf '{"scheduledFor":"%s","priority":"PRIORITY_NORMAL"}' "$(future_date)"; }
new_report() {  # -> id of a freshly created report
  curl -fsS -X POST "$API/reports" -H 'Content-Type: application/json' \
    -d '{"reporterName":"scripts","description":"illegal dumping (script)","wasteCategory":"BULKY","latitude":36.8065,"longitude":10.1815,"address":"1 Test Street"}' | jq -r .id
}
validate_report() {  # id -> response body (does not fail on 4xx)
  curl -sS -X POST "$API/reports/$1/validate" -H 'Content-Type: application/json' -d "$(validate_payload)"
}
report_field() {  # id jq-field -> value ("" when absent), e.g. report_field "$ID" status
  curl -fsS "$API/reports/$1" | jq -r ".$2 // empty"
}