# Dependency-check applicability

## Swagger UI template-sanitizer advisories, 9 December 2026

The dependency scan correctly identifies DOMPurify 3.4.17 inside Swagger UI
5.34.1. The application does not satisfy the execution conditions of
[CVE-2026-144292](https://github.com/cure53/DOMPurify/security/advisories/GHSA-hrxw-jjj6-2g2j)
or [CVE-2026-140391](https://github.com/cure53/DOMPurify/security/advisories/GHSA-qm7q-q8h9-jg8q).
Both require the `SAFE_FOR_TEMPLATES` mode and later reparsing/compilation by a
template engine. The audited Swagger bundles each have one DOMPurify call:

```js
sanitize(input, {
  ADD_ATTR: ["target"],
  FORBID_TAGS: ["style", "form"],
  ALLOW_DATA_ATTR: allowDataAttributes,
  FORBID_ATTR: forbiddenAttributes,
});
```

`SAFE_FOR_TEMPLATES` retains its disabled default. Swagger UI uses React and
does not compile the inserted documentation as Vue/Angular templates. The
application does not supply an additional template-compilation extension.

The upstream DOMPurify fix is 3.5.0 for both advisories. Maven Central's latest
Swagger UI webjar, 5.36.0, still contains DOMPurify 3.4.17 in both bundles as of
this review; upgrading that webjar alone would not install the sanitizer fix.
Keep reviewing upstream releases rather than describing this assessment as a
patched dependency.

The two suppression rules apply only to the SHA-1 hashes of the inspected files
from the [5.34.1 Maven artifact](https://repo.maven.apache.org/maven2/org/webjars/swagger-ui/5.34.1/swagger-ui-5.34.1.jar):

| File | SHA-1 |
| --- | --- |
| `swagger-ui-bundle.js` | `7d113b6e633b7921257d8cbf74a0f4978765016a` |
| `swagger-ui-es-bundle.js` | `477807559af3e5839f7080e0da21e8cf53d0416c` |

They expire on 8 January 2027. Reassess the code path before expiry or whenever
Swagger configuration, rendering plugins, bundle bytes or versions change.
Other DOMPurify findings, other dependencies and the CVSS 7 failure threshold
remain enabled. OpenTelemetry's generic CPE warnings are not covered by these
two rules and must be evaluated separately if they become release-blocking.

## Repository-relative Maven dependency submissions

The removed 2023 Java CI workflow used a dependency-submission action that stored
`/home/runner/work/Online-Store/Online-Store/pom.xml`. Dependabot subsequently
tried to resolve that obsolete absolute path, although its configured directory
was correctly `/`. The dedicated Maven dependency graph workflow now uses the
updated pinned action and directory `.`. It retains the historical detector name
`maven-dependency-tree-action` and correlator `build`, replacing that snapshot
rather than adding a second producer identity. Its final step reads the actual
paginated dependency graph and rejects missing `pom.xml` or absolute paths.
The workflow uses its own repository-scoped token; no persistent personal token
is needed. Successful submission alone is not proof that a subsequent Dependabot
security-update run succeeded; verify that run separately.
