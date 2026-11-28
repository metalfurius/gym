import * as sdk from '../mocks/firebase-firestore.js';
import { reads } from './daily-hub-environment.js';
export * from '../mocks/firebase-firestore.js';

async function read(kind, reference, operation) {
    const path = reference.__type === 'query' ? reference.source.path : reference.path;
    const constraints = reference.constraints || [];
    const cap = constraints.find(item => item.__constraint === 'limit')?.count;
    const record = { kind, path, limit: cap || null, online: navigator.onLine,
        weekly: cap === 1501 && constraints.filter(item => item.__constraint === 'where').length === 1,
        latest: cap === 1 && constraints.length === 2, at: new Date().toISOString() };
    reads.push(record);
    if (!navigator.onLine) throw new Error('Fixture SDK network read attempted while offline');
    const value = await operation();
    record.returnedDocuments = kind === 'query' ? value.docs.length : Number(value.exists());
    return value;
}
export const getDoc = reference => read('document', reference, () => sdk.getDoc(reference));
export const getDocFromServer = reference => read('server-document', reference, () => sdk.getDocFromServer(reference));
export const getDocs = reference => read('query', reference, () => sdk.getDocs(reference));
export const runTransaction = (db, reducer, options) => sdk.runTransaction(db, transaction => reducer({
    get: reference => read('transaction-document', reference, () => transaction.get(reference)),
    set: (...args) => transaction.set(...args), delete: (...args) => transaction.delete(...args),
}), options);
