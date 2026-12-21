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
- Cloud AI connectivity is not yet verified; the hosted service must be configured with a reachable OpenAI-compatible AI endpoint.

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
- No Render resources were created and no paid services were purchased. Deployment still requires the owner to create/sync the Blueprint and supply AI provider settings.
## Java, Postman and database regression checks · 21 December 2026

- Java 21 Maven clean verify passed 19 tests without failures, errors or skips.
- Newman ran the six groups under Automated checks twice with 80 passing assertions per run. The local HTTP fixture exercised the OpenAI-compatible tool exchange. Live Gemini requires separate verification.
- The local service root redirected to Swagger UI. Read-only SQL found two paid deliveries with matching payments and accepted offers, one current rider location and zero queued jobs.
- The contention test rejected a late acceptance and preserved the last rider slot under parallel requests.
- A separate local run with 100 moving riders delivered 300 synthetic orders in 14.5 seconds. All 300 had matching payments and accepted offers. There were 100 location rows, zero remaining jobs and zero duplicate accepted offers. The capacity query is a snapshot after completion. See the contention test for concurrent acceptance.
