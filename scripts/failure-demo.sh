#!/usr/bin/env bash
# Resilience demonstration: stop each downstream service, watch the fallbacks, restart, check that nothing is lost
# and nothing is duplicated.  Needs the stack from `docker compose up` and the docker CLI.
# Usage: bash scripts/failure-demo.sh
set -euo pipefail
cd "$(dirname "$0")"
source ./lib.sh
COMPOSE="docker compose -f ../docker-compose.yml"
# whatever happens, leave the stack running again
trap '$COMPOSE start >/dev/null 2>&1 || true' EXIT

wait_for_url "$MUNICIPAL/actuator/health" "municipal-service"
wait_for_url "$COLLECTION_ACTUATOR/actuator/health" "collection-service"
wait_for_url "$REPORT_ACTUATOR/actuator/health" "report-service"
wait_for_url "$GATEWAY/actuator/health" "api-gateway"
citizen_signup "$CITIZEN_JAR"; pass "citizen signed in"
agent_login; pass "agent signed in"

echo "== A. municipal-service goes down and comes back"
RECORD="$(uuid)"; REPORT="$(uuid)"
REF="$(soap_submit "$RECORD" "$REPORT" | soap_reference)"
assert_contains "$REF" "MUN-" "record stored before the outage: $REF"
$COMPOSE stop municipal-service >/dev/null
pass "municipal-service stopped"
curl -fsS --max-time 3 "$MUNICIPAL/actuator/health" >/dev/null 2>&1 && fail "municipal-service still answers" || pass "SOAP endpoint is unreachable while stopped"
$COMPOSE start municipal-service >/dev/null
wait_for_url "$MUNICIPAL/actuator/health" "municipal-service"
assert_eq "$(soap_record_found "$RECORD")" "found>true<" "the record survived the restart (PostgreSQL)"
DUP="$(soap_submit "$RECORD" "$REPORT")"
assert_contains "$DUP" "duplicate>true<" "a replay is recognised as a duplicate: still ONE record"
assert_contains "$DUP" "$REF" "and returns the same reference"

echo "== B. collection-service goes down and comes back"
$COMPOSE stop collection-service >/dev/null
pass "collection-service stopped"
curl -fsS --max-time 3 "$COLLECTION_ACTUATOR/actuator/health" >/dev/null 2>&1 && fail "collection-service still answers" || pass "collection-service is unreachable while stopped"
$COMPOSE start collection-service >/dev/null
wait_for_url "$COLLECTION_ACTUATOR/actuator/health" "collection-service"
assert_contains "$(curl -fsS "$COLLECTION_ACTUATOR/actuator/health")" '"status":"UP"' "collection-service is UP again"

transmission_fallback() {  # id -> PENDING_TRANSMISSION once ALL retries failed, "" while the first attempts are still running
  # RecordTransmitter sets PENDING_TRANSMISSION before the first attempt and fills transmissionError only when the
  # retries are exhausted, so the status alone would match while attempt 1 is still in flight.
  as_agent -fsS "$AGENT_API/reports/$1" | jq -r 'if .transmissionStatus == "PENDING_TRANSMISSION" and ((.transmissionError // "") | length) > 0 then "PENDING_TRANSMISSION" else "" end'
}

retry_validate() {  # id -> status after another attempt (the agent clicks "Validate & plan" again)
  validate_report "$1" | jq -r '.status // empty'
}

echo "== C. gRPC outage: planning falls back to PENDING_PLANNING (circuit breaker), then recovers"
C_ID="$(new_report)"
$COMPOSE stop collection-service >/dev/null
pass "collection-service stopped"
for attempt in 1 2 3 4; do
  C_BODY="$(validate_report "$C_ID")"
  assert_eq "$(echo "$C_BODY" | jq -r .status)" "PENDING_PLANNING" "attempt $attempt: the API answers with the fallback status instead of an error"
done
assert_contains "$(echo "$C_BODY" | jq -r '.transmissionError // ""')" "temporarily unavailable" "the report explains why planning is pending"
assert_eq "$(report_field "$C_ID" collectionId)" "" "no collection was invented while the service was down"
$COMPOSE start collection-service >/dev/null
wait_for_url "$COLLECTION_ACTUATOR/actuator/health" "collection-service"
wait_until "planning succeeds once collection-service is back (the breaker closes)" "PLANNED" 150 retry_validate "$C_ID"
wait_until "the recovered report completes" "RESOLVED" 180 report_field "$C_ID" status
wait_until "and is sent to the municipal system" "TRANSMITTED" 90 report_field "$C_ID" transmissionStatus
C_COLLECTION="$(report_field "$C_ID" collectionId)"
assert_eq "$(soap_record_found "$C_COLLECTION")" "found>true<" "exactly one municipal record exists for the recovered collection"

echo "== D. SOAP outage: transmission falls back to PENDING_TRANSMISSION (retry with backoff)"
D_ID="$(new_report)"
D_BODY="$(validate_report "$D_ID")"
assert_eq "$(echo "$D_BODY" | jq -r .status)" "PLANNED" "report planned while everything is up"
D_COLLECTION="$(echo "$D_BODY" | jq -r .collectionId)"
$COMPOSE stop municipal-service >/dev/null
pass "municipal-service stopped before the collection completes"
wait_until "the collection completes (report RESOLVED) although the municipal system is down" "RESOLVED" 180 report_field "$D_ID" status
wait_until "the transmission falls back to PENDING_TRANSMISSION after its retries" "PENDING_TRANSMISSION" 90 transmission_fallback "$D_ID"
assert_eq "$(report_field "$D_ID" transmissionAttempts | jq -r '. >= 2')" "true" "the transmission was retried (attempts: $(report_field "$D_ID" transmissionAttempts))"
assert_eq "$(report_field "$D_ID" transmissionError | jq -R 'length > 0')" "true" "the report keeps the last transmission error"
$COMPOSE start municipal-service >/dev/null
wait_for_url "$MUNICIPAL/actuator/health" "municipal-service"
wait_until "the pending record is re-sent automatically (retry scheduler, every 30 s)" "TRANSMITTED" 150 report_field "$D_ID" transmissionStatus
assert_eq "$(soap_record_found "$D_COLLECTION")" "found>true<" "the municipal system holds the record"
D_REF="$(report_field "$D_ID" transmissionReference)"
assert_contains "$D_REF" "MUN-" "the report holds the municipal reference: $D_REF"
DUP="$(soap_submit "$D_COLLECTION" "$D_ID")"
assert_contains "$DUP" "duplicate>true<" "replaying the record is a duplicate: still ONE record after all the retries"
assert_contains "$DUP" "$D_REF" "with the same reference"

echo "== E. report-service goes down and comes back"
$COMPOSE stop report-service >/dev/null
pass "report-service stopped"
CODE="$(http_code -b "$AGENT_JAR" --max-time 10 "$AGENT_API/reports")"
[[ "$CODE" =~ ^5 ]] && pass "the gateway answers $CODE while report-service is down" || fail "expected a 5xx from the gateway, got $CODE"
$COMPOSE start report-service >/dev/null
wait_for_url "$REPORT_ACTUATOR/actuator/health" "report-service"
wait_until "the gateway serves reports again (sessions survive the restart)" "200" 90 http_code -b "$AGENT_JAR" "$AGENT_API/reports"
assert_eq "$(report_field "$C_ID" status)" "RESOLVED" "reports survived the restart (PostgreSQL)"
assert_eq "$(report_field "$C_ID" collectionId)" "$C_COLLECTION" "with their collection id"

echo; echo "Failure recovery demonstrated."