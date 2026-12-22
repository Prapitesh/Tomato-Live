# How an order moves

```mermaid
flowchart TD
  Client[Customer and restaurant] --> API[Orders and payment API]
  API --> DB[(PostgreSQL)]
  DB --> Q[Due dispatch jobs]
  Q --> W[Scheduled worker]
  W --> O[Offers]
  O --> R[Rider API]
  R --> DB
  DB --> T[Tracking and support]
  T --> Client
```

## Spring Boot packages

Start with `live.tomato.TomatoApplication`. To trace a request, follow `OrderController.createOrder` into `OrderService.createOrder`, then `OrderRepository.insertIfAbsent`. The INSERT returns the newly created entity in the same statement; only a conflicting idempotency key requires a separate read using the customer ID and key. The service uses `OrderMapper` to return an `OrderResponse`.

| Package | Responsibility |
| --- | --- |
| controller | HTTP routes, request validation and passing the authenticated actor to services |
| service | Authorization, business rules and transaction boundaries |
| repository | Spring Data JPA interfaces, entity lookups, projections and lock queries |
| dto | Request and response records, including Position and JSON field names |
| mapper | Converting entities and tracking projections into API responses |
| entity | Hibernate mappings for all six tables |
| enums | Role, OrderStatus and DelayReason |
| config | Spring Security configuration and JWT beans |
| security | JWT issuance, actor identity checks and webhook signatures |
| exception | Error responses shared by all controllers |
| scheduler | Periodic dispatch and tracking triggers |

## Spring Data JPA

Each table has an entity and a JpaRepository interface. RoleConverter translates the uppercase Role enum to the existing lowercase database values. Flyway owns schema changes. Hibernate validates the mappings at startup. Open Session in View is disabled.

Order creation returns a managed entity. Common status changes, payment recording and assignment use atomic PostgreSQL statements through Spring Data JPA within service transactions. Cancellation and error diagnosis use a pessimistic write lock on the order. Derived methods read orders by idempotency key. The tracking query returns a read-only TrackingSnapshot projection.

The Spring Data repositories use PostgreSQL native queries for atomic conflict handling, queue locks, time checks and spatial calculations. These queries run through Hibernate in the same transaction as entity changes. The database driver and the jdbc:postgresql connection URL remain required.

## Data and concurrency

The Flyway migration creates actors, rider_locations, orders, payments, dispatch_jobs and offers. The unique customer and key pair handles duplicate creation. PaymentService verifies the signature over the exact raw body before parsing a single JSON document. Trailing non-whitespace content is rejected. PaymentRepository locks an eligible unpaid PLACED order, inserts the unique payment event and marks the order paid in one statement.

OrderService checks the role, owner and prior state in a conditional UPDATE for normal transitions. Marking it READY and enqueuing dispatch occur in the same SQL statement. Cancellation and precise rejection messages use the locked entity path. DispatchWorker runs two bounded scheduler loops, each calling DispatchService once per job so each transaction commits separately. DispatchJobRepository locks a due job with SKIP LOCKED. Due jobs with no fresh rider with an available slot within the maximum 8 km search radius are parked without repeatedly updating their retry timestamp; an expired OPEN offer still receives a cleanup turn. A fresh nearby location or a freed rider slot makes parked work eligible again. After locking the ranked rider, a fresh READ COMMITTED statement rechecks availability including active assignments plus unexpired open offers. The same statement inserts the offer and sets the dispatch job expiry atomically. This prevents abandoned synthetic or unserviceable orders from blocking new serviceable jobs while preserving the same transactional locks. ActorRepository filters by a spatial bounding box and ranks riders within 5 km by great-circle distance. This assumes a city away from the poles and date line.

RiderService locks the job and then the rider. A fresh PostgreSQL READ COMMITTED statement rechecks capacity, rider freshness and offer expiry, marks the offer accepted, assigns the still-unassigned READY order and removes the job. If any condition fails the service rolls back the transaction. A partial unique index prevents multiple live offers for one order.

The worker revisits an offer after 30 seconds. The database checks expiry at acceptance even if the worker is behind. A rider has a 60-second cooldown after expiry. No candidate triggers a two-second retry. A rider silent for 60 seconds is excluded even while the most recent position remains stored.

## Trade-offs

Tracking polls once per watched order every two seconds in one JVM. ETA uses straight-line travel at 20 km/h and two minutes for pickup. Missing or stale positions give no ETA. Support observations come from the database and cannot establish traffic or weather. At larger scale, use a shared event stream, bounded delivery queues and road travel estimates. Measure spatial index write cost before adding a separate cache. Multi-order capacity alone does not optimize a combined route.

## AI support tool flow

`SupportController` authenticates the customer and passes the request to `SupportService`, which delegates to `AiSupportService`. The assistant uses an OpenAI-compatible chat-completions endpoint and exposes only two function tools:

- `get_order_facts(order_id)` reads the current tracking snapshot from PostgreSQL.
- `classify_delay(order_id)` reads the same snapshot and applies the deterministic delay classifier.

The service checks the caller's order access before invoking the model and checks the requested order ID again before executing every tool call. The model is instructed to answer only from tool output. The application rejects responses that skip the required facts tool, or skip delay classification for a delay question. The model selects the relevant tools. After required tool calls succeed, the application renders its answer from the verified tracking snapshot and deterministic delay category. Provider-generated prose is never returned, so it cannot contradict the verified order state. A tool-selection request receiving HTTP 502 or 503 retries once after a short backoff; quota errors, authentication errors and timeouts are not retried. The delay classification remains deterministic and evidence-based.

Local development defaults to Ollama at `http://localhost:11434/v1/` with `llama3.2:3b`. A hosted deployment must set `AI_BASE_URL` to a reachable OpenAI-compatible endpoint and configure `AI_MODEL` and `AI_API_KEY` when required. A developer's localhost Ollama instance is not reachable from Render.

## Route planning and demand spikes

The normal search still ranks by shortest pickup distance. If two riders are equally close, a rider with a compatible READY delivery wins the tie. With at least three outstanding dispatch jobs at the same restaurant, including unaccepted offers, a failed 5 km search permits one 8 km search. The threshold is a demo heuristic. It bounds the extra distance and leaves every capacity, freshness and offer check intact.

GET /api/riders/{id}/route reads only that rider's active assignments. RouteService processes older orders first and pairs each with its closest compatible drop at most 1 km away from the same restaurant. Each pair needs at most one remaining pickup. Since the leg between the two drops is the same in either direction, visiting the nearer drop from the shop first minimizes the straight-line distance for that pair. This is a suggested itinerary calculated from current order state. The rider can still accept independently, and the per-order tracking ETA does not model intermediate stops or traffic.

LocationRateLimiter uses a monotonic clock and a sliding 20-second window for each authenticated rider. Per-key atomic updates let unrelated riders proceed concurrently. Up to six timestamps are held per active rider, and a scheduled task evicts idle windows. Limits reset on restart and apply to one application instance. Multiple replicas would need a shared atomic counter or gateway.
