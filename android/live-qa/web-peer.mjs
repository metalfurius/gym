import { readFile } from 'node:fs/promises';
import assert from 'node:assert/strict';
import { createSavedWorkoutRepository } from '../../js/utils/saved-workout-repository.js';
import { createEditPayload, editHash } from '../../js/utils/saved-workout-wire.js';
import { encodeBackupFields, validateEncodedBackupRecord } from '../../js/utils/backup-codec.js';

const [configPath, action, id, label] = process.argv.slice(2);
const account = JSON.parse(await readFile(configPath, 'utf8'));
assert.match(account.email, /^gym-android-pilot-[a-z0-9]+@example\.invalid$/);
assert.ok(account.uid && account.createdAt);
const config = await readFile(new URL('../../js/firebase-config.js', import.meta.url), 'utf8');
const key = config.match(/apiKey:\s*'([^']+)'/)[1];
const projectId = config.match(/projectId:\s*'([^']+)'/)[1];
assert.equal(projectId, 'gymm-178fb');
const authResponse = await fetch(`https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=${key}`, {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email: account.email, password: account.password, returnSecureToken: true }),
});
assert.equal(authResponse.status, 200, 'QA web peer login failed');
const auth = await authResponse.json();
assert.equal(auth.localId, account.uid, 'QA web peer owner mismatch');
const scope = { uid: account.uid, assertCurrent() {}, getIdToken: async () => auth.idToken };
const repo = createSavedWorkoutRepository({ projectId });
let result;
if (action === 'read') {
    const document = await repo.read(scope, id);
    assert.ok(document, 'Expected QA session');
    result = { fieldsHash: await editHash(encodeBackupFields(document.fields)), label: document.fields.nombreEntrenamiento.stringValue };
} else if (action === 'absent') {
    assert.ok(typeof id === 'string' && id !== account.capture && /^[0-9a-f-]{36}$/.test(id), 'Only distinct synthetic capture absence may be checked');
    assert.equal(await repo.read(scope, id), null, 'Added QA session was not removed');
    result = { absent: true };
} else if (action === 'edit') {
    const document = await repo.read(scope, id);
    const payload = createEditPayload(document, { userId: account.uid, sessionId: id,
        operationId: `android-web-qa-${crypto.randomUUID()}`, changes: [{ field: 'label', value: label }] });
    const committed = await repo.commit(scope, payload);
    result = { status: committed.status };
} else if (action === 'validate-backup') {
    let input = '';
    for await (const part of process.stdin) input += part;
    const backup = JSON.parse(input);
    assert.equal(backup.owner.uid, account.uid);
    assert.equal(backup.format, 'gym-workout-history-backup');
    for (const collection of Object.values(backup.collections)) {
        for (const record of collection.records) validateEncodedBackupRecord(record);
    }
    result = { valid: true };
} else throw new Error('Unsupported QA web action');
process.stdout.write(`${JSON.stringify(result)}\n`);
