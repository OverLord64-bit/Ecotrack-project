#!/usr/bin/env bash
# End-to-end test of the whole stack (docker compose up --build): SOAP (municipal-service), gRPC (collection-service),
# REST through the api-gateway (report-service), the live SSE stream, CORS, and the full flow
# REST -> gRPC -> SOAP.  Usage: bash scripts/smoke-test.sh
# Tip: SIMULATION_STEP_SECONDS=3 in .env makes the collection finish quickly. SSE_SECONDS (default 40) is how long the
# event stream is observed; it must be longer than the gateway's 30 s response timeout.
set -euo pipefail
cd "$(dirname "$0")"
source ./lib.sh
SSE_SECONDS="${SSE_SECONDS:-40}"
WORK="$(mktemp -d)"; trap 'rm -rf "$WORK"' EXIT

echo "== 1. Everything is up"
wait_for_url "$MUNICIPAL/actuator/health" "municipal-service"
wait_for_url "$COLLECTION_ACTUATOR/actuator/health" "collection-service"
wait_for_url "$REPORT_ACTUATOR/actuator/health" "report-service"
wait_for_url "$GATEWAY/actuator/health" "api-gateway"
wait_for_url "$FRONTEND/" "frontend"

echo "== 2. SOAP contract (WSDL generated from the XSD, Faults)"
WSDL="$(curl -fsS "$MUNICIPAL/ws/municipal.wsdl")"
assert_contains "$WSDL" "SubmitCollectionRecord" "WSDL lists SubmitCollectionRecord"
assert_contains "$WSDL" "GetRecordStatus" "WSDL lists GetRecordStatus"
assert_contains "$(soap '<m:SubmitCollectionRecordRequest><m:recordId>not-a-uuid</m:recordId></m:SubmitCollectionRecordRequest>')" "Fault" "a message that breaks the XSD returns a SOAP Fault"
FUTURE="$(soap '<m:SubmitCollectionRecordRequest><m:recordId>11111111-1111-1111-1111-111111111111</m:recordId><m:reportId>11111111-1111-1111-1111-111111111111</m:reportId><m:collectionId>11111111-1111-1111-1111-111111111111</m:collectionId><m:completedAt>2099-01-01T10:00:00Z</m:completedAt></m:SubmitCollectionRecordRequest>')"
assert_contains "$FUTURE" "RecordRejectedFault" "a business rule violation returns RecordRejectedFault"

echo "== 3. The municipal system stores a record exactly once"
RECORD="$(uuid)"; REPORT="$(uuid)"
assert_eq "$(soap_record_found "$RECORD")" "found>false<" "an unknown record is not found"
FIRST="$(soap_submit "$RECORD" "$REPORT")"
assert_contains "$FIRST" "accepted>true<" "a valid record is accepted"
assert_contains "$FIRST" "duplicate>false<" "the first submission is not a duplicate"
REF="$(echo "$FIRST" | soap_reference)"
assert_contains "$REF" "MUN-" "municipal reference received: $REF"
assert_eq "$(soap_record_found "$RECORD")" "found>true<" "GetRecordStatus finds the record"
DUP="$(soap_submit "$RECORD" "$REPORT")"
assert_contains "$DUP" "duplicate>true<" "re-sending the same record is flagged duplicate"
assert_contains "$DUP" "$REF" "and returns the same reference"

echo "== 4. gRPC (collection-service, server reflection)"
if command -v grpcurl >/dev/null; then
  assert_contains "$(grpcurl -plaintext localhost:9090 list)" "ecotrack.collection.v1.CollectionService" "reflection lists CollectionService"
else
  echo "  skipped: grpcurl not installed (bash scripts/grpcurl-examples.sh exercises every method)"
fi

