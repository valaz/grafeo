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

For local browser testing involving reCAPTCHA, open the web app using a
`localhost` URL (for example, `http://localhost:3000`), not `127.0.0.1` or a
custom local hostname. reCAPTCHA validates the page hostname, so ensure
`localhost` is allowed for the configured site key.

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
- Push commits only when the current branch is not `master` and the commits
  contain no secrets (including passwords, API keys, tokens, or credentials).
  Verify the branch and inspect the commit contents for secrets before pushing.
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

For local Compose setup, image tags, database-only and prodlike workflows, see
`docker/README.md`. Use PostgreSQL 18.7 and the `local` backend profile for new
images; older published images may require the documented `local-postgres`
fallback. The full stack defaults to `master.latest` but is local and isolated,
not a cloud deployment. Select exact available tags when reproducibility matters.
Validate Compose configuration and report actual health/HTTP results. Never use
production secrets or data. Never remove database volumes without explicit user
approval. Local Docker operations must follow the ARM64-only policy below.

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

## 12. Tool-call Loop Prevention

The agent must avoid repetitive, unproductive tool calls.

### Strict rules

1. Never execute the exact same inspection command more than ONCE if it has already returned a complete successful result.
2. Never read the same file and the same line range repeatedly without a specific new reason.
3. Never repeat an identical git diff, grep, sed, find or file inspection command just to reconfirm previously retrieved information.
4. A successful command with empty output is a valid result. Do not interpret empty output as a reason to retry.
5. Before running an inspection command, check whether its result is already available in the current context or saved in a log.
6. Do not inspect entire files when only one specific section is needed.
7. For large diffs, inspect the diff once, summarize it and save relevant findings.

### Investigation limits

For each individual investigation task:

- Maximum 10 meaningful read-only tool calls.
- Maximum 15 minutes of investigation.
- Stop investigating as soon as sufficient information exists to make a safe decision.

These are limits for an individual investigation unit, not the entire project migration.

If the limits are reached:

1. Summarize the findings.
2. Identify any remaining uncertainty.
3. Decide whether the uncertainty is blocking.
4. If it is not blocking, proceed with a minimal implementation.
5. If it is genuinely blocking, record the issue and mark the task BLOCKED.

Never continue reading the same files or researching the same question indefinitely.

### Repeated output detection

If two commands return identical output:

- Do not execute them again.
- Reassess the investigation.
- Use a different targeted approach if additional information is genuinely needed.
- Otherwise proceed to implementation.

### Implementation priority

Prefer:

- Inspect → Understand → Implement → Validate.

Avoid:

- Inspect → Inspect → Inspect → Inspect → Inspect.

When enough evidence is available, implementation must take priority over additional investigation.

### Large output protection

Never dump entire:
- Dependency trees.
- Git histories.
- Source files.
- Test files.
- Scanner JSON reports.
- Build logs.

Save large outputs into files and inspect only relevant excerpts.

Use concise summaries in the Agent conversation.

### Repeated failure protection

Never repeat an identical failed build, test or scan command without changing something relevant.

After three unsuccessful targeted repair attempts for the same underlying problem:

1. Stop the current remediation unit.
2. Preserve all relevant diagnostics.
3. Record a BLOCKED event.
4. Explain the root cause and attempted solutions.
5. Continue with independent tasks only when safe.

The agent must prefer a documented blocker over endless trial and error.

---

## 13. Time-Boxed Execution Workflow

All development tasks must follow this execution workflow.

### Phase A — Inspect

Time budget: up to 15 minutes per logical task.

Inspect only what is needed to understand the specific change.

Produce a concise internal summary containing:

- Current dependency or component.
- Current version.
- Target version.
- Confirmed CVEs.
- Required files to change.
- Compatibility risks.
- Tests required.

Do not create unnecessarily detailed investigation reports.

### Phase B — Decide

Make a technical decision based on available evidence.

Choose the smallest safe change that resolves the target vulnerability.

If multiple approaches are possible, prefer the least disruptive one.

Do not research every theoretical alternative.

### Phase C — Implement

Start implementing immediately after sufficient investigation.

Change only the files required for the current logical task.

Do not combine unrelated upgrades.

### Phase D — Validate

Immediately after implementation:

- Run the relevant production build.
- Run relevant tests.
- Check the dependency tree.
- Verify that the targeted vulnerability is resolved.
- Inspect the Git diff.
- Check for unintended API or business logic changes.

Do not postpone validation until the end of the project.

### Phase E — Commit

If all required checks pass:

- Create one local Git commit.
- Record the commit SHA.
- Update SECURITY_REMEDIATION_LOG.md.
- Update SECURITY_REMEDIATION_STATE.md.

Only then proceed to the next task.

### Phase F — Continue

Do not ask for approval between ordinary successful remediation units.

Continue automatically until all safely actionable Critical and High vulnerabilities are resolved.

If a task is blocked, document it and proceed to independent work where possible.

### Progress reporting

Keep conversational updates short.

Do not repeatedly narrate investigation steps.

Prefer meaningful milestones:
- Investigation completed.
- Implementation completed.
- Build and tests passed.
- Vulnerability resolved.
- Commit created.

The objective is productive engineering work, not maximum tool-call count or maximum investigation duration.

## 14. Local Docker validation policy — ARM64-only

Permanent policy for all LOCAL Docker build, run, smoke-test and scan operations.

### Rationale

- The development machine is Apple Silicon (ARM64).
- The production Oracle VM is ARM64 (Ampere).
- Local AMD64 validation would require QEMU emulation or an AMD64 host, adding
cost and noise without changing what production runs.

### Rules

- All local Docker builds use `--platform linux/arm64` only.
- All local containers, smoke tests and runtime tests run ARM64 only.
- All local Trivy image scans target locally built ARM64 images only.
- Never build, run, smoke-test or scan a local `linux/amd64` image.
- Never use QEMU to emulate AMD64 locally.
- Never run `docker buildx build --platform linux/amd64` or
  `docker run --platform linux/amd64` locally.

### Scope — local validation only

This restriction applies to LOCAL validation only.

- GitHub Actions and Docker Hub publishing keep their existing multi-platform
  matrices: `linux/arm64` and `linux/amd64`. Do not remove AMD64 from workflows
  or from Docker publishing behavior.
- After CI publishing, inspecting the published manifest/index to confirm that
  both platform descriptors exist is allowed. This is metadata inspection, not
  a local AMD64 build or runtime test.

AGENTS.md itself remains unstaged and uncommitted (tracking documentation).
