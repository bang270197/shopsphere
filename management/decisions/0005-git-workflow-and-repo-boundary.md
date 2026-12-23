# ADR 0005: Git workflow and repository boundary

**Status:** Accepted — một phần được thay bởi [ADR 0014](0014-management-lives-in-the-product-repo.md) (vị trí của `management/` và bố cục thư mục)
**Date:** 2026-12-12
**Owner:** <the Owner>

## Context

The product (`projects/shopsphere/`) will live on GitHub. The workspace hub `management/` (board, tickets, workspace ADRs, agent definitions) is operating tooling, not product, and the Owner does not want it published. The workspace currently has no Git repository at all.

## Decision

- **`projects/shopsphere/` is the only GitHub repository.** `management/` is a sibling folder, so it is outside the repo by construction and is never pushed. If history is wanted, `management/` may get its own local repo with no remote, or a separate private one.
- Trunk-based flow: `main` always green; short-lived `feature|fix|docs|chore/<module>-<slug>` branches; PRs squash-merged; Conventional Commits with the module as scope.
- Agents do not run git unless a ticket says so; the PM or Owner commits after review. Parallel work uses one `git worktree` per branch.
- Anything outward-facing (push, making a repo public, force-push, remote branch deletion) needs the Owner's explicit go each time.
- Full procedure: `management/quytrinhgit.md`.

## Alternatives considered

- **One repo containing both folders, `management/` git-ignored:** one wrong `git add -f` or a changed ignore rule leaks the board; the boundary should be physical, not a rule.
- **Git-flow (develop/release branches):** too heavy for one developer plus agents.
- **Rebase-merge or merge commits:** noisier history than squash for small PRs.

## Consequences

- Ticket IDs and `management/` paths must not leak into the public repo's code, commits or README.
- The repo's CI, PR template and branch protection are future work (listed in the procedure).
- `management/` has no automatic backup unless the Owner arranges one.
