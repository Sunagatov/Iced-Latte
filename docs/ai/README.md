# Iced Latte Backend AI Notes

This folder owns AI-specific routing notes for this backend source repository.

Use:

- `AGENTS.md` for the shared agent bootloader
- `README.md` for product and repo overview
- `docs/getting-started.md` for local run setup
- `docs/architecture/feature-packaging.md` for modular-monolith package rules
- `docs/architecture/adr/` for accepted architecture decisions

Use the [local setup guide](../getting-started.md) for development and test configuration.
Keep production credentials and server-specific procedures out of source control.

Keep this folder small. Do not turn it into a duplicate backend encyclopedia.

## Local Skills Policy

Keep backend-local skills small and boundary-aware.

- Prefer repo architecture docs, tests, and source over broad generic bundles.
- Add local skills only when they improve Spring, contract, debugging, or verification workflows for this repo.
