# Background job and refund health

Job execution records success/failure counters, duration, running count and last
start/success timestamps through Micrometer, including when Sentry is disabled.
The `task` label is a fixed scheduler name; never pass user or order identifiers.
Order maintenance registers its expected tasks at startup, so a never-run task
has a zero success timestamp rather than an absent success record.

The refund monitor publishes an exact pending-request count, the age of the
oldest request's last update, and the timestamp of the last complete snapshot.
Age continues advancing between scans. Failed/incomplete scans preserve the
previous snapshot and fail the job, so consumers must check job/snapshot freshness.
An empty successful scan clears both count and age. A batch size is not a total.

Monitoring uses read-only queries and never issues a refund or changes an order
or payment status. Console request logs include trace/span/correlation IDs for
investigation; private account/session/payment identifiers are not metric labels.

## CI notification evidence

Completed CI/CD workflows publish structured evidence through
`.github/workflows/monitoring-inbox.yml`, authenticated with short-lived GitHub
workload identity. No Telegram or Google credential is installed in this repo.
Routine successful checks and deployments do not send direct Telegram messages;
operational notification selection happens in the owner's monitoring workflow.
This changes notification delivery only, not build/test/deployment eligibility.
