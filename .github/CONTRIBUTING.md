# 🤝 Contributing to Iced Latte

## Request permission first

Only **Zufar Sunagatov ([@Sunagatov](https://github.com/Sunagatov))** can authorize a
contribution and decide whether to merge it. This applies to every change, including
small fixes, tests, documentation, designs and patches posted in issues.

1. Read the [Iced Latte Personal Evaluation License 2026](../LICENSE), especially
   sections 2, 3, 6 and 7. Check [open issues](https://github.com/Sunagatov/Iced-Latte/issues)
   and [pull requests](https://github.com/Sunagatov/Iced-Latte/pulls) for work already in progress.
2. Email [zufar.sunagatov@gmail.com](mailto:zufar.sunagatov@gmail.com) with your GitHub
   username, the repository, the issue or proposed change, and how you plan to submit it.
   Describe the idea without attaching code.
3. **Wait for the owner's signed written approval** of the task, scope and workflow
   before starting work for submission. Meet any legal verification he requires.
   Silence, an issue label or assignment, another maintainer’s comment and passing
   checks do not count as permission.
4. Once approved, follow the agreed workflow. For a pull request, branch from
   `development`, run the checks below and target `development`. Keep the change
   within the approved scope. Ask again before expanding it. Keep approval emails
   and signatures private.

Approval to work on a task does not guarantee acceptance. Only the owner can
approve a merge. A review or merge grants no additional reuse rights.

## Forks and license terms

This repository is public under a personal evaluation license. It is not licensed
as open source. Section 2 permits private local inspection, evaluation, learning
and modifications for those purposes.

[GitHub’s Terms of Service, section D.5](https://docs.github.com/en/site-policy/github-terms/github-terms-of-service#5-license-grant-to-other-users)
allow viewing and forking within GitHub. Section 6 preserves those platform rights
and applicable law. A GitHub fork does not authorize a contribution. Uses reserved by
section 3, including external redistribution, remote hosting, commercial use and
publishing independent derivatives, require prior written permission signed by
Zufar Sunagatov and legally verified as he requires.

Under section 7, submitting a contribution irrevocably assigns all rights in it,
including copyright and other intellectual property rights, to Zufar Sunagatov.
You must have the right to submit the work. You acquire no ownership of the project
or rights to its branding. Read the full terms before submitting anything.
If you disagree, do not submit a contribution.

## Reporting problems

You can [report a bug](https://github.com/Sunagatov/Iced-Latte/issues/new) or
[discuss an idea](https://github.com/Sunagatov/Iced-Latte/discussions) without submitting a patch.
For vulnerabilities, follow the [security policy](SECURITY.md) privately.

## 🏷️ Issue Labels

| Label | Meaning |
|---|---|
| 🟢 `good first issue` | Simple, well-scoped, and good for first-time contributors |
| 🔴 `bug` | Something is broken |
| 🔵 `high priority` | Important work that should be handled first |
| 🟡 `enhancement` | Improvement to an existing feature or module |
| 🟠 `new feature` | New functionality; discuss before starting |
| ⚪ `idea` | Needs design discussion; do not implement yet |

---

## 🚀 Local Setup

Use the full [Getting Started Guide](../docs/getting-started.md). It covers:

- backend-only setup
- backend + frontend setup
- Docker modes
- IntelliJ setup
- environment variables
- tests
- troubleshooting

For backend-only work, the common local flow is:

```bash
git clone https://github.com/Sunagatov/Iced-Latte.git
cd Iced-Latte

docker compose --env-file .env.example up -d postgres redis minio minio-init
set -a && source .env.example && set +a && mvn spring-boot:run
```

> 🪟 Windows PowerShell / CMD users: use IntelliJ with `.env.example` loaded into the run configuration. The `set -a && source ...` command is for macOS, Linux, and Git Bash.

---

## ✅ Before Opening a PR

Run the backend test suite:

```bash
mvn test
```

If your change touches API contracts, generated DTOs, database migrations, authentication, payments, or shared error handling, also check the relevant docs and OpenAPI specs under:

```text
docs/
src/main/resources/api-specs/
src/main/resources/db/changelog/
```

Before submitting:

- 🎯 Keep the PR focused on one concern
- ✅ Make sure `mvn test` passes locally
- 🔗 Link the related issue in the PR description
- 📝 Explain what changed and how you tested it
- 📸 Add screenshots or API examples when they help reviewers understand behavior
- 🚫 Do not include unrelated refactors, formatting churn, or generated noise

---

## 🌿 Branches & PR Titles

Use short, descriptive branch names:

- `fix/cart-total-rounding`
- `feature/order-history-filter`
- `docs/getting-started-windows`
- `test/product-review-validation`

Good PR titles explain the change directly:

- `Fix cart total rounding for discounted products`
- `Add order history date filter`
- `Clarify Windows setup in Getting Started`
- `Add validation tests for product reviews`

---

## 📦 PR Size

Small PRs are easier to review and merge.

Prefer:

- one bug fix
- one feature slice
- one documentation improvement
- one test improvement

Avoid:

- mixing refactors with behavior changes
- formatting unrelated files
- combining changes for different repositories in one PR
- adding abstractions that are not needed for the current change

---

## ✅ Definition of Done

A contribution is ready for review when:

- the owner has approved the scope and submission method
- the code builds
- `mvn test` passes
- relevant docs are updated
- API changes update OpenAPI specs
- database changes include Liquibase migrations
- security-sensitive changes mention the security impact
- behavior is explained in the PR description

---

## 🧩 Code Expectations

- Follow the existing package structure and naming style.
- Keep business code inside the owning feature package.
- Put shared utilities in `common` only when they are genuinely cross-feature.
- Prefer small, readable changes over clever abstractions.
- Add or update tests when behavior changes.
- Keep public API behavior backward-compatible unless the issue explicitly says otherwise.

Architecture reference:

- [Feature Packaging Rule](../docs/architecture/feature-packaging.md)

---

## 🐛 Bug Reports

Good bug reports include:

- what you did
- what you expected
- what actually happened
- logs, screenshots, request/response examples, or stack traces if available
- your setup mode from [Getting Started](../docs/getting-started.md)

Before opening a bug:

- Search existing issues first
- Try the latest `development` branch if practical
- Describe the problem without attaching a patch. Request owner approval separately for any fix.

---

## 💡 Feature Requests

Start with a Discussion for new behavior, especially if it changes:

- API contracts
- database schema
- security/auth behavior
- payments
- order flow
- frontend/backend integration

Discussion helps define the scope. Only the owner can authorize work on a contribution.

---

## 🔄 Pull Request Review

Reviewers will usually check:

- correctness
- test coverage
- API compatibility
- database migration safety
- security impact
- whether the change fits the feature-package architecture
- whether the PR stays focused

Expect review comments. That is normal project work, not a rejection.

---

## 💬 Questions

If you are stuck:

- ask in the issue thread if your question is about a specific ticket
- start a [Discussion](https://github.com/Sunagatov/Iced-Latte/discussions) for design or feature questions
- use the [Telegram community](https://t.me/zufarexplained) for general help
