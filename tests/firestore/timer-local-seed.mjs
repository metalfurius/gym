import assert from 'node:assert/strict';
import { initializeTestEnvironment } from '@firebase/rules-unit-testing';
import { doc, setDoc } from 'firebase/firestore';

// Only these two globally seeded protocol attestations, in a disposable
// emulator. No account data or credentials, no production SDK initialization.
assert.equal(process.env.FIRESTORE_EMULATOR_HOST, '127.0.0.1:8189');
assert.equal(process.env.FIREBASE_AUTH_EMULATOR_HOST, '127.0.0.1:9099');
assert.equal(process.env.GCLOUD_PROJECT, 'demo-gym-sync');
const environment = await initializeTestEnvironment({ projectId: 'demo-gym-sync', firestore: { host: '127.0.0.1', port: 8189 } });
try {
    await environment.withSecurityRulesDisabled(async context => {
        const db = context.firestore();
        await setDoc(doc(db, 'runtime_config/sync_protocol'), { version: 1, epoch: 'gym-sync-v1-2026-11' });
        await setDoc(doc(db, 'runtime_config/saved_edit_protocol'), { version: 1, epoch: 'gym-saved-edit-v1' });
    });
    process.stdout.write('Local-only protocol fixtures seeded.\n');
} finally {
    await environment.cleanup();
}
