# Tomato Live

A Java 21 and Spring Data JPA backend for one city's restaurant orders. Start with an unpaid order and follow its ID through payment, kitchen acceptance, dispatch, pickup and delivery.

[Live API](https://tomato-live-api-ul27.onrender.com) · [Swagger UI](https://tomato-live-api-ul27.onrender.com/swagger-ui/index.html) · [OpenAPI](https://tomato-live-api-ul27.onrender.com/v3/api-docs)

The service root redirects to the API docs. Automated clients should append paths such as `/api/orders` to the service origin. The free instance may take time to wake up.

## Local setup

Open pom.xml as a Maven project in IntelliJ. Install JDK 21, Maven and PostgreSQL. Ensure Ollama is running locally and has the `llama3.2:3b` model available:

```powershell
ollama pull llama3.2:3b
ollama serve
```

On Windows with PostgreSQL 18, open PowerShell in this folder and run:

```powershell
.\Start-Local.ps1
```

Enter the local postgres password in the terminal. The script creates tomato_live if missing, sets temporary local secrets and starts on http://127.0.0.1:8091/docs. Stop with Ctrl+C. In pgAdmin refresh Databases, open tomato_live and run scripts/check.sql. Flyway applies V1 automatically. Do not execute V1 a second time.

For other installations, create an empty tomato_live database. Set environment variables from .env.example in your shell or IntelliJ run configuration. Spring does not automatically read that file. Use a random JWT_SECRET of at least 32 bytes and an independent WEBHOOK_SECRET. Run **mvn spring-boot:run**. Default port is 8080. Configure AI_BASE_URL and AI_MODEL for an OpenAI-compatible chat-completions endpoint; AI_API_KEY is optional for local Ollama and should be kept secret for hosted providers. For the evaluation deployment set EVAL_ENABLED=true and configure the required test webhook secret from the brief outside Git. Use only synthetic data. Disable the actor factory outside evaluation.

## Test identities and API

POST /api/eval/actors with this JSON when evaluation is enabled:

```json
{"riders":2,"restaurants":1,"customers":2,"near":{"lat":17.42,"lng":78.47},"rider_capacity":2}
```

Use each returned token as Authorization: Bearer TOKEN for its actor. Tokens last 24 hours. There are no shared passwords. The public factory does not mint admins. The admin claim allows inspection and limited cancellation. The one-time admin bootstrap is described below; production customer/rider login remains out of scope.

1. Customer POST /api/orders with Idempotency-Key and {"restaurant_id":"UUID","total":250}. The demo trusts the supplied total. Reusing a key with changed input returns 409.
2. POST /api/payments/webhook with the signed payment.succeeded event. See scripts/test.py for exact byte signing. Stale or forged events fail. Duplicate events return 409 without applying another payment.
3. Restaurant POST /api/orders/{id}/status with {"status":"ACCEPTED"}, then READY. The customer may cancel while PLACED. The restaurant or admin can cancel through ACCEPTED. Refunds are outside the prototype.
4. Rider POST /api/riders/{id}/location with {"lat":17.42,"lng":78.47} every five seconds. GET /api/riders/{id}/offers then POST /api/riders/{id}/offers/{offerId}/accept. The assigned rider posts PICKED_UP then DELIVERED to the status route.
5. GET /api/orders/{id} shows the order. Customers use GET /api/orders/{id}/track with a bearer token and Accept: text/event-stream. Read tracking events every two seconds. Reconnect after ten minutes.
6. POST /api/support/ask with {"order_id":"UUID","question":"Why is it late?"}. The AI assistant uses model-selected tool calls: get_order_facts reads the authorized order snapshot from PostgreSQL, and classify_delay returns a rule-based delay classification grounded in that snapshot. The model selects the tools; the application renders status, delay evidence, rider location and ETA directly from the verified results rather than trusting generated prose. Tools cannot access another order.

## Postman and IntelliJ

1. Select Java 21 for the project and Maven runner. Import `pom.xml` and run `mvn clean verify`. Run `live.tomato.TomatoApplication` with local database settings, `EVAL_ENABLED=true` and private environment variables from the setup section. For the two support checks, start the model first.
2. Import [the collection](postman/TomatoLive.postman_collection.json). The default `baseUrl` is `http://127.0.0.1:8080`. Use the port of the application you started. Set `webhookSecret` privately in the local Postman environment to the same test value configured on that instance. Keep credentials out of the collection and exports.
3. Run **Automated checks** once in folder order. Run-scoped variables carry tokens and IDs between the six groups. The offer requests poll while the worker runs. Use an idle synthetic database so other riders cannot claim the test orders.
4. Inspect [the SQL checks](scripts/check.sql) in pgAdmin connected to the same database. The duplicate offer and capacity queries should both return zero rows. Use **Live stream** separately because an SSE connection stays open.

## Tests

Run each Python 3 script against a fresh isolated test database with evaluation enabled. Set BASE_URL and the same WEBHOOK_SECRET as the server. Use manual environment setup for these tests because the quick-start script generates a private temporary secret.

- python scripts/payment_edges.py checks concurrent idempotency, duplicate and cross-order payment events, timestamp and signature rejection, trailing JSON validation and cancellation.
- python scripts/test.py checks the lifecycle, concurrent retries, payment errors, access control and SSE.
- python scripts/queue_backlog.py seeds and checks 300 unserviceable jobs alongside the simulator, only on a fresh local database explicitly named tomato_queue_backlog_test. Use seed before the 300-order simulator and check afterward; configure psql for the same loopback database.
- python scripts/race.py inserts synthetic offers to force contention. Point psql at the same disposable database with PGHOST, PGPORT, PGUSER and PGDATABASE. Never run against real orders.
- python scripts/simulate.py runs 200 orders and 100 moving riders. Add 300 as an argument for the larger run. The simulator seeds rider locations, then creates orders and consumes offers concurrently with a 120-second arrival-to-delivery deadline. Use `python scripts/simulate.py 300 --placement-workers 8` to reproduce the successful free-Render test with bounded placement concurrency (default 16). The same order count, ping schedule, uniqueness assertions and deadline apply in both modes. This synthetic check differs from the evaluator's workload. On Windows, scripts/run_hosted_checks.ps1 prompts privately for the mock signing value and runs hosted lifecycle, bonus and load checks. Use `-LoadOnly -PlacementWorkers 8` to reproduce the hosted result without repeating the earlier checks. Only run against an idle evaluation service.
- python scripts/smoke.py checks the public API contract, roles, validation, cancellation, tracking access and location rate limits using synthetic unpaid orders. Set BASE_URL to the service origin; no signing secret is needed.
- python scripts/tracking_admin.py checks admin bootstrap, 60-second rider expiry, changing ETA on the same SSE connection and delivered ETA. Run only on a disposable database with psql pointed at that same database and a temporary enabled admin bootstrap.
- python scripts/bonus.py checks batching, surge and rate limiting on an idle evaluation instance.
- python scripts/test_ai_support.py checks model-selected support tool calls, grounded order facts and delay classification. It requires Ollama (or another compatible AI endpoint) and EVAL_ENABLED=true.

## AI usage log

AI assistance migrated persistence to six Spring Data JPA repositories and mapped the existing PostgreSQL tables. AI assistance produced the initial schema, Java services, setup script, tests and documentation. The generated implementation was compiled and exercised against PostgreSQL. A repeat test with old nearby riders demonstrated why the simulator needs isolated fixtures. The support endpoint now uses an OpenAI-compatible chat-completions API with model-selected tool calls, configured by AI_BASE_URL, AI_MODEL and optional AI_API_KEY. Before submission, personally review the code, rerun the tests and record any changes and unresolved issues.

AI assistance helped review the atomic database updates and test signed webhook parsing, concurrency, and synthetic database reconciliation on 22 December.

AI assistance also helped debug the provider path and timeout handling, format Java and Maven files, organize the Postman collection and run synthetic tests.

## Deployment

The existing deployment uses the Dockerfile on Render Free, Neon PostgreSQL and Gemini via its OpenAI-compatible endpoint. Keep the service connected to `main`. Reuse the existing database. Keep the JDBC credentials, signing keys and provider key in Render settings. Set `AI_BASE_URL` to `https://generativelanguage.googleapis.com/v1beta/openai/` and use a supported tool-calling model. The application appends `chat/completions`.

Evaluation requires public docs, the actor factory and the prescribed mock webhook signing configuration. Use only synthetic data. Disable evaluation before production use. The optional render.yaml provisions separate resources and is unnecessary for this deployment.

## Admin provisioning

The evaluator's actor factory intentionally creates only customer, restaurant and rider test identities. To provision the first admin, set `ADMIN_BOOTSTRAP_ENABLED=true` and provide a unique `ADMIN_BOOTSTRAP_SECRET` of at least 32 characters. Call `POST /api/admin/bootstrap` with the `X-Admin-Bootstrap-Key` header. The endpoint creates only the first admin and returns a 24-hour JWT. Immediately set `ADMIN_BOOTSTRAP_ENABLED=false` after provisioning. The database's partial unique index prevents a second bootstrap admin. Never put the bootstrap secret in Git or a public request log.

## Bonus features and demo

Use the synthetic actor factory on an idle evaluation system. Run `python scripts/bonus.py` with BASE_URL and WEBHOOK_SECRET set in your local environment. It creates test actors and three mock-paid orders. It should finish with three delivered orders. Use the rider's bearer token for the route API.

| Feature | How to observe it |
| --- | --- |
| Two-order batching | GET /api/riders/{id}/route returns a list of active routes. Accept two nearby deliveries from the same shop. Look for `batched: true`, one pickup with both order IDs and two ordered drops. Pickup stops disappear after pickup. Delivered orders disappear from the route. |
| Surge dispatch | Place a rider 6.1 km from an otherwise idle restaurant. Two waiting orders remain outside its normal 5 km radius. With three waiting orders and no eligible nearby rider, the search reaches 8 km. Capacity and timeout rules still apply. |
| Location rate limit | Send eight valid pings within 20 seconds as the same rider. The first six succeed, the next two return 429 with Retry-After in seconds. Other riders retain independent allowances. |

AI assistance helped implement the route planner, surge search and rate limit, write their tests and interpret results. Validate the behavior against the code and explain the design choices during the walkthrough.
