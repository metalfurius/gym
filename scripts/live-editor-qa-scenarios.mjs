// Fixed public-UI actions, never a remote command/workflow interpreter.
export function liveEditorPhases() {
    return [
        { name: 'both-initial-owned-fixtures', actor: 'both', action: 'initial' },
        { name: 'A-three-public-captures', actor: 'A', action: 'captures' },
        { name: 'both-ES-EN-keyboard-validation', actor: 'both', action: 'keyboard' },
        { name: 'A-online-raw-preserving-edit', actor: 'A', action: 'edit', change: 'online' },
        { name: 'both-surfaces-after-online', actor: 'both', action: 'surfaces' },
        { name: 'A-invalid-bodyweight-removes-derived-aliases', actor: 'A', action: 'invalid-body' },
        { name: 'A-offline-first-immutable-edit', actor: 'A', action: 'offline-first' },
        { name: 'A-offline-second-chained-edit', actor: 'A', action: 'offline-second' },
        { name: 'A-pending-overlay-visible', actor: 'A', action: 'pending-surface' },
        { name: 'A-cold-owned-profile-offline', actor: 'A', action: 'cold' },
        { name: 'A-reconnect-chain-exactly-once', actor: 'A', action: 'reconnect' },
        { name: 'both-reload-no-second-application', actor: 'both', action: 'no-reapply' },
        { name: 'both-surfaces-after-reconnect', actor: 'both', action: 'surfaces' },
        { name: 'B-captures-base-and-local-draft-before-A', actor: 'B', action: 'stale-base' },
        { name: 'A-commits-remote-version', actor: 'A', action: 'edit', change: 'remote' },
        { name: 'B-submits-held-stale-draft', actor: 'B', action: 'stale-submit' },
        { name: 'B-explicit-review-current-and-local', actor: 'B', action: 'review' },
        { name: 'B-resolves-with-new-operation', actor: 'B', action: 'resolve' },
        { name: 'both-surfaces-after-resolution', actor: 'both', action: 'surfaces' },
        { name: 'B-holds-delete-target-draft', actor: 'B', action: 'delete-base' },
        { name: 'A-public-deletes-remote-target', actor: 'A', action: 'delete-remote' },
        { name: 'B-retains-deleted-draft-copy-no-recreation', actor: 'B', action: 'deleted-draft' },
        { name: 'B-explicitly-fences-discarded-draft', actor: 'B', action: 'discard-deleted' },
        { name: 'A-queues-owned-edit-before-account-switch', actor: 'A', action: 'owner-queue' },
        { name: 'A-other-account-cannot-see-or-replay', actor: 'A', action: 'owner-other' },
        { name: 'A-primary-return-applies-original-owned-intent', actor: 'A', action: 'owner-return' },
        { name: 'both-final-raw-surfaces-and-read-budget', actor: 'both', action: 'surfaces' },
    ];
}

export function editorChanges(kind, runId) {
    const weight = value => ({ field: 'weight', exerciseIndex: 0, setIndex: 0, value });
    const reps = value => ({ field: 'reps', exerciseIndex: 0, setIndex: 0, value });
    const duration = value => ({ field: 'recordedDurationSeconds', exerciseIndex: 1, value });
    const values = {
        online: [
            { field: 'label', value: `Edited online ${runId}` },
            { field: 'notes', value: 'Notas · café · ES/EN' },
            weight('-2,5'),
            reps('9'),
            { field: 'exerciseNotes', exerciseIndex: 0, value: 'Saved measured load; goal unchanged' },
            duration('180'),
        ],
        first: [{ field: 'label', value: `Offline first ${runId}` }, weight('6,5'), reps('10')],
        second: [{ field: 'notes', value: `Offline second ${runId}` }, duration('210')],
        remote: [{ field: 'notes', value: `Remote A ${runId}` }, weight('7.5')],
        stale: [{ field: 'notes', value: `Local B retained ${runId}` }, weight('8,5')],
        deleted: [{ field: 'notes', value: `Deleted draft retained ${runId}` }],
        owned: [{ field: 'notes', value: `Owned intent across A-other-A ${runId}` }],
        invalidBody: [weight('-2.5')],
    };
    if (!values[kind]) throw new Error('EDITOR_QA_UNKNOWN_FIXED_CHANGE');
    return values[kind];
}
