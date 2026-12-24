# GitHub Copilot instructions — Gym

Start with `AGENTS.md` and `.knowledge/README.md`. Read only the documentation relevant to the task.

- `CONTRIBUTING.md` owns contribution and review rules. Preserve its stricter independent-review gates.
- `TESTING-PLAN.md` owns commands, CI mapping and evidence limits; do not replace them with generic coverage advice.
- `UPGRADE-PLAN.md` and `docs/roadmap/README.md` own scope and acceptance. Preserve owner-deferred work as deferred.
- `docs/commit-versioning.md` owns release metadata. The current command is `node update-version.cjs`;
  commit keywords do not automatically bump versions. Docs/tooling-only changes do not require a product bump.
- Cached product asset changes still require the complete fresh release contract.
- Every manual PR includes a new neutral knowledge record or a concrete no-impact reason.
- Keep authentication, ownership, offline queues and user data intact. Never expose private data or weaken checks.
- Use the repository's supported Node versions and a clean locked install for product checks.
- Run `node .knowledge/check.mjs --base <PR-base-SHA>` for knowledge delivery.

The private central knowledge base is a reference when accessible; local validation does not need its credentials.