echo "== 5. Two separate spaces, each with its own login"
assert_eq "$(http_code "$CITIZEN_API/reports")" "401" "the citizen space needs a citizen session"
assert_eq "$(http_code "$AGENT_API/reports")" "401" "the agent space needs an agent session"
assert_eq "$(http_code "$API/reports")" "404" "the old shared /api/v1/reports is gone"
assert_eq "$(http_code "$API/events")" "404" "the old shared event stream is gone"
assert_eq "$(http_code -X POST "$AGENT_API/auth/login" -H 'Content-Type: application/json' -d '{"username":"agent","password":"wrong"}')" "401" "a wrong agent password is refused"
citizen_signup "$CITIZEN_JAR"; pass "citizen account created and signed in"
citizen_signup "$OTHER_CITIZEN_JAR"; pass "a second citizen account created"
agent_login; pass "agent signed in"
assert_eq "$(as_citizen -fsS "$CITIZEN_API/auth/me" | jq -r .role)" "CITIZEN" "the citizen session is a CITIZEN"
assert_eq "$(as_agent -fsS "$AGENT_API/auth/me" | jq -r .role)" "AGENT" "the agent session is an AGENT"
CITIZEN_TOKEN="$(awk '$6=="ECOTRACK_CITIZEN_SESSION"{print $7}' "$CITIZEN_JAR")"
assert_eq "$(http_code -H "Cookie: ECOTRACK_AGENT_SESSION=$CITIZEN_TOKEN" "$AGENT_API/reports")" "401" "a citizen session is refused by the agent space"
assert_eq "$(http_code -X POST "$CITIZEN_API/auth/login" -H 'Content-Type: application/json' -d "{\"email\":\"$AGENT_USERNAME\",\"password\":\"$AGENT_PASSWORD\"}")" "401" "agent credentials do not work on the citizen login"

echo "== 6. REST contract through the gateway: codes and the single error format"
assert_eq "$(as_citizen "$CITIZEN_API/reports" -X POST -sS -o /dev/null -w '%{http_code}' -H 'Content-Type: application/json' -d '{}')" "400" "an invalid report body returns 400"
ERR="$(as_citizen -sS -X POST "$CITIZEN_API/reports" -H 'Content-Type: application/json' -d '{}')"
assert_eq "$(echo "$ERR" | jq -r '(.fieldErrors | length) > 0')" "true" "the 400 lists the invalid fields (fieldErrors)"
assert_eq "$(echo "$ERR" | jq -r '.path')" "/api/v1/citizen/reports" "the error body carries the request path"
assert_eq "$(as_agent -sS -o /dev/null -w '%{http_code}' "$AGENT_API/reports/$(uuid)")" "404" "an unknown report returns 404"
assert_eq "$(as_agent -sS -o /dev/null -w '%{http_code}' "$AGENT_API/reports/not-a-uuid")" "400" "a malformed id returns 400"
assert_eq "$(as_citizen -sS -o /dev/null -w '%{http_code}' "$CITIZEN_API/collection-points")" "200" "citizens can read the collection points"
assert_eq "$(as_citizen -sS -o /dev/null -w '%{http_code}' -X POST "$CITIZEN_API/collection-points" -H 'Content-Type: application/json' -d '{}')" "405" "citizens cannot manage collection points"
assert_eq "$(as_agent -sS -o /dev/null -w '%{http_code}' -X POST "$AGENT_API/reports/$(uuid)/validate" -H 'Content-Type: application/json' -d "$(validate_payload)")" "404" "validating an unknown report returns 404"
assert_eq "$(as_citizen -sS -o /dev/null -w '%{http_code}' -X POST "$CITIZEN_API/reports" -H 'Content-Type: application/json' \
  -d '{"description":"created by the smoke test","wasteCategory":"OTHER","latitude":36.8,"longitude":10.18}')" "201" "a valid report returns 201"

echo "== 7. CORS through the gateway"
CORS="$(as_agent -sS -D - -o /dev/null -H "Origin: $FRONTEND" "$AGENT_API/reports?size=1" | tr -d '\r')"
assert_contains "$(echo "$CORS" | tr 'A-Z' 'a-z')" "access-control-allow-origin: $FRONTEND" "the frontend origin is allowed"
PREFLIGHT="$(http_code -X OPTIONS "$CITIZEN_API/reports" -H "Origin: $FRONTEND" -H 'Access-Control-Request-Method: POST' -H 'Access-Control-Request-Headers: content-type')"
assert_eq "$PREFLIGHT" "200" "the preflight request is accepted"

