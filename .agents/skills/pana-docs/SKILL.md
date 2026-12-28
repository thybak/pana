---
name: pana-docs
description: >-
  Maintain Pana documentation for users, agents and maintainers. Use for
  "actualiza la documentación", "revisa el README o AGENTS.md", or when
  a code change alters setup, behavior, contributor guidance or internal
  procedures. Keep private plans and GitHub setup notes under ignored work/.
---

# Maintain Pana documentation

Start from the actual change and the intended reader. Check claims against the
current code, Gradle configuration, manifests, `pana.sh` and GitHub workflows
as relevant. An internal refactor with no impact on guidance can require no
documentation changes.

| Destination | Audience and content |
| --- | --- |
| `AGENTS.md` | Agents: concise English guidance needed across sessions, including stack, entry points, architecture, implementation constraints and verification. Preserve invariants for audio, privacy, lock state, background actions and call confirmation. Put procedural detail in the owning skill. |
| `README.md` | Users and external contributors: concise Spanish instructions for Android requirements, installation and updates, setup and modes, permissions and privacy, dependencies, building, tests and isolated debug use. Lead with the path from install to first use. |
| `work/` | Local maintainers: plans, migrations, investigations, and private operational notes such as `RELEASING.md` for one-time GitHub setup. It is ignored by Git and optional in fresh clones. Keep secrets and keystores outside this workspace. |

1. Identify which statements or commands are affected. Update the smallest
   relevant sections and link public guidance to its source where useful
   instead of copying it into several files.
2. Keep public behavior and user-visible permission changes in the README.
   Update `AGENTS.md` when a change affects architecture, an invariant,
   contributor verification or an agent workflow. Leave private context and
   implementation planning in `work/`. Do not quote private material in
   tracked files, Git output intended for publication or public release notes.
3. Check `instalar.sh` only when auditing legacy instructions. It contains a
   historical README and old deployment commands, including the official app
   ID; use `pana.sh` and current README examples as the supported entry points.
4. Verify paths, command flags, links and anchors. Run relevant non-publishing
   checks when practical. Confirm that `work/` remains ignored and untracked
   and that a fresh clone can follow the tracked instructions.
5. Report what changed, where and what was checked, or explain briefly why no
   update was needed. A documentation task does not authorize a commit, push
   or device installation.
