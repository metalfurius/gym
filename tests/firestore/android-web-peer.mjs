// A second client for the native integration suite. Every request is confined
// to the demo project on the local emulator, including the real web repository.
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { initializeTestEnvironment } from '@firebase/rules-unit-testing';
import { createMockUserToken } from '@firebase/util';
import { doc, getDoc, setDoc } from 'firebase/firestore';
import { createSavedWorkoutRepository } from '../../js/utils/saved-workout-repository.js';
import { createEditPayload } from '../../js/utils/saved-workout-wire.js';

const projectId = 'demo-gym-sync';
const host = process.env.FIRESTORE_EMULATOR_HOST;
assert.match(host || '', /^127\.0\.0\.1:\d+$/);
const [action, uid, id, value] = process.argv.slice(2);
assert.match(uid || '', /^android-test-[a-z0-9-]+$/);
const root = `projects/${projectId}/databases/(default)/documents`;
const token = createMockUserToken({ sub: uid, user_id: uid }, projectId);
const scope = { uid, assertCurrent() {}, getIdToken: async () => token };
const localFetch = (url, options) => {
    const parsed = new URL(url);
    assert.equal(parsed.origin, 'https://firestore.googleapis.com');
    assert.ok(parsed.pathname.startsWith(`/v1/${root}`));
    return fetch(`http://${host}${parsed.pathname}`, options);
};
const repository = createSavedWorkoutRepository({ projectId, fetchImpl: localFetch });
let environment;
let result;
try {
    if (action === 'seed') {
        environment = await initializeTestEnvironment({ projectId, firestore: {
            host: '127.0.0.1', port: Number(host.split(':')[1]),
            rules: await readFile(new URL('../../firestore.rules', import.meta.url), 'utf8'),
        } });
        await environment.withSecurityRulesDisabled(async context => {
            const db = context.firestore();
            await setDoc(doc(db, 'runtime_config/sync_protocol'), { version: 1, epoch: 'gym-sync-v1-2026-11' });
            await setDoc(doc(db, 'runtime_config/saved_edit_protocol'), { version: 1, epoch: 'gym-saved-edit-v1' });
            await setDoc(doc(db, `users/${uid}/app_data/user_preferences`), {
                schemaVersion: 3, preferencesRevision: 0, weeklyTargetSessions: 3,
                weeklyTargetDays: 3, weeklyTargetBaselineSessions: 3, weeklyOutcomesByWeek: {},
                weeklyTargetsByWeek: { [id]: { targetSessions: 3, targetDays: 3, savesUsed: 0,
                    revision: 0, updatedAtIso: '2026-12-01T10:00:00Z', futureMetadata: 'old' } },
            });
        });
        result = { token };
    } else if (action === 'edit') {
        const baseline = await repository.read(scope, id);
        const payload = createEditPayload(baseline, { userId: uid, sessionId: id,
            operationId: `web-edit-${crypto.randomUUID()}`, changes: [{ field: 'label', value }] });
        result = await repository.commit(scope, payload);
    } else if (action === 'read') {
        result = await repository.read(scope, id);
    } else if (action === 'metadata') {
        environment = await initializeTestEnvironment({ projectId, firestore: { host: '127.0.0.1', port: Number(host.split(':')[1]) } });
        const db = environment.authenticatedContext(uid).firestore();
        const ref = doc(db, `users/${uid}/app_data/user_preferences`);
        const current = (await getDoc(ref)).data();
        await setDoc(ref, { ...current, preferencesRevision: current.preferencesRevision + 1,
            weeklyTargetsByWeek: { ...current.weeklyTargetsByWeek, [id]: {
                ...current.weeklyTargetsByWeek[id], futureMetadata: 'new', newlyAdded: { retained: true },
            } } });
        result = { changed: true };
    } else throw new Error('Unknown emulator peer action');
    process.stdout.write(`${JSON.stringify(result)}\n`);
} finally { await environment?.cleanup(); }
