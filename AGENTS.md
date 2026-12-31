# AGENTS.md — Grafeo Project Instructions

## Project and architecture

Grafeo is a full-stack application for visualizing and managing data series.
It is a monorepo with three main directories:

- `grafeo-server/` — Java 17, Spring Boot, Maven, REST API and persistence.
- `grafeo-web/` — React 16, Node.js 22, Yarn Classic (1.x), Vite.
- `docker/` — local development stack and instructions for running published or locally built images.

Inspect the affected module before changing it. Preserve existing architecture,
coding conventions and supported toolchains unless the task justifies a migration.
The REST API is a compatibility boundary: preserve endpoint paths, methods,
request and response formats, status codes, serialization, authentication,
authorization, business rules and database behavior except where the task
explicitly requires changes. Keep frontend and backend compatible.

## Implementation and verification

- Make the smallest complete change that satisfies the request. Avoid unrelated refactoring.
- Preserve existing tests as behavioral specifications. Never skip, disable or weaken them to pass.
  Update tests only for explicitly requested behavior changes or mechanical framework compatibility.
  Add regression tests where needed.
- Build and test the affected modules. For cross-module changes, verify integration as appropriate.
  Distinguish pre-existing failures from regressions using actual baseline evidence when needed.
- Inspect the diff for unintended changes. Report what changed, what was verified and any remaining blockers.
  Never claim successful tests, builds, scans or deployments without verifying the results.
- Keep investigations focused; proceed once there is enough evidence. Retry failed checks only after
  a relevant change or with a new diagnostic approach. Keep lengthy output in logs and summarize findings.

## Build and test commands

### Backend

Run from `grafeo-server/`; the Maven Wrapper depends on this working directory.
Use Java 17 and verify that Maven actually uses it:

```sh
java -version
./mvnw -version
./mvnw -o test
./mvnw -o package
```

If required artifacts are not cached, use the equivalent online Maven command.
Check wrapper and plugin compatibility before upgrading Maven plugins.
If another Maven version is needed, use a portable installation in the OS temporary directory.

### Frontend

Run from `grafeo-web/` using Node.js 22 and Yarn Classic:

```sh
nvm use 22 # if using nvm
node -v
npm -v
yarn -v
yarn install --frozen-lockfile
yarn test
yarn build
```

Install dependencies when needed and inspect `package.json` for current scripts.
Use Yarn; do not generate `package-lock.json` unless migrating with explicit approval.
For local browser tests involving reCAPTCHA, use a `localhost` URL (e.g.
`http://localhost:3000`), not `127.0.0.1`. Ensure the site key allows `localhost`.

## Docker and infrastructure

See [docker/README.md](docker/README.md) for local configuration, database-only
startup, published `master.latest` images and builds from the current checkout.
Use Docker's default platform and image tags available for the host architecture.
Keep AMD64 and ARM64 publishing in CI, Nginx static serving and API connectivity.
Validate Compose with `docker compose config -q` and verify actual health/HTTP results.
Use local credentials and test data only. Never remove database volumes without
explicit approval. Local image builds and scans are permitted; do not publish
images, deploy remotely or change unrelated CI configuration.

## Dependency and security remediation

For dependency changes, inspect the resolved dependency tree, determine direct
and transitive dependencies and check compatibility before choosing versions.
For vulnerability remediation, verify the advisory, affected version, runtime
or build-time exposure, and a genuine fixed version. Prefer the smallest safe
upgrade and supported framework releases. For Spring Boot-managed dependencies,
prefer compatible BOM upgrades over individual overrides without compatibility analysis.
Do not upgrade unrelated dependencies or leave an unsupported framework as the final remediation target.

When working on a dedicated security remediation campaign, handle one logical
change at a time: build, test, verify the fix, inspect the diff and create a local
commit before proceeding. Coordinated BOM upgrades count as one logical change.
Record results, blockers, timestamps and commit hashes in the campaign's
existing remediation log and state files. Continue within the requested scope.
These campaign-specific steps are not required for ordinary feature or bug fixes.

## Git and workspace

- Work on the current branch; create a new branch only if explicitly requested.
  Preserve user changes and existing commits. Do not use destructive Git operations.
- For ordinary tasks, commit only when requested. Before committing, check `git status`,
  review the diff and stage only the intended files. Use descriptive commit messages.
  Do not use `git add .` or `git add -A` automatically.
- Push only when requested, only from a branch other than `master`, and only after
  checking the branch and commits for secrets. Never force-push or create pull requests.
- Resolve the repository root dynamically using `git rev-parse --show-toplevel`.
  Verify `grafeo-server/pom.xml`, `grafeo-web/package.json` and `AGENTS.md` exist;
  if the root cannot be established, ask for clarification. Use repository-relative
  paths and avoid machine-specific paths or usernames in project files.
- Keep project changes inside the repository. Store temporary files and logs in an
  ignored project-local directory or the OS temporary directory. Do not modify
  unrelated projects, user files or global shell, SDK or package-manager configuration.
