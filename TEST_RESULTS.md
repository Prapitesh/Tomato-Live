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


## Hosted owner-run verification - 2026-12-21

The owner ran the mock-signed test suite in IntelliJ against the live Render service. The terminal output confirmed successful payment signature verification and replay rejection, the paid order state machine, eight concurrent repeat creates and accepts, authenticated SSE, grounded support and delivery. All three bonus checks passed: independent location rate limiting with Retry-After, surge radius reaching a rider 6.1 km away, shared pickup and ordered drop-offs, and completed deliveries with cleared routes.

The first hosted 300-order attempt failed when an acceptance returned HTTP 409 (expired, offline or at capacity). Render logs confirmed the rejection. The former simulator waited until all orders were created before starting offer acceptance, which can leave offers stale under hosted latency. This is not a successful load result.

The revised simulator provisions a unique synthetic zone, seeds rider locations, and accepts offers concurrently with order placement. An expected stale-offer conflict is counted but never counted as delivery; unexpected ownership or assignment failures still abort. The 120-second deadline is measured from the start of order arrivals and is not relaxed. Prior failed synthetic runs may leave outstanding orders; do not delete shared deployment data merely to make a benchmark pass.
- Revised concurrent simulator local regression: 100 moving riders and 300 unique deliveries in 15.8 seconds, zero rejected accepts, exit 0. PostgreSQL reconciliation found 300 matching payment/assignment records, zero duplicate accepted offers, zero final capacity violations and zero pending jobs. Fresh isolated database; not hosted throughput evidence.


A subsequent hosted concurrent run created and marked all 300 new orders READY by 66.6 seconds, but showed zero deliveries through 90.8 seconds. This is not a hosted pass. The earlier failed run left paid READY orders. The queue previously polled all due jobs even if no rider was nearby, creating recurring work for unserviceable locations; this is a plausible starvation mechanism, rather than evidence of a double assignment. Render logs showed no scheduled-task exception.

Queue selection now parks due jobs lacking a fresh rider within the maximum search radius while still expiring outstanding offers. Two bounded scheduler loops use the same SKIP LOCKED and rider/order transaction locks. No existing hosted orders were deleted. Java 21 Maven verification passed 28 tests.
- The first local parallel-worker regression surfaced excess pending offers, although the acceptance lock still protects assigned capacity. Added a post-lock reservation-count recheck and a unit case exercising a slot lost between ranking and reservation. A follow-up local run with 300 parked jobs delivered 300 new orders in 15.7 seconds and resumed an old parked order when a fresh rider returned. The subsequent race check on that database did not observe reassignment within its fixed one-second wait. The queue now also parks work when all nearby riders lack a free slot; the race test polls for its expected replacement for up to ten seconds rather than assuming the next scheduler pass takes exactly one second. Final Maven verification: 29 tests, zero failures or errors.
- Final combined local regression with the available-slot gate and post-lock recheck: 300 new synthetic deliveries in 15.6 seconds, zero rejected accepts; all 300 old jobs stayed parked, then one old job resumed and delivered on a fresh nearby ping. SQL confirmed 301 reconciled deliveries, zero duplicate accepted offers and zero final active capacity violations before the race/bonus fixtures. Remaining 299 old jobs were deliberately retained for the test. The late-acceptance/last-slot contention test and all three bonus checks passed. The isolated test database was removed afterwards. This is local evidence, not a hosted throughput pass.


## Hosted throughput after queue-starvation fix

On commit 721a088 the user-run hosted simulation reached 250 created, 237 READY, 140 delivered and 14 rejected accepts at 120.1 seconds. It did not meet the required deadline. Render metrics reported a 0.15 CPU core limit and samples hitting that limit; memory was about 358 MB (512 MiB configured limit). The earlier no-delivery behavior improved, but full cloud throughput remained unverified.

Performance changes: thread-local HTTP connection reuse without retrying ambiguous POSTs; staggered five-second rider ping groups and staggered offer polling; successful location/inbox requests log at DEBUG while errors remain visible; INSERT RETURNING for new order creation with a separate conflict read; direct queue enqueue/delete; atomic SQL offer insertion plus expiry scheduling. The requirements and deadline have not been relaxed.
- Complete local regression after these optimizations: Java 21 Maven 29 tests passed; 300 new unique deliveries in 15.9 seconds in the presence of 300 parked jobs, zero rejected accepts, SQL reconciliation and parked job resumption passed, late acceptance/last-slot race passed, all bonuses passed, and the core lifecycle/payment/idempotency/SSE/AI test passed. The new client also successfully performed four HTTPS OpenAPI reads on Render in 0.57 seconds. This is not a hosted load pass.

## Regression review — 22 December 2026

- Combined the existing local IntelliJ performance changes with strict payment JSON parsing. Common order transitions, payment recording, offer reservation and offer acceptance use atomic PostgreSQL statements. Existing locks, ownership, state, capacity and timeout conditions remain in force.
- Java 21 Maven clean verify: 29 tests passed with zero failures, errors or skips.
- New `scripts/payment_edges.py` passed 12 simultaneous order retries, key scope and conflicts, signature tampering, stale/future timestamps, malformed and trailing JSON, wrong amounts, 12 concurrent signed webhook deliveries, five pairs of competing cross-order payment events, and cancellation. Trailing whitespace remains valid.
- The core lifecycle, contention, timeout/reassignment and all three bonus scripts passed on the same isolated PostgreSQL database. Support in this local run used an HTTP test fixture, not Gemini.
- The race fixture now creates matching payment records and completes its deliveries. The payment-only fixture uses no riders in a separate test zone.
- Local simulation delivered 300 unique orders with 100 moving riders in 16.5 seconds, with 300 assignments and zero rejected accepts. SQL reconciliation across all the fixtures found 306 delivered orders with matching payments and accepted offers, zero duplicate accepted offers, zero final capacity violations, zero unpaid/paid inconsistencies, zero duplicate idempotency keys and zero pending dispatch jobs. The hosted 120-second throughput target remains a separate check.

### Hosted and backlog follow-up — 22 December 2026

- Render deployed commit 3c2f112 and returned HTTP 200 for Swagger and all 11 OpenAPI paths. GitHub Java CI passed. The synchronized Windows source passed Maven clean verify (29 tests).
- The local isolated backlog run parked 300 old READY jobs, delivered 300 new orders in 15.9 seconds without duplicate assignments, and resumed one parked order when a fresh nearby rider arrived.
- Hosted strict payment edge checks passed. An intermittent 401 during a later Windows test could not be reproduced with independent signed requests or the subsequent complete core run. No signing configuration was changed. The hosted core lifecycle in a fresh synthetic zone, all three bonus checks and real Gemini answers for status and delay passed. An independent lifecycle also confirmed ETA increased from 2 to 7 minutes on rider movement.
- First hosted load attempt timed out provisioning 111 actors, before the order clock started. With a 60-second setup timeout and 16 placement clients, the next attempt reached 300 READY, 264 unique assignments and 261 deliveries at 120.4 seconds (10 rejected accepts). It failed the deadline.
- Retrying with eight placement clients on the same backend and the same 100 riders, 300 orders, 120-second deadline and movement schedule passed: 300 unique assignments, 300 deliveries, zero rejected accepts, last delivery in 73.0 seconds. The simulator now exposes `--placement-workers 8` and the PowerShell runner exposes `-PlacementWorkers 8`; the setup timeout is separate from the delivery deadline. This verifies the tested traffic pattern on Render Free. The actual evaluator's concurrency and future load may differ.
