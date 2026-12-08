#!/usr/bin/env bash
# Shared helpers for the scripts in this folder. Needs: bash, curl, jq.
# Works on Linux, macOS, and Windows through Git Bash or WSL.

MUNICIPAL="${MUNICIPAL:-http://localhost:8083}"
COLLECTION_ACTUATOR="${COLLECTION_ACTUATOR:-http://localhost:8082}"
FRONTEND="${FRONTEND:-http://localhost:3000}"
GATEWAY="${GATEWAY:-http://localhost:8080}"
REPORT_ACTUATOR="${REPORT_ACTUATOR:-http://localhost:8081}"
API="$GATEWAY/api/v1"
CITIZEN_API="$API/citizen"   # citizen space: own reports only, needs a citizen session
AGENT_API="$API/agent"       # agent space: all reports and workflow, needs an agent session
AGENT_USERNAME="${AGENT_USERNAME:-agent}"
AGENT_PASSWORD="${AGENT_PASSWORD:-change-me-agent}"
# one cookie jar per space (each space has its own session cookie)
JARS="$(mktemp -d)"
CITIZEN_JAR="$JARS/citizen"; AGENT_JAR="$JARS/agent"; OTHER_CITIZEN_JAR="$JARS/other-citizen"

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

# ---- sessions ----
citizen_signup() {  # cookie-jar -> registers a fresh citizen account and keeps its session in the jar
  curl -fsS -c "$1" -X POST "$CITIZEN_API/auth/register" -H 'Content-Type: application/json' \
    -d "{\"email\":\"script-$(uuid)@example.org\",\"fullName\":\"Script Citizen\",\"password\":\"script-password\"}" >/dev/null
}
agent_login() {  # -> agent session in $AGENT_JAR
  curl -fsS -c "$AGENT_JAR" -X POST "$AGENT_API/auth/login" -H 'Content-Type: application/json' \
    -d "{\"username\":\"$AGENT_USERNAME\",\"password\":\"$AGENT_PASSWORD\"}" >/dev/null
}
as_citizen() { curl -b "$CITIZEN_JAR" "$@"; }
as_agent() { curl -b "$AGENT_JAR" "$@"; }

# ---- REST helpers (through the api-gateway) ----
http_code() {  # curl arguments -> HTTP status code only (never fails on 4xx/5xx)
  curl -sS -o /dev/null -w '%{http_code}' "$@"
}
future_date() {  # ISO-8601 UTC timestamp one hour ahead (GNU date, then BSD/macOS date)
  date -u -d '+1 hour' +%Y-%m-%dT%H:%M:%SZ 2>/dev/null || date -u -v+1H +%Y-%m-%dT%H:%M:%SZ
}
validate_payload() { printf '{"scheduledFor":"%s","priority":"PRIORITY_NORMAL"}' "$(future_date)"; }
new_report() {  # -> id of a freshly created report (submitted by the script citizen)
  as_citizen -fsS -X POST "$CITIZEN_API/reports" -H 'Content-Type: application/json' \
    -d '{"description":"illegal dumping (script)","wasteCategory":"BULKY","latitude":36.8065,"longitude":10.1815,"address":"1 Test Street"}' | jq -r .id
}
validate_report() {  # id -> response body (does not fail on 4xx)
  as_agent -sS -X POST "$AGENT_API/reports/$1/validate" -H 'Content-Type: application/json' -d "$(validate_payload)"
}
report_field() {  # id jq-field -> value ("" when absent), agent view, e.g. report_field "$ID" status
  as_agent -fsS "$AGENT_API/reports/$1" | jq -r ".$2 // empty"
}
citizen_stage() {  # id -> the stage the citizen sees (RECEIVED, SCHEDULED, IN_PROGRESS, COLLECTED, CLOSED)
  as_citizen -fsS "$CITIZEN_API/reports/$1" | jq -r '.report.stage // empty'
}
