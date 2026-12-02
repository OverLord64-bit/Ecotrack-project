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

echo "== 5. REST contract through the gateway: codes and the single error format"
assert_eq "$(http_code -X POST "$API/reports" -H 'Content-Type: application/json' -d '{}')" "400" "an invalid report body returns 400"
ERR="$(curl -sS -X POST "$API/reports" -H 'Content-Type: application/json' -d '{}')"
assert_eq "$(echo "$ERR" | jq -r '(.fieldErrors | length) > 0')" "true" "the 400 lists the invalid fields (fieldErrors)"
assert_eq "$(echo "$ERR" | jq -r '.path')" "/api/v1/reports" "the error body carries the request path"
assert_eq "$(http_code "$API/reports/$(uuid)")" "404" "an unknown report returns 404"
assert_eq "$(http_code "$API/reports/not-a-uuid")" "400" "a malformed id returns 400"
assert_eq "$(http_code "$API/collection-points")" "200" "GET /collection-points returns 200"
assert_eq "$(http_code -X POST "$API/reports/$(uuid)/validate" -H 'Content-Type: application/json' -d "$(validate_payload)")" "404" "validating an unknown report returns 404"
assert_eq "$(http_code -X POST "$API/reports" -H 'Content-Type: application/json' \
  -d '{"description":"created by the smoke test","wasteCategory":"OTHER","latitude":36.8,"longitude":10.18}')" "201" "a valid report returns 201"

echo "== 6. CORS through the gateway"
CORS="$(curl -sS -D - -o /dev/null -H "Origin: $FRONTEND" "$API/reports?size=1" | tr -d '\r')"
assert_contains "$(echo "$CORS" | tr 'A-Z' 'a-z')" "access-control-allow-origin: $FRONTEND" "the frontend origin is allowed"
PREFLIGHT="$(http_code -X OPTIONS "$API/reports" -H "Origin: $FRONTEND" -H 'Access-Control-Request-Method: POST' -H 'Access-Control-Request-Headers: content-type')"
assert_eq "$PREFLIGHT" "200" "the preflight request is accepted"

echo "== 7. Agent can reject a report"
REJ="$(new_report)"
assert_eq "$(report_field "$REJ" status)" "SUBMITTED" "a new report is SUBMITTED"
assert_eq "$(http_code -X POST "$API/reports/$REJ/reject" -H 'Content-Type: application/json' -d '{"comment":""}')" "400" "a rejection without a comment returns 400"
assert_eq "$(http_code -X POST "$API/reports/$REJ/reject" -H 'Content-Type: application/json' -d '{"comment":"duplicate of another report"}')" "200" "a rejection with a comment returns 200"
assert_eq "$(report_field "$REJ" status)" "REJECTED" "the report is REJECTED"
assert_eq "$(http_code -X POST "$API/reports/$REJ/validate" -H 'Content-Type: application/json' -d "$(validate_payload)")" "409" "a rejected report cannot be validated (409)"

echo "== 8. Photo upload"
PHOTO_REPORT="$(new_report)"
printf 'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==' | base64 -d > "$WORK/pixel.png"
echo "not an image" > "$WORK/note.txt"
assert_eq "$(http_code -X POST "$API/reports/$PHOTO_REPORT/photo" -F "file=@$WORK/note.txt;type=text/plain")" "415" "a non-image upload is refused (415)"
assert_eq "$(http_code -X POST "$API/reports/$PHOTO_REPORT/photo" -F "file=@$WORK/pixel.png;type=image/png")" "200" "a PNG upload is accepted"
assert_contains "$(report_field "$PHOTO_REPORT" photoUrl)" "/photo" "the report now has a photoUrl"
assert_eq "$(http_code "$API/reports/$PHOTO_REPORT/photo")" "200" "the photo can be downloaded"

echo "== 9. Full flow: REST -> gRPC -> SOAP, with the live SSE stream open"
# curl exits with 28 when --max-time is reached, which means the stream was still open (errexit must not hide it)
( if curl -sSN --max-time "$SSE_SECONDS" "$API/events" > "$WORK/sse.txt" 2>/dev/null; then echo 0 > "$WORK/sse.rc"; else echo $? > "$WORK/sse.rc"; fi ) &
SSE_PID=$!
sleep 2
ID="$(new_report)"; pass "report created: $ID"
assert_eq "$(report_field "$ID" status)" "SUBMITTED" "the report starts SUBMITTED"
VALIDATED="$(validate_report "$ID")"
assert_eq "$(echo "$VALIDATED" | jq -r .status)" "PLANNED" "validate plans a collection through gRPC (PLANNED)"
COLLECTION_ID="$(echo "$VALIDATED" | jq -r .collectionId)"
assert_contains "$COLLECTION_ID" "-" "the report carries the collection id: $COLLECTION_ID"
wait_until "the report becomes RESOLVED (collection simulated to COMPLETED)" "RESOLVED" 180 report_field "$ID" status
assert_eq "$(curl -fsS "$API/reports/$ID/collection" | jq -r .status)" "COMPLETED" "GET /collection reports COMPLETED"
wait_until "the record is sent to the municipal system (SOAP)" "TRANSMITTED" 90 report_field "$ID" transmissionStatus
assert_contains "$(report_field "$ID" transmissionReference)" "MUN-" "the report holds the municipal reference"
assert_eq "$(soap_record_found "$COLLECTION_ID")" "found>true<" "the municipal system holds the record for the collection"
assert_eq "$(curl -fsS "$API/reports/$ID/history" | jq -r 'length >= 2')" "true" "the history lists the status changes"
assert_eq "$(curl -fsS "$FRONTEND/api/v1/reports/$ID" | jq -r .id)" "$ID" "the same report is reachable through the frontend proxy"

echo "== 10. SSE stream"
wait "$SSE_PID" || true
assert_eq "$(cat "$WORK/sse.rc" 2>/dev/null || echo missing)" "28" "the stream stayed open for ${SSE_SECONDS}s, past the gateway's 30 s response timeout"
SSE="$(cat "$WORK/sse.txt")"
assert_contains "$SSE" "report" "report events were received"
assert_contains "$SSE" "$ID" "events carry the id of the report followed above"
assert_contains "$SSE" "RESOLVED" "the RESOLVED change was pushed live"

echo "== 11. Health"
for url in "$MUNICIPAL/actuator/health" "$COLLECTION_ACTUATOR/actuator/health" "$REPORT_ACTUATOR/actuator/health" "$GATEWAY/actuator/health"; do
  assert_contains "$(curl -fsS "$url")" '"status":"UP"' "$url is UP"
done

echo; echo "All smoke tests passed."