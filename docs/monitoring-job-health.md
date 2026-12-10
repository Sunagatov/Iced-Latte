# Background job and refund health

Job execution records success/failure counters, duration, running count and last
start/success timestamps through Micrometer, including when Sentry is disabled.
The `task` label is a fixed scheduler name; never pass user or order identifiers.
Order maintenance registers its expected tasks at startup, so a never-run task
has a zero success timestamp rather than an absent success record.

A single aggregate database statement reads count and oldest update from the
same snapshot, so concurrent refund callbacks cannot split those observations.
The refund monitor publishes an exact pending-request count, the age of the
oldest request's last update, and the timestamp of the last complete snapshot.
Age continues advancing between scans. Failed/incomplete scans preserve the
previous snapshot and fail the job, so consumers must check job/snapshot freshness.
An empty successful scan clears both count and age. A batch size is not a total.

Monitoring uses read-only queries and never issues a refund or changes an order
or payment status. Console request logs include trace/span/correlation IDs for
investigation; private account/session/payment identifiers are not metric labels.

## Bounded database health and startup readiness

The `dbHealthIndicator` borrows one main-pool connection and calls `isValid(2)`.
It reports DOWN on acquisition/validation failure without returning driver details.
The default Boot JDBC indicator calls `isValid(0)`, which can wait indefinitely;
the replacement avoids that unbounded probe. Main-pool acquisition defaults to
three seconds and internal Hikari validation to one second. Operators may override
`DATASOURCE_CONNECTION_TIMEOUT_MS` and `DATASOURCE_VALIDATION_TIMEOUT_MS`; keep the
combined failure path below the external probe timeout. No connection lifetime
or provider policy is inferred from one closed-connection warning.

Production eagerly initializes the DispatcherServlet and enables a startup runner
that performs three anonymous loopback catalog GETs (one product, brands, sellers).
Each request has a twenty-second deadline, with at most three attempts for network
failures or server errors while the serving bridge retains traffic. Redirects and
client errors fail immediately; exhaustion prevents readiness.
Boot publishes ACCEPTING_TRAFFIC only after runners finish. The production
readiness group includes both `readinessState` and `db`; liveness remains separate.
This warms MVC/security/catalog paths without authentication or customer writes.
Warmup reads carry a dedicated header. A server observation predicate excludes
only marked 127.0.0.1 requests while readiness is REFUSING_TRAFFIC, so startup
compilation does not enter customer HTTP latency/error histograms. Proxy requests
and all requests after readiness remain observed, even with that header. The
full-stack test verifies an empty catalog timer after warmup and a recorded
marked catalog request after readiness.
Disable only the warmup with `readiness.warmup.enabled=false` if required for an
isolated environment; deployment still needs health and functional smoke checks.

The full-stack browser regression explicitly enables this runner and verifies
anonymous `/readyz` before exercising account/catalog recovery flows. The focused
database integration check exhausts a disposable real PostgreSQL/Hikari pool,
requires DOWN within six seconds, then verifies recovery after releasing a slot.

## CI notification evidence

Completed CI/CD workflows publish structured evidence through
`.github/workflows/monitoring-inbox.yml`, authenticated with short-lived GitHub
workload identity. No Telegram or Google credential is installed in this repo.
Routine successful checks and deployments do not send direct Telegram messages;
operational notification selection happens in the owner's monitoring workflow.
This changes notification delivery only, not build/test/deployment eligibility.
