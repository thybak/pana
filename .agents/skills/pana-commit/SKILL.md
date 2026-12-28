---
name: pana-commit
description: >-
  Review local changes, draft Conventional Commit messages, create commits,
  or push reviewed commits to a Git remote. Use for "haz commit",
  "propón un mensaje de commit" or "sube estos cambios". Version bumps and
  publication via release tags belong to pana-release.
---

# Pana commits

Distinguish a message-only request, local commit, and remote publication.
A request to commit locally does not authorize a push.

1. Check the current branch and operation state, status, staged and unstaged
   diffs and relevant untracked files. Use status and diffs together: staged
   content may differ from the worktree for the same path. Preserve the user's
   staging and identify unrelated changes. Exclude credentials, signing files,
   ignored `work/` material, model downloads and generated outputs. Inspect
   outgoing commits as well as local changes before proposing a push.
2. Propose cohesive commits using `type(scope): description` in English.
   Scope is optional; use a recognizable area such as `voice`, `audio`,
   `clock`, `calls`, `ci` or `skills` when helpful. Use `feat` for a new
   capability, `fix` for a correction, and types such as `docs`, `test`,
   `refactor`, `perf`, `build`, `ci` and `chore` as appropriate. Use an
   imperative subject and a body only when it adds context. Mark breaking
   changes with `!` and explain the impact in a `BREAKING CHANGE:` footer.
3. Run proportionate checks from `AGENTS.md` and report their actual status.
   For a push, verify the branch, push URL and target ref against the
   configured upstream (ask for a destination if missing or ambiguous).
   Refresh that remote branch and compare ancestry. Stop on divergence
   or unresolved Git operations instead of rebasing or merging automatically.
4. Preview in Spanish: commit messages and files or hunks per commit, excluded
   changes, checks, and, for publication, the destination and **all** outgoing
   commits, including earlier local commits. Ask for explicit approval of the
   proposed operation. A message-only request ends with the proposal.
5. After approval, compare the index, approved worktree content, branch,
   outgoing commits and relevant remote state with the preview. If they
   changed, preview again. Stage only the exact approved paths or hunks and
   inspect the full staged diff before each commit. When a file has both staged
   and unstaged edits, do not `git add` the whole file unless the user approved
   both. If the index already contains out-of-scope changes, agree on sequencing
   or staging selection before committing; never unstage them yourself.
   Keep hooks enabled and verify each resulting commit.
6. If approved to publish, recheck the outgoing range and use an explicit
   refspec: `git push --no-follow-tags <remote> <commit>:refs/heads/<branch>`.
   Verify the remote contains the expected commit and report the hashes.
   If the push fails, keep local commits
   and report what happened. Do not retry with force, bypass hooks, amend
   unrelated commits or push tags.

Example: `fix(audio): release microphone after Bluetooth loss`
