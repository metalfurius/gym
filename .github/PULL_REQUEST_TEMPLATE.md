## Description

<!-- Describe the goal, user impact, and technical approach. -->

## PR Stage (Major Feature Workflow)

<!-- For major features, keep one long-lived PR and update this stage over time. -->

- [ ] Draft
- [ ] In Progress
- [ ] Merge Candidate

## Scope Type

- [ ] Major feature (single long-lived draft PR)
- [ ] Maintenance/dependency update (separate from feature PRs)
- [ ] Bug fix
- [ ] Documentation-only change

## Iteration Log

<!-- Keep this updated each time the PR is refreshed. -->

- Date:
- Iteration summary:
- Risk notes:
- Follow-up items:

## Release metadata

<!-- Follow CONTRIBUTING.md and docs/commit-versioning.md. Keywords do not bump versions automatically. -->

- [ ] Docs/tooling only: product version unchanged, or reason documented
- [ ] Cached product assets changed: release owner prepared and verified the complete release contract

## Required Gate Status

<!-- Mark only when each gate is green for this PR revision. -->

- [ ] `npm run lint:ratchet`
- [ ] `npm run test:app`
- [ ] `npm run test:app:offline`
- [ ] `npm run test:coverage:gate`
- [ ] `npm run test:no-skips`

## Testing and Validation

<!-- List added/updated tests and manual checks. -->

- Automated tests updated:
- Manual validation done:
- Offline/retry behavior checked (if touched):

## Checklist

- [ ] I performed a self-review
- [ ] Docs are updated for behavior/process changes
- [ ] No unrelated changes were mixed into this PR
- [ ] New or changed behavior has test coverage

## Related Issues

<!-- Example: Closes #123 -->

## Screenshots (if applicable)

## Additional Notes

<!-- project-knowledge:start -->
## Knowledge impact

- New record: `.knowledge/changes/<id>.json`
- Impact: `update` with local docs changed, or `none` with a concrete reason.
- Evidence and limits:
- [ ] No private content, credentials or production data in the record.
- [ ] Product checks and any stricter review policy preserved.
<!-- project-knowledge:end -->
