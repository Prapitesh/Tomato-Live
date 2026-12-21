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
