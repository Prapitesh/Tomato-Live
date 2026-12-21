# Local load validation - 2026-12-21
Command: python scripts/simulate.py 300
Environment: isolated local PostgreSQL database and Spring Boot server, 100 simulated riders, 10 customers, one restaurant.
Observed results:
- 200 delivered in 15.4 seconds
- 279 delivered in 17.1 seconds
- 300 delivered in 17.8 seconds
- Script exit code: 0
- SQL: DELIVERED = 300
- Duplicate accepted offer query: zero rows
- Current rider capacity violation query: zero rows
These are local synthetic simulation results, not real delivery times or cloud performance guarantees.

## AI support tool-call validation - 2026-12-21

Command: `BASE_URL=http://127.0.0.1:8081 python scripts/test_ai_support.py`
Environment: local Spring Boot instance on port 8081, PostgreSQL database tomato_live, Ollama llama3.2:3b through its OpenAI-compatible chat-completions endpoint.
- Script exit code: 0; AI support tool-call checks passed.
- Created a synthetic unpaid order and authenticated as its customer.
- Asked "Where is my order?"; the model invoked get_order_facts and answered with the actual PLACED status. It did not invent a rider location or ETA.
- Asked "Why is my order late?"; the model invoked classify_delay and returned AWAITING_PAYMENT, consistent with the database's unpaid order state.
- The service rejects model responses that omit required tool calls and restricts tool access to the authenticated order.
- Cloud AI connectivity was subsequently verified; see hosted checks below.

## Admin bootstrap validation - 2026-12-21

- Executed V1 and V2 migration SQL against a separate temporary PostgreSQL database; both completed successfully.
- Verified the partial unique index permits at most one row with role `admin`.
- Executed the PostgreSQL transaction-scoped advisory lock query used to serialize bootstrap attempts across application instances.
- Added four service tests: successful first-admin provisioning, incorrect secret rejection, duplicate-admin rejection, and weak configured-secret rejection.
- Full Maven verification: 6 tests passed, 0 failures, 0 errors; build successful.
- The admin endpoint remains disabled by default. A live HTTP bootstrap request was not part of this validation.

## Fresh-database startup validation - 2026-12-21

- Recreated an isolated PostgreSQL database from empty state.
- Started the Spring Boot application with Java 21 against that database.
- Flyway validated and applied V1 and V2 successfully; Hibernate initialized; Tomcat started on port 8081.
- The scheduled dispatch worker remained active without missing-table errors after startup.
- GET /v3/api-docs returned HTTP 200.
- POST /api/admin/bootstrap with an invalid key returned HTTP 401.
- Valid first-admin HTTP provisioning and repeat-request HTTP 409 were not completed in this run; service-level tests cover those cases.
- Main tomato_live database was not used or modified by this validation.
## Render configuration preparation - 2026-12-21

- Added a Render Blueprint for a Singapore-region free Docker web service and free PostgreSQL 18 database.
- Blueprint generates JWT and webhook secrets, enables the isolated evaluation actor factory and API docs, keeps admin bootstrap disabled, and prompts for an externally reachable OpenAI-compatible AI endpoint.
- Changed datasource configuration to accept Render's database host, port, database, username and password properties while retaining the existing DB_URL override and local defaults.
- Started Spring Boot successfully against the isolated test database using DB_HOST, DB_PORT and DB_NAME instead of DB_URL. Flyway validated schema version 2, Hibernate initialized and Tomcat started.
- No Render resources were created and no paid services were purchased. The existing Render service was subsequently configured separately; the optional Blueprint is not needed for it.
## Java, Postman and database regression checks · 21 December 2026

- Java 21 Maven clean verify passed 19 tests without failures, errors or skips.
- Newman ran the six groups under Automated checks twice with 80 passing assertions per run. The local HTTP fixture exercised the OpenAI-compatible tool exchange. Live Gemini was subsequently verified; see hosted checks below.
- The local service root redirected to Swagger UI. Read-only SQL found two paid deliveries with matching payments and accepted offers, one current rider location and zero queued jobs.
- The contention test rejected a late acceptance and preserved the last rider slot under parallel requests.
- A separate local run with 100 moving riders delivered 300 synthetic orders in 14.5 seconds. All 300 had matching payments and accepted offers. There were 100 location rows, zero remaining jobs and zero duplicate accepted offers. The capacity query is a snapshot after completion. See the contention test for concurrent acceptance.


## Hosted checks and AI grounding regression - 2026-12-21

- Render deployment of commit 33e504d was live. The synthetic smoke script passed the required OpenAPI paths and /docs, customer order ownership and SSE access, pre-assignment null ETA, unauthenticated and wrong-role access, validation, idempotent retries and conflicts, payment prerequisite, location ownership, per-rider rate limiting, missing-signature rejection and cancellation.
- The hosted Gemini tool-call test returned actual PLACED facts and AWAITING_PAYMENT for a synthetic unpaid order, with no rider or ETA. This check completed in about 19 seconds.
- Improved the support service so the provider selects tools but the application renders verified facts. Added regression tests that discard contradictory provider prose and deny cross-order tool access. Maven verify on Java 21 passed 26 tests, zero failures, errors or skips.
- These hosted checks did not exercise a valid signed payment or the full 300-order load test on the cloud. Earlier local signed-payment and load tests are documented separately.


## Fresh isolated PostgreSQL regression - 2026-12-21

Java 21, disposable PostgreSQL 17 Docker databases, UTC JVM timezone, loopback-only API and temporary test keys. No existing orders or deployment database were modified.

| Check | Observed result |
| --- | --- |
| Core lifecycle script | Passed: eight concurrent idempotent creates, ownership, payment gate, forged/replayed signature rejection, asynchronous offer, eight competing accepts, tracking, AI support and delivery. |
| All bonus checks | Passed: six pings allowed and two limited, independent rider allowance, surge extension to a rider 6.1 km away, shared pickup and ordered drops, all three deliveries completed. |
| Dispatch race | Passed: two offers competing for one slot, late acceptance rejected and reassigned. |
| Load simulation | 100 moving riders; 300 deliveries in 17.9 s; exit 0. |
| PostgreSQL reconciliation | 300 matching payment and assignment records; 100 locations; zero duplicate accepted offers, zero active capacity violations at final snapshot, zero pending dispatch jobs. |
| Admin and realtime tracking | Passed: invalid admin key rejected, first admin provisioned, duplicate rejected, authorized inspection; rider aged 61 seconds excluded from dispatch and fresh ping restored eligibility; one SSE connection reported movement, changing ETA, offline/null ETA and delivered/zero ETA. |

Admin bootstrap remains disabled on the public service. These local results do not guarantee equivalent throughput on the free Render instance. Test databases and isolated app instances were removed afterward.


## Hosted deployment e1d9b4f

- Render reported the deployment live; GitHub Java CI succeeded.
- Hosted smoke check passed the contract, SSE authorization and pre-assignment ETA, role and validation errors, idempotency/payment gate, location rate limiting, missing-signature rejection and cancellation.
- Gemini returned HTTP 503 on the first hosted check. Repeating the check succeeded with PLACED facts, no rider or ETA, and AWAITING_PAYMENT for the synthetic unpaid order.
- Successful signed payments, dispatch load and batching were tested on isolated local PostgreSQL, not on this hosted instance.
- Added a bounded transient HTTP 502/503 retry to the AI tool-selection call, with recovery and persistent-failure tests. Java 21 Maven verify: 28 tests, zero failures, errors or skips.
