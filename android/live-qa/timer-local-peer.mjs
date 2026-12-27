import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { createSavedWorkoutRepository } from '../../js/utils/saved-workout-repository.js';
import { editHash } from '../../js/utils/saved-workout-wire.js';
import { encodeBackupFields } from '../../js/utils/backup-codec.js';

// An independent actual web reader, signed into the official *local* Auth
// emulator as the same minted owner. Never make a production request.
async function main() {
    assert.ok(process.env.FIRESTORE_EMULATOR_HOST === '127.0.0.1:8189' && process.env.FIREBASE_AUTH_EMULATOR_HOST === '127.0.0.1:9099' && process.env.GCLOUD_PROJECT === 'demo-gym-sync');
    const [file, action, id] = process.argv.slice(2);
    const fixture = JSON.parse(await readFile(file, 'utf8'));
    assert.ok(/^gym-android-pilot-[a-f0-9]{32}@example\.invalid$/.test(fixture.email) && /^[A-Za-z0-9_-]{20,128}$/.test(fixture.uid));
    assert.ok(typeof fixture.password === 'string' && fixture.password.length > 30 && /^(?:read|absent)$/.test(action));
    assert.ok(/^[a-f0-9-]{36}$/.test(id));
    if (action === 'absent') assert.ok(id !== fixture.capture);
    const response = await fetch('http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=gym-local-timer-qa', {
        redirect: 'error', method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ email: fixture.email, password: fixture.password, returnSecureToken: true }),
    });
    assert.ok(response.status === 200);
    const auth = await response.json();
    assert.ok(auth.localId === fixture.uid && auth.email === fixture.email);
    const token = auth.idToken.split('.');
    assert.ok(token.length === 3 && token[2] === '');
    const claims = JSON.parse(Buffer.from(token[1], 'base64url').toString('utf8'));
    assert.ok(claims.aud === 'demo-gym-sync' && claims.iss === 'https://securetoken.google.com/demo-gym-sync' && claims.sub === fixture.uid);
    const root = '/v1/projects/demo-gym-sync/databases/(default)/documents';
    const localFetch = (url, options) => {
        const parsed = new URL(url);
        assert.ok(parsed.origin === 'https://firestore.googleapis.com' && !parsed.username && !parsed.password && !parsed.search && !parsed.hash && parsed.pathname.startsWith(root));
        const suffix = parsed.pathname.slice(root.length);
        assert.ok(suffix === `/users/${fixture.uid}/sesiones_entrenamiento/${id}` && (!options?.method || options.method === 'GET'));
        return fetch(`http://127.0.0.1:8189${parsed.pathname}`, { ...options, redirect: 'error' });
    };
    const repository = createSavedWorkoutRepository({ projectId: 'demo-gym-sync', fetchImpl: localFetch });
    const scope = { uid: fixture.uid, assertCurrent() {}, getIdToken: async () => auth.idToken };
    const document = await repository.read(scope, id);
    if (action === 'absent') {
        assert.ok(document === null);
        process.stdout.write('{"absent":true}\n');
    } else {
        assert.ok(document && document.fields.userId.stringValue === fixture.uid && document.fields.sessionId.stringValue === id);
        process.stdout.write(`${JSON.stringify({ fieldsHash: await editHash(encodeBackupFields(document.fields)), actualLocalAuth: true })}\n`);
    }
}
try { await main(); } catch { process.stderr.write('Local-only web peer failed its identity/route/read gate.\n'); process.exitCode = 1; }