echo "== 8. A citizen only sees their own reports, without the agents' work"
REJ="$(new_report)"
assert_eq "$(report_field "$REJ" status)" "SUBMITTED" "a new report is SUBMITTED (agent view)"
assert_eq "$(citizen_stage "$REJ")" "RECEIVED" "and RECEIVED for its citizen"
assert_eq "$(curl -b "$OTHER_CITIZEN_JAR" -sS -o /dev/null -w '%{http_code}' "$CITIZEN_API/reports/$REJ")" "404" "another citizen cannot open it (404)"
assert_eq "$(curl -b "$OTHER_CITIZEN_JAR" -fsS "$CITIZEN_API/reports" | jq -r --arg id "$REJ" '[.items[] | select(.id == $id)] | length')" "0" "nor see it in their list"
assert_eq "$(as_agent -sS -o /dev/null -w '%{http_code}' -X POST "$AGENT_API/reports/$REJ/reject" -H 'Content-Type: application/json' -d '{"comment":""}')" "400" "a rejection without a comment returns 400"
assert_eq "$(as_agent -sS -o /dev/null -w '%{http_code}' -X POST "$AGENT_API/reports/$REJ/reject" -H 'Content-Type: application/json' -d '{"comment":"internal note: duplicate"}')" "200" "a rejection with a comment returns 200"
assert_eq "$(report_field "$REJ" status)" "REJECTED" "the report is REJECTED"
CITIZEN_VIEW="$(as_citizen -fsS "$CITIZEN_API/reports/$REJ")"
assert_eq "$(echo "$CITIZEN_VIEW" | jq -r .report.stage)" "CLOSED" "the citizen sees it CLOSED"
[[ "$CITIZEN_VIEW" != *"internal note"* ]] && pass "the agent's comment is not in the citizen view" || fail "the citizen view leaks the agent's comment"
assert_eq "$(echo "$CITIZEN_VIEW" | jq -r '[.. | objects | keys[]] | map(select(. == "status" or . == "changedBy" or . == "comment" or . == "transmissionStatus" or . == "collectionId")) | length')" "0" "no workflow field is in the citizen view"
assert_eq "$(as_citizen -sS -o /dev/null -w '%{http_code}' -X POST "$CITIZEN_API/reports/$REJ/validate" -H 'Content-Type: application/json' -d "$(validate_payload)")" "404" "a citizen cannot validate reports"
assert_eq "$(as_agent -sS -o /dev/null -w '%{http_code}' -X POST "$AGENT_API/reports/$REJ/validate" -H 'Content-Type: application/json' -d "$(validate_payload)")" "409" "a rejected report cannot be validated (409)"

echo "== 9. Photo upload"
PHOTO_REPORT="$(new_report)"
printf 'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==' | base64 -d > "$WORK/pixel.png"
echo "not an image" > "$WORK/note.txt"
assert_eq "$(as_citizen -sS -o /dev/null -w '%{http_code}' -X POST "$CITIZEN_API/reports/$PHOTO_REPORT/photo" -F "file=@$WORK/note.txt;type=text/plain")" "415" "a non-image upload is refused (415)"
assert_eq "$(curl -b "$OTHER_CITIZEN_JAR" -sS -o /dev/null -w '%{http_code}' -X POST "$CITIZEN_API/reports/$PHOTO_REPORT/photo" -F "file=@$WORK/pixel.png;type=image/png")" "404" "another citizen cannot add a photo"
assert_eq "$(as_citizen -sS -o /dev/null -w '%{http_code}' -X POST "$CITIZEN_API/reports/$PHOTO_REPORT/photo" -F "file=@$WORK/pixel.png;type=image/png")" "200" "a PNG upload is accepted"
assert_contains "$(report_field "$PHOTO_REPORT" photoUrl)" "/api/v1/agent/" "the agent view links the photo in the agent space"
assert_eq "$(as_agent -sS -o /dev/null -w '%{http_code}' "$AGENT_API/reports/$PHOTO_REPORT/photo")" "200" "the agent can download the photo"
assert_eq "$(as_citizen -sS -o /dev/null -w '%{http_code}' "$CITIZEN_API/reports/$PHOTO_REPORT/photo")" "200" "its citizen can download the photo"

