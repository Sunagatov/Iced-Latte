# Iced Latte Backend Agent Guide

These instructions are for Claude, Codex, Amazon Q / Kiro, Copilot, ChatGPT,
and other AI agents working in this backend source repository.

## Mission

Work as a targeted backend code assistant. Preserve the modular-monolith
architecture, existing Java/Spring style, public API contracts, and production
runtime boundary.

Default behavior: narrow reads, feature-owned changes, focused verification.

## Source-Of-Truth Boundary

- This repository owns backend source code, local development docs, tests,
  OpenAPI/source contracts, migrations, and CI behavior.
- `Iced-Latte-Frontend` owns the customer-facing frontend source.
- Vault owns production runtime files, deployment, secrets, observability,
  backups, and infra wiring when a local Vault checkout is available.
- Do not copy Vault secret/deploy procedures into this repo's adapters. For
  production runtime questions, switch to Vault and read its `AGENTS.md`.

## Vault Context

The sibling `Vault` checkout is the private operations and knowledge-base repo
shared across these pet projects. Use it only when a task needs
production/runtime facts: deployment flow, Docker Compose on the host, systemd or
host setup, SOPS-managed secrets, backups/restores, observability, reverse proxy,
infra inventory, or cross-project operational decisions. Start with Vault's
`AGENTS.md` and follow its routing docs instead of asking where production,
secrets, monitoring, or server-state information lives.

## Minimal Read Order

1. `AGENTS.md`
2. `README.md` for product/repo overview
3. `docs/getting-started.md` for local run setup
4. `docs/architecture/feature-packaging.md` for package ownership rules
5. The smallest relevant source files, tests, migration, or API spec

Use `docs/ai/README.md` for AI-specific routing notes. Do not scan the whole
repo, generated files, or unrelated feature packages by default.

## Durable Repo Facts

- Java 25, Spring Boot 4, Spring Framework 7, Maven.
- Modular monolith with feature packages under `src/main/java/com/zufar/icedlatte/`.
- PostgreSQL, Liquibase, Redis, MinIO/S3, Stripe, Kafka, OpenTelemetry, Sentry,
  Loki/Datadog-related observability dependencies.
- Tests use JUnit 5 and Testcontainers; Docker is needed for broad integration
  test coverage.
- Formatting is Palantir Java Format through Maven Spotless.

## Architecture Rules

1. Keep business code inside the owning feature package.
2. Put only interfaces, records, and stable boundary DTOs in `api/`.
3. Do not move feature-specific code into `common` unless at least two
   independent features need it and no feature owns the concept.
4. Keep refactors separate from behavior changes unless the refactor is required
   to make the behavior change safely.
5. Preserve OpenAPI, migration, and event-schema contracts when changing public
   behavior.

## Coding Rules

- Follow existing Java and Spring Boot style.
- Use Palantir Java Format through Maven.
- Do not reformat unrelated files.
- Do not touch unrelated dirty files.
- Do not read or print secrets.
- Prefer focused tests over full builds when the change is narrow.

## Verification

For Java formatting after code edits:

```bash
mvn spotless:apply
```

For normal local verification:

```bash
mvn clean package
```

For narrow changes, run the related Maven test class or module-specific command
first, then broaden only when risk justifies it.

## AI coding principles

**Choose the simplest correct solution for the current requirement.** Use these
guidelines when writing or reviewing code. Relax any design guideline that makes
the flow harder to follow or maintain. Preserve correctness, security, data
integrity, reliability and the project's mandatory rules.

### Design

Apply KISS, YAGNI and SOLID pragmatically. Keep related decisions together and
separate responsibilities that change independently. Give callers small, stable
contracts that each implementation can honour. Keep business rules independent
of infrastructure where practical. Prefer composition when it simplifies the
design. Avoid dependency cycles. Introduce interfaces, factories, wrappers or
other patterns only when they solve a concrete problem today. Avoid
overengineering for hypothetical future needs.

### Structure

Keep the path from input to result easy to trace. Give each function a clear
purpose. Prefer early returns when they reduce nesting. Split large files or
methods when unrelated concerns obscure the flow. Bring tiny fragments together
when they force readers to jump between files. Remove forwarding methods that
add no meaning. Avoid arbitrary limits on lines, files or parameter counts.

### Naming

Use consistent names that explain purpose. Avoid vague labels such as `data`,
`temp`, `obj`, `helper` and `manager`, obscure abbreviations and redundant
prefixes. Prefer `startDate` and `endDate` over `date1` and `date2`. Use digits in
identifiers only when they carry domain or technical meaning, as in `UTF_8`.

### Encapsulation

Use the narrowest visibility production callers need. Never expose a class,
constructor, method, field or constant solely for tests. Keep test helpers,
fixtures and test infrastructure in test sources, where they may be public.
Prefer immutable values. Minimise shared mutable state and avoid public mutable
fields.

### Reuse

Keep a single source for each business rule. Reuse existing code where the
semantics match. A little duplication is fine when sharing code would couple
unrelated cases or make independent changes harder.

### Errors and side effects

Validate inputs and state early. Handle failures explicitly, preserve useful
context and keep sensitive information out of diagnostics. Never silently
swallow exceptions. Avoid redundant wrapping and exceptions for ordinary
control flow. Account for partial failures. Verify whether an operation already
took effect or is idempotent before retrying it.

### Comments and documentation

Let names and structure explain the steps. Document non-obvious decisions,
constraints and trade-offs. Avoid boilerplate documentation for trivial methods.
Remove stale comments and commented-out code in the changed area. Keep relevant
documentation accurate.

### Tests

Test observable behaviour against requirements. Cover meaningful success,
failure and boundary cases. Add regression tests for bug fixes. Keep tests
deterministic and independent. Avoid excessive mocking and assertions tied to
implementation details. Use integration tests where real infrastructure
behaviour matters. Avoid tests written solely to improve coverage figures.

### Dependencies and performance

Prefer the standard library and existing dependencies for simple tasks.
Consider database calls, network requests, memory use and algorithmic cost.
Optimise for a concrete benefit. Add dependencies, caching, concurrency or
asynchronous execution only when the benefit justifies the complexity.

### Scope

Respect local conventions and preserve behaviour outside the request. Avoid
unrelated refactoring and formatting changes. Remove code the change makes
obsolete. Add compatibility layers or configuration options only for current
needs.

### Required self-review

Before finishing, trace a real use case through the diff.

- Can I remove a file, class, method or abstraction and keep the solution clear?
- Can another developer follow the flow and understand each responsibility
  without extra explanation? Do names convey intent?
- Is anything unnecessarily public? Does every abstraction earn its place?
- Do the tests cover the important edge cases and failure paths?
- Did following a guideline make the solution harder to understand or change?

Choose the simpler equally correct design. In reviews, identify a concrete cost
or risk before suggesting a redesign.
