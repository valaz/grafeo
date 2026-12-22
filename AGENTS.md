# AGENTS.md — Grafeo Project Instructions

## 1. Project overview

Grafeo is a full-stack application consisting of two primary modules:

- `grafeo-server/` — Java backend, Spring Boot, Maven, REST API.
- `grafeo-web/` — React frontend, Node.js, Yarn.

Current target toolchain:
- Java 17.
- Node.js 22.
- Yarn Classic (1.x).
- React 16.x (preserve unless a deliberate, justified migration is required).

The repository is a monorepo. Always inspect the relevant module before making changes.

## 2. Architecture and application behavior

Preserve existing application architecture and business behavior.

The REST API is a compatibility boundary.

Do not change:
- Endpoint paths and HTTP methods.
- Request and response formats.
- HTTP status codes.
- Authentication and authorization behavior.
- JSON serialization contracts.
- Business rules.
- Database behavior.

Frontend and backend must remain compatible.

Avoid unrelated refactoring, stylistic changes and architectural rewrites.

## 3. Testing rules

Existing tests are specifications of expected application behavior.

NEVER:
- Remove or skip existing tests.
- Weaken assertions.
- Change expected results merely to obtain a green build.
- Rewrite test scenarios.
- Disable test execution.

Mechanical test-framework compatibility changes are permitted only when existing test scenarios and semantics remain unchanged.

Add regression tests where genuinely needed.

Always distinguish pre-existing baseline failures from failures introduced by your changes.

Known baseline:
- Backend: 29 tests passed in the last recorded inspection.
- Frontend: production build succeeded.
- One existing frontend test has a known `window.env.SERVER_URL` jsdom setup failure. Do not treat it as a new regression unless the baseline changes.

## 4. Build and development commands

### Frontend

Work from `grafeo-web/`.

Use Node.js 22:

```bash
nvm use 22
node -v
npm -v
yarn -v
```

Install dependencies reproducibly:

```bash
yarn install --frozen-lockfile
```

Production build:

```bash
yarn build
```

Inspect `package.json` for the actual test commands before executing frontend tests.

Never generate a package-lock.json in this Yarn-managed project unless an explicitly approved migration requires it.

### Backend

Work from `grafeo-server/`.

Important: the repository Maven Wrapper has a working-directory quirk. Run it from `grafeo-server/`, not from the repository root.

Before building, verify the actual JDK used by Maven:

```bash
java -version
./mvnw -version
```

Use Java 17, not merely a Java 17 compilation target under a different JDK.

Last verified backend test command:

```bash
./mvnw -o test
```

It passed 29 tests during the previous environment inspection.

Use a full build and verification when appropriate. Inspect the Maven Wrapper version and plugin compatibility before introducing modern Maven plugins.

If a newer Maven is required, use a portable installation under `/tmp`, not a system-wide installation.

Do not modify global Java, Maven, Node.js or shell configuration.

## 5. Dependency and security management

Before upgrading dependencies:

1. Inspect the actual resolved dependency tree.
2. Identify direct and transitive dependencies.
3. Verify the advisory and affected version.
4. Identify a genuine fixed version.
5. Check compatibility and release notes.
6. Determine runtime versus build-time exposure.

Prefer the smallest safe change that resolves the vulnerability.

For Spring Boot-managed dependencies, prefer compatible BOM/platform upgrades. Do not independently override Spring Framework artifacts without a justified compatibility analysis.

Never blindly upgrade all dependencies.

A currently supported framework release is required for final security remediation. An end-of-support release may be used only as a temporary migration stage, never as the final supported target.

## 6. Atomic development workflow

For dependency remediation and other risky changes:

ONE LOGICAL CHANGE → VALIDATION → SECURITY CHECK → LOCAL COMMIT.

Before moving to the next task:

- Build the affected module.
- Run relevant tests.
- Verify that no new regressions were introduced.
- Verify that the targeted vulnerability is resolved.
- Inspect `git diff`.
- Commit only the validated change.

Coordinated platform migrations, such as a Spring Boot BOM upgrade, may update multiple managed transitive dependencies within one logical commit.

Use descriptive commit messages.

Never commit unvalidated changes.

## 7. Git rules

- Work on the user's existing branch.
- Preserve existing commits and user changes.
- Never create another branch unless explicitly requested.
- Never run `git push`.
- Never force-push.
- Never create a pull request.
- Never publish Docker images.
- Never use destructive Git commands.