echo "== 10. Full flow: REST -> gRPC -> SOAP, with both live SSE streams open"
# curl exits with 28 when --max-time is reached, which means the stream was still open (errexit must not hide it)
( if as_agent -sSN --max-time "$SSE_SECONDS" "$AGENT_API/events" > "$WORK/sse.txt" 2>/dev/null; then echo 0 > "$WORK/sse.rc"; else echo $? > "$WORK/sse.rc"; fi ) &
SSE_PID=$!
( curl -b "$OTHER_CITIZEN_JAR" -sSN --max-time "$SSE_SECONDS" "$CITIZEN_API/events" > "$WORK/other-sse.txt" 2>/dev/null || true ) &
OTHER_SSE_PID=$!
( as_citizen -sSN --max-time "$SSE_SECONDS" "$CITIZEN_API/events" > "$WORK/citizen-sse.txt" 2>/dev/null || true ) &
CITIZEN_SSE_PID=$!
sleep 2
ID="$(new_report)"; pass "report created: $ID"
assert_eq "$(report_field "$ID" status)" "SUBMITTED" "the report starts SUBMITTED"
VALIDATED="$(validate_report "$ID")"
assert_eq "$(echo "$VALIDATED" | jq -r .status)" "PLANNED" "validate plans a collection through gRPC (PLANNED)"
COLLECTION_ID="$(echo "$VALIDATED" | jq -r .collectionId)"
assert_contains "$COLLECTION_ID" "-" "the report carries the collection id: $COLLECTION_ID"
assert_eq "$(citizen_stage "$ID")" "SCHEDULED" "the citizen sees the collection SCHEDULED"
wait_until "the report becomes RESOLVED (collection simulated to COMPLETED)" "RESOLVED" 180 report_field "$ID" status
assert_eq "$(citizen_stage "$ID")" "COLLECTED" "the citizen sees it COLLECTED"
assert_eq "$(as_agent -fsS "$AGENT_API/reports/$ID/collection" | jq -r .status)" "COMPLETED" "GET /collection reports COMPLETED"
wait_until "the record is sent to the municipal system (SOAP)" "TRANSMITTED" 90 report_field "$ID" transmissionStatus
assert_contains "$(report_field "$ID" transmissionReference)" "MUN-" "the report holds the municipal reference"
assert_eq "$(soap_record_found "$COLLECTION_ID")" "found>true<" "the municipal system holds the record for the collection"
assert_eq "$(as_agent -fsS "$AGENT_API/reports/$ID/history" | jq -r 'length >= 2')" "true" "the agent history lists the status changes"
assert_eq "$(as_citizen -fsS "$CITIZEN_API/reports/$ID" | jq -r '[.progress[].stage] | join(",")')" "RECEIVED,SCHEDULED,IN_PROGRESS,COLLECTED" "the citizen sees each progress stage"
assert_eq "$(as_citizen -fsS "$FRONTEND/api/v1/citizen/reports/$ID" | jq -r .report.id)" "$ID" "the same report is reachable through the frontend proxy"

echo "== 11. SSE streams"
wait "$SSE_PID" "$CITIZEN_SSE_PID" "$OTHER_SSE_PID" || true
assert_eq "$(cat "$WORK/sse.rc" 2>/dev/null || echo missing)" "28" "the stream stayed open for ${SSE_SECONDS}s, past the gateway's 30 s response timeout"
SSE="$(cat "$WORK/sse.txt")"
assert_contains "$SSE" "$ID" "agent events carry the id of the report followed above"
assert_contains "$SSE" "RESOLVED" "the RESOLVED change was pushed live to agents"
CSSE="$(cat "$WORK/citizen-sse.txt")"
assert_contains "$CSSE" "$ID" "the citizen received live events for their report"
assert_contains "$CSSE" "COLLECTED" "with the COLLECTED stage"
[[ "$CSSE" != *"transmission"* && "$CSSE" != *"collectionId"* ]] && pass "citizen events carry no workflow detail" || fail "citizen events leak workflow detail"
[[ "$(cat "$WORK/other-sse.txt")" != *"$ID"* ]] && pass "another citizen received nothing about it" || fail "another citizen received someone else's events"

echo "== 12. Front end: two separate interfaces"
assert_eq "$(http_code "$FRONTEND/citizen/reports")" "200" "the citizen interface is served at /citizen/"
assert_eq "$(http_code "$FRONTEND/agent/")" "200" "the agent interface is served at /agent/"
assert_contains "$(curl -fsS "$FRONTEND/citizen/")" "Espace citoyen" "the citizen page is the citizen app"
assert_contains "$(curl -fsS "$FRONTEND/agent/reports/x")" "Espace agent" "agent deep links load the agent app"

echo "== 13. Health"
for url in "$MUNICIPAL/actuator/health" "$COLLECTION_ACTUATOR/actuator/health" "$REPORT_ACTUATOR/actuator/health" "$GATEWAY/actuator/health"; do
  assert_contains "$(curl -fsS "$url")" '"status":"UP"' "$url is UP"
done

echo; echo "All smoke tests passed."