# Walkthrough practice

Use this as a study guide, not a script to recite. Open the cited classes in IntelliJ and explain the behavior in your own words. AI assisted with implementation and testing; be prepared to describe what you personally reviewed and understood.

## 1. Order lifecycle
- Trace OrderController -> OrderService -> OrderRepository.
- Explain why a customer-scoped idempotency key prevents duplicate creation even under concurrent requests, and why different input with the same key is a conflict.
- Demonstrate PLACED -> ACCEPTED -> READY -> PICKED_UP -> DELIVERED and rejected transitions. Payment must be verified before ACCEPTED.

## 2. Dispatch and concurrent acceptance
- Trace READY into the transaction that also creates a dispatch job, then DispatchWorker -> DispatchService.
- Explain PostgreSQL SKIP LOCKED for queue work; each job is processed in a separate transaction.
- Trace RiderService acceptance: the job and rider locks, capacity recheck, offer expiry, order assignment and commit. Explain why a competing request cannot take the last rider slot or assign the same order twice.
- An expired offer must fail even before the scheduler revisits it. The next dispatch attempt looks for another eligible rider.
- Show scripts/race.py and explain the contention fixture and asserted outcome.

## 3. Location freshness and tracking
- Explain the one-row-per-rider upsert in RiderLocationRepository and the spatial bounding-box and distance filtering used in ActorRepository.
- An old location remains stored but is excluded from dispatch after 60 seconds; a fresh ping restores eligibility.
- Trace TrackingService and TrackingMapper. Show a customer-authenticated SSE subscription, the ETA changing as a rider moves, and null ETA when the position is unavailable.
- The prototype estimates straight-line travel at 20 km/h and includes pickup time. It is not a traffic or road-route prediction.

## 4. Authentication, payments and operations
- Explain the separation of customer, restaurant, rider and admin JWTs. The public evaluation actor factory is enabled only for synthetic evaluation; it cannot mint admins.
- Trace PaymentService from raw-body HMAC verification to payment/order transaction. Explain timestamp freshness and duplicate-event rejection.
- Explain consistent error messages and request IDs in application logs without logging credentials or payment signatures.
- Describe the security and scope limitations: evaluation actors are test identities, not a production login system.

## 5. Grounded AI and bonuses
- Trace AiSupportService: authenticated access, provider-selected tool, same-order verification, tracking snapshot, delay classification and rendering of verified facts.
- Explain why generated prose is discarded, why an unavailable ETA remains unavailable and why provider availability remains a dependency.
- Explain the bounded temporary provider retry; quota and authentication errors are not retried.
- Describe the route pairing rule, surge search radius and per-rider location rate limiter. These are prototype heuristics, not a city-scale optimizer.
- Explain why a multi-instance deployment would require shared rate-limit counters and a shared event stream.

## 6. Evidence and honest limitations
- Open TEST_RESULTS.md, the Java tests and the Python simulator.
- Local 100-rider/300-order simulation: 300 delivered in 17.9 seconds; zero duplicate accepted offers and zero final active capacity violations; all deliveries reconciled with payment and assignment.
- The free Render deployment has passed a smaller hosted contract and Gemini test. The full hosted signed-payment/load/bonus suite still needs owner-run validation in an idle evaluation environment.
- State the actual changes you made or reviewed; do not imply the local numbers are hosted performance.