Do not use `git add .` or `git add -A` automatically.

Stage only explicitly reviewed files required for the current logical change.

Inspect `git status` before every commit.

## 8. Docker and infrastructure

The project supports multi-platform Docker images.

Preserve:
- AMD64 support.
- ARM64 support.
- Nginx static file serving.
- Backend runtime behavior.
- Existing API connectivity.
- Docker configuration and deployment conventions.

Local Docker builds and scans are permitted.

Never use Docker publishing or remote deployment commands.

Do not change CI workflows unnecessarily.

## 9. File-system boundaries and portability

All instructions in this file must work on any computer, operating system or development environment.

NEVER hardcode:
- Absolute paths containing usernames.
- Machine-specific repository locations.
- Mac-specific, Windows-specific or Linux-specific project paths.

### Repository root

The repository root is the root of the currently opened Grafeo workspace.

Determine it dynamically using:

```bash
git rev-parse --show-toplevel
```

Store the resolved location as `REPO_ROOT` when using shell scripts.

Verify that the resolved directory is the Grafeo repository by checking for:
- `grafeo-server/pom.xml`
- `grafeo-web/package.json`
- `AGENTS.md`

If the repository root cannot be established, stop and ask for clarification.

### Path handling

Use paths relative to `REPO_ROOT` whenever possible.

Examples:
- `grafeo-server/pom.xml`
- `grafeo-web/package.json`
- `SECURITY_BASELINE_REPORT.md`
- `SECURITY_REMEDIATION_LOG.md`
- `SECURITY_REMEDIATION_STATE.md`

Do not assume the user's home directory or checkout location.

For shell commands, resolve the repository root dynamically rather than using a hardcoded absolute path.

### Temporary files

Temporary files, scanner outputs and logs may be stored:
- Inside ignored project-local working directories.
- In the operating system's temporary directory, discovered dynamically at runtime.

Do not assume `/tmp` exists on every operating system.

Never modify unrelated directories or other projects.

### Scope restrictions

All project file operations must remain inside `REPO_ROOT`.

Temporary files may be created in the dynamically identified OS temporary directory.

Never modify:
- Other repositories or projects.
- Global shell configuration.
- Global SDK installations.
- Global package-manager configuration.
- Unrelated user files.

These restrictions apply regardless of the operating system or development environment.

## 10. Agent reliability

For long-running tasks:

- Keep conversation output concise.
- Save detailed logs to files.
- Persist task progress in the remediation state file.
- Append completed and failed tasks to the remediation journal.
- Record timestamps and commit hashes.
- Avoid repeating successful builds and scans.
- Verify actual Git history before considering a task complete.
- Resume safely after interruptions or context compaction.

Do not rely solely on conversation history to remember completed work.

Preserve uncommitted user changes.

## 11. Communication

Be explicit about:
- What changed.
- Why it changed.
- Which tests were executed.
- Which tests passed or failed.
- Which vulnerabilities were resolved.
- What remains unresolved.

Never claim that a build, test, security scan or deployment succeeded unless its actual result has been verified.

Correctness, security and maintainability take precedence over speed.

## 12. Tool-call loop prevention

Avoid repetitive and unproductive tool calls.

Rules:

1. Never execute the exact same inspection command more than twice consecutively.
2. Never repeatedly inspect the same file without a specific new question.
3. Before reading a file again, check whether its relevant contents have already been retrieved.
4. If a diff is large, save it to a temporary file and inspect specific sections rather than repeatedly requesting the beginning of the diff.
5. Use git diff --stat and git diff --numstat to understand change size before inspecting full diffs.
6. When comparing large files, inspect only the relevant changed sections.
7. Do not repeatedly run grep or git diff commands that return identical results.

If an inspection produces the same result twice:
- Stop repeating it.
- Reassess the investigation strategy.
- Record what is already known.
- Identify the missing information.
- Choose a different, targeted inspection method.

For large test files, inspect changes once and summarize:
- Changed test methods.
- Changed assertions.
- Changed setup and annotations.
- Whether test scenarios or expected results changed.

Do not repeatedly dump entire test files or their diffs into the model context.

When tool calls exceed 10 consecutive read-only inspections without a meaningful implementation or validation step, pause and produce a concise investigation summary.

If no productive next step is apparent, save a checkpoint and stop rather than continuing repetitive analysis.