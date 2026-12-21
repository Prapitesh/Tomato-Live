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
