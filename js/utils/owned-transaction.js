import { runTransaction, getDocFromServer } from 'https://www.gstatic.com/firebasejs/11.6.1/firebase-firestore.js';
import { getCurrentUser } from '../auth.js';
import { captureAccountScope, isAccountScopeCurrent } from './account-scope.js';
import { firebaseUsageTracker } from './firebase-usage-tracker.js';
import { isSyncProtocolPolicy, syncProtocolGlobalRef, syncProtocolUserRef } from './sync-protocol-contract.js';

const MAX_DENIED_ATTEMPTS = 3;
const noCommitProofs = new WeakMap();
const observedSdkFailures = new WeakSet();
export function hasTransactionNoCommitProof(error, userId, invocation, { forCancellation = false } = {}) {
    const proof = error && noCommitProofs.get(error);
    return !!proof && proof.userId === userId && proof.invocation === invocation && (!forCancellation || proof.canCancel);
}
const authoritative = snapshot => snapshot.metadata?.fromCache !== true && snapshot.metadata?.hasPendingWrites !== true;
const revisionValue = (snapshot, field) => {
    const value = snapshot.data()?.[field];
    return Number.isInteger(value) && value >= 0 ? value : 0;
};

async function canRetryRevisionDenied(db, userId, scope, revisionRef, field, observed, label) {
    assertMutationOwner(userId, scope);
    try {
        const current = await getDocFromServer(revisionRef);
        firebaseUsageTracker.trackRead?.(1, `${label}.deniedProof`);
        assertMutationOwner(userId, scope);
        if (!authoritative(current) || revisionValue(current, field) <= observed) return false;
        const [global, policy] = await Promise.all([
            getDocFromServer(syncProtocolGlobalRef(db)), getDocFromServer(syncProtocolUserRef(db, userId)),
        ]);
        firebaseUsageTracker.trackRead?.(2, `${label}.deniedProof`);
        assertMutationOwner(userId, scope);
        return global.exists() && policy.exists() && authoritative(global) && authoritative(policy)
            && isSyncProtocolPolicy(global.data()) && isSyncProtocolPolicy(policy.data(), global.data());
    } catch (error) {
        assertMutationOwner(userId, scope);
        if (error.code === 'sync/owner-changed') throw error;
        return false;
    }
}

export function assertMutationOwner(userId, scope = null) {
    if (!userId || getCurrentUser()?.uid !== userId
        || (scope && !isAccountScopeCurrent(scope, getCurrentUser()?.uid))) {
        const error = new Error('Operation belongs to a different account session');
        error.code = 'sync/owner-changed';
        throw error;
    }
}

// Reducers must be side-effect free: Firestore may execute them again when any
// read document changes. No cache/UI writes belong inside a transaction callback.
export async function runOwnedTransaction(db, userId, reducer, label = 'sync.transaction', { revisionRef, revisionField = 'revision', ownerScope, invocation = {} } = {}) {
    const scope = ownerScope || captureAccountScope(userId, { mutations: false });
    const callbacks = []; let sdkSucceeded = false; let lastSdkError; let freshSdkError = false;
    let lastDenied;
    try {
        assertMutationOwner(userId, scope);
        for (let attempt = 1; attempt <= MAX_DENIED_ATTEMPTS; attempt++) {
            let committedWrites = 0; let observed = null;
            try {
                const result = await runTransaction(db, async transaction => {
                    const callback = { writes: 0, ready: false }; callbacks.push(callback);
                    assertMutationOwner(userId, scope);
                    committedWrites = 0; observed = null;
                    const measured = {
                        async get(reference) {
                            const snapshot = await transaction.get(reference);
                            if (revisionRef?.path === reference.path) observed = revisionValue(snapshot, revisionField);
                            firebaseUsageTracker.trackRead?.(1, `${label}.read`);
                            return snapshot;
                        },
                        set(...args) { committedWrites++; callback.writes++; return transaction.set(...args); },
                        delete(...args) { committedWrites++; callback.writes++; return transaction.delete(...args); },
                    };
                    if (attempt > 1) {
                        // Only a denial recovery pays these reads. Keep the fence
                        // in the transaction's read set through the retry commit.
                        const [global, policy] = await Promise.all([
                            measured.get(syncProtocolGlobalRef(db)), measured.get(syncProtocolUserRef(db, userId)),
                        ]);
                        assertMutationOwner(userId, scope);
                        if (!global.exists() || !policy.exists() || !isSyncProtocolPolicy(global.data())
                            || !isSyncProtocolPolicy(policy.data(), global.data())) throw lastDenied;
                    }
                    const value = await reducer(measured, () => assertMutationOwner(userId, scope));
                    callback.ready = true;
                    return value;
                }, { maxAttempts: 5 });
                sdkSucceeded = true;
                if (committedWrites) firebaseUsageTracker.trackWrite(committedWrites, `${label}.commit`);
                return result;
            } catch (error) {
                if (sdkSucceeded) throw error;
                lastSdkError = error;
                freshSdkError = !!error && typeof error === 'object' && !observedSdkFailures.has(error);
                if (error && typeof error === 'object') observedSdkFailures.add(error);
                const denied = ['permission-denied', 'firestore/permission-denied'].includes(error.code);
                if (!denied || !revisionRef || observed === null
                || !await canRetryRevisionDenied(db, userId, scope, revisionRef, revisionField, observed, label)) throw error;
                lastDenied = error;
                if (attempt === MAX_DENIED_ATTEMPTS) {
                    const exhausted = new Error('Concurrent synchronization is still busy; original intent retained for retry', { cause: error });
                    exhausted.code = 'sync/retry-exhausted'; exhausted.userId = userId;
                    throw exhausted;
                }
            }
        }
    } catch (error) {
        // A fresh wrapper binds proof to this invocation, never to a reused
        // SDK Error object. SDK 11.6.1 invokes Commit only after a fulfilled
        // callback; retries invoke another callback. Any earlier ready writer
        // or later callback keeps the result ambiguous, irrespective of code.
        const failure = new Error(error?.message || String(error), { cause: error });
        if (error?.code) failure.code = error.code;
        if (error?.userId) failure.userId = error.userId;
        if (error?.result) failure.result = error.result;
        const ready = callbacks.filter(callback => callback.ready && callback.writes > 0);
        const rejectedSingleCommit = ready.length === 1 && ready[0] === callbacks.at(-1)
            && freshSdkError && error === lastSdkError && error.name === 'FirebaseError'
            && ['permission-denied', 'firestore/permission-denied'].includes(error.code);
        if (!sdkSucceeded && (!ready.length || rejectedSingleCommit)) noCommitProofs.set(failure, { userId, invocation, canCancel: rejectedSingleCommit });
        throw failure;
    }
}
