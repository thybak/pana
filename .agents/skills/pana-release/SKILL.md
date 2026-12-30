---
name: pana-release
description: >-
  Prepare or publish a Pana Android release: calculate a patch, minor, major or
  exact version, bump Gradle, or publish a release tag through GitHub Actions.
  Use for "saca una patch", "sube la versión a 1.0.0" or "publica la release".
  Ordinary commits and debug APK installs use separate workflows.
---

# Pana releases

Run commands from the repository root. Read `app/build.gradle.kts` and
`.github/workflows/release.yml`; they define the release identity and CI contract.
`work/RELEASING.md`, if present, is optional maintainer guidance for GitHub setup.

## Prepare

1. Determine the requested bump or exact stable `X.Y.Z`, and whether the user
   wants a calculation, local preparation or publication. For a local estimate,
   read Gradle and run the helper in preview mode without `--published-code`;
   say the estimate was not checked against GitHub. Do not fetch or write files.
   Local preparation ends with the validated diff and preview.
2. Verify `origin` points to the intended GitHub repository. Check the current
   branch, worktree (including untracked files), index and in-progress Git
   operations. A real release starts on a clean `main`. Fetch `origin/main`,
   compare ancestry and inspect local and remote tags. Stop if `main` is
   behind or has diverged; confirm how to synchronize before preparing the bump.
   Surface any commits already ahead of `origin/main`; they require inclusion
   in the preview. If there are unrelated local edits, offer `pana-commit`
   as a separate task; do not stage or stash them.
3. Use authenticated `gh` against the verified repository. Identify the latest
   published stable release the way CI does. If present, download just its
   `Pana-*.apk` asset into a temporary directory and read its package and
   `versionCode` with `bash pana.sh aapt2 dump badging <apk>`. Use a published
   code of `0` only after verifying that no stable release exists. Stop if
   the latest release, local Gradle values or tags disagree in a way that
   makes the next version ambiguous.
4. With Python 3.11+, run:

   ```sh
   python3 .agents/skills/pana-release/scripts/release-version.py patch --published-code 4
   ```

   Substitute the requested target and observed code. Check that the proposed
   version is newer than the latest published stable version and that the exact
   `vX.Y.Z` is absent locally, on `origin`, and among GitHub releases and drafts.
   To prepare it, rerun with the same arguments and `--apply <plan>` from the
   JSON preview. Review the diff and search tracked release configuration for
   other values tied to the current version. Leave historical examples alone.
5. Run `bash pana.sh gradle -PpanaSpeechEngine=tinyasr :app:testDebugUnitTest :app:lintRelease :app:assembleRelease`.
   Run `python3 scripts/verify-tinyasr-apk.py app/build/outputs/apk/release/app-release-unsigned.apk`
   and inspect that APK with `pana.sh aapt2 dump badging`. Verify `es.pana.local`,
   the proposed `versionName` and `versionCode`. Stop if any check fails.
   GitHub Actions owns signing and uses its configured release environment.

## Preview and publish

In Spanish, show the version and code before/after, files changed, tag,
destination, proposed `chore(release): bump version to X.Y.Z` commit, tests
and a short summary since the previous release. Include any unpublished commits
that a push to `origin/main` would send. Explain that pushing the tag triggers
GitHub Actions. Ask explicitly whether to publish, revise or cancel. Preparing
the release does not approve any push. Cancellation can leave the reviewed local
diff for later; do not discard it without permission.

After approval, verify that the local branch, base commit, approved diff,
outgoing commits, remote branch and tag availability still match the preview.
If they changed, preview and confirm again.

1. Stage only approved release files, verify the staged diff and create the
   release commit with normal hooks. Verify the resulting commit and outgoing
   range before `git push --no-follow-tags origin <commit>:refs/heads/main`.
   If branch protection requires a PR, stop and agree on that route before
   doing any further writes.
2. Verify the release commit is reachable from current `origin/main` **before**
   creating an annotated `vX.Y.Z` tag on that exact commit. Recheck for a tag
   collision and publish it with
   `git push --no-follow-tags origin refs/tags/<tag>:refs/tags/<tag>`.
   Use normal non-forced pushes; never push all tags, move existing tags
   or create a release manually.
3. Find the `Pana Release` run for the tag and commit. Report its status and URL.
   Confirm the published, non-draft release and both `Pana-X.Y.Z.apk` and
   `Pana-X.Y.Z.apk.sha256` assets before reporting publication complete.
   If waiting for approval, running or failed, report that state explicitly.

If publication stops partway through, report which commit and refs are local
and remote. On a resume request, validate the existing version, commit, tag and
run against GitHub and ask approval for any remaining remote write. Resume at
the missing step or inspect the failed run; do not bump again or retag.
