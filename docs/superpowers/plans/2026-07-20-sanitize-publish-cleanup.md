# Sanitize, Publish, and Local Cleanup Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Publish the complete AgentOps worktree without local secrets or personal machine paths, verify the remote commit, and only then remove the local checkout.

**Architecture:** Treat publishing and deletion as a guarded transaction with an external durability boundary. Sanitization and verification happen before the commit; local deletion is permitted only after the remote `main` SHA exactly matches the new local commit.

**Tech Stack:** Git, GitHub HTTPS remote, PowerShell, Maven, npm, Docker Compose.

## Global Constraints

- Do not upload ignored `.env` files, metric tokens, runtime logs, build outputs, IDE state, or browser artifacts.
- Do not rewrite or force-push existing Git history.
- Use an anonymous Git author and committer identity for the new commit.
- Use a Conventional Commit message.
- Stop without deleting the checkout if any validation, commit, publish, or remote tree check fails.
- Delete only the resolved `<PROJECT_ROOT>` path, using native PowerShell from `<PROJECT_PARENT>`.

---

### Task 1: Sanitize the publishable snapshot

**Files:**
- Modify: `AGENTS.md`
- Modify: `README.md`

**Interfaces:**
- Consumes: current Git worktree and `.gitignore` rules.
- Produces: a repository snapshot without personal machine paths or secret-shaped values.

- [ ] **Step 1: Replace personal machine paths**

Replace the developer-specific JDK path with `<JDK21_HOME>` in `AGENTS.md` and `README.md`.

- [ ] **Step 2: Scan publishable files**

Run repository-aware scans for personal paths, email addresses, private-key markers, and token shapes. Print file names only for suspicious content; never print secret values.

- [ ] **Step 3: Confirm ignored private files remain excluded**

Run `git check-ignore` for `.env.local`, `deploy/.env`, `deploy/prometheus/metrics-token`, runtime logs, build outputs, IDE state, and browser artifacts.

### Task 2: Run fresh verification

**Files:**
- Verify: backend, frontend, contracts, migrations, and E2E tests.

**Interfaces:**
- Consumes: sanitized working tree.
- Produces: fresh build and test evidence for the exact publishable snapshot.

- [ ] **Step 1: Verify backend**

Run `mvnw.cmd verify` with JDK 21 and require zero test failures plus a passing JaCoCo gate.

- [ ] **Step 2: Verify frontend**

Run lint, typecheck, unit tests, production build, and Playwright E2E. Require every command to exit successfully.

- [ ] **Step 3: Verify Git diff**

Run `git diff --check`, inspect status and diff summary, and confirm no generated artifact is publishable.

### Task 3: Commit and publish the complete worktree

**Files:**
- Stage: every tracked modification and every non-ignored untracked source/documentation/test file reported by Git.

**Interfaces:**
- Consumes: verified, sanitized snapshot.
- Produces: one new commit on remote `main`.

- [ ] **Step 1: Stage exact publishable paths**

Stage tracked changes with `git add -u`. Stage non-ignored untracked files from Git's null-delimited exact path list. Do not use `git add .` or `git add -A`.

- [ ] **Step 2: Inspect staged content**

Run `git diff --cached --check`, inspect `git diff --cached --stat`, and repeat the privacy scan against staged blobs.

- [ ] **Step 3: Commit anonymously**

Set process-local `GIT_AUTHOR_*` and `GIT_COMMITTER_*` values to an AgentOps `users.noreply.github.com` identity, then commit with `feat: expand AgentOps service workflows`.

- [ ] **Step 4: Publish and verify**

First attempt to push `main` normally without force. If the local network cannot reach GitHub but the authenticated GitHub connector is available, upload every changed blob, create a tree on the verified remote parent, create the commit, and update `main` with `force=false`. In either path, require the published tree SHA to equal `git rev-parse HEAD^{tree}` exactly.

### Task 4: Remove the local checkout only after remote durability

**Files:**
- Delete: resolved `<PROJECT_ROOT>` including ignored local secrets and generated artifacts.

**Interfaces:**
- Consumes: a verified remote commit whose tree SHA exactly matches the local commit tree.
- Produces: remote-only project with no remaining local checkout.

- [ ] **Step 1: Stop project containers**

Run `docker compose -f deploy/compose.yml down` without `-v` because these containers were started by this workflow.

- [ ] **Step 2: Verify the deletion target**

Resolve `<PROJECT_ROOT>` from `<PROJECT_PARENT>` and require an exact ordinal case-insensitive match with the intended project path.

- [ ] **Step 3: Delete and verify**

Use `Remove-Item -LiteralPath <PROJECT_ROOT> -Recurse -Force`, then require `Test-Path -LiteralPath <PROJECT_ROOT>` to return `False`.

- [ ] **Step 4: Reconfirm remote durability**

From `<PROJECT_PARENT>`, query GitHub through the available network path and require remote `main` to remain on the published commit. Confirm representative file blob SHAs or the commit tree before reporting completion.
