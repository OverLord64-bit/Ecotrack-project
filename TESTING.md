# Tests per development step

| Step | Tests that must exist | Where |
|---|---|---|
| Contracts | `.proto` compiles; XSD well-formed; WSDL generated; OpenAPI parses | `mvn verify`, CI `contracts-lint` |
| municipal-service | idempotent store, duplicate race, future date rule (unit); valid + duplicate, bad UUID Fault, missing element Fault, `RecordRejectedFault`, status query (integration, MockWebServiceClient + Testcontainers) | `RecordServiceTest`, `MunicipalEndpointIntegrationTest` |
| collection-service domain | status lifecycle; plan idempotent on `request_id`; validation; one active collection per report; simulation step | `CollectionStateTest`, `CollectionLogicTest` |
| collection-service gRPC | unary, status codes (INVALID_ARGUMENT, NOT_FOUND, ABORTED, INTERNAL), server streaming to completion (in-process server) | `CollectionGrpcServiceTest` |
| collection-service persistence | logic and schema against real PostgreSQL, simulation to COMPLETED | `CollectionLogicIntegrationTest` |
| report-service planning | gRPC success, `PENDING_PLANNING` fallback when collection-service is unavailable, business gRPC errors propagated, past date rejected | `PlanningWorkflowTest` |
| report-service municipal transmission | `TRANSMITTED`, `REFUSED`, `PENDING_TRANSMISSION` fallback, retry with backoff, no double transmission | `RecordTransmitterTest` |
| report-service collection status | status events applied to reports, idempotent events, listener starts watching after commit | `CollectionStatusHandlerTest`, `CollectionStatusListenerTest` |
| report-service gRPC client | deadline applied, calls against an in-process server | `CollectionClientIntegrationTest` |
| report-service SOAP client | submit and status calls against a mock SOAP server | `MunicipalClientTest` |
| report-service REST | `POST /reports/{id}/plan`: 200 and 400 (past date, missing priority, missing date). Still to add: 201/404/409, collection points, error shape | `ReportControllerTest` |
| gateway | context loads (route tests still to add) | `ApiGatewayApplicationTests` |
| frontend | typecheck and build | CI `frontend` |
| Docker | Dockerfile lint (all five images), compose config | CI |
| System | full flow REST -> gRPC -> SOAP through the gateway, error codes, CORS, reject, photo, SSE (open longer than the gateway timeout); outages of municipal, collection and report services with the fallbacks `PENDING_PLANNING` and `PENDING_TRANSMISSION`, recovery and no duplicate record | `scripts/smoke-test.sh`, `scripts/failure-demo.sh` (CI `e2e`) |

Run: `mvn verify` (Docker needed for Testcontainers); `cd frontend && npm ci && npm run build`.