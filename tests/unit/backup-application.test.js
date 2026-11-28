import fs from 'node:fs';
import { webcrypto } from 'node:crypto';
import { fileURLToPath } from 'node:url';
import { TextEncoder } from 'node:util';
import { afterEach, beforeEach, describe, expect, it, jest } from '@jest/globals';
import { initBackupApplication } from '../../js/modules/backup-application.js';
import { beginAccountSession } from '../../js/utils/account-scope.js';
import { setCurrentUser } from '../../js/utils/auth-state.js';
import { LocalFirstCache } from '../../js/utils/local-first-cache.js';
import { backupCacheKey } from '../../js/utils/backup-state.js';
import { backupFixtureDocuments } from '../fixtures/backup-rest-fixture.js';

const html = fs.readFileSync(fileURLToPath(new URL('../../index.html', import.meta.url)), 'utf8');
const instances = [];
const tick = () => new Promise(resolve => setTimeout(resolve, 0));
let token;
function owner(uid) {
    setCurrentUser({ uid, getIdToken: token });
    beginAccountSession(uid);
}
function cacheStore() {
    const cache = new LocalFirstCache(); cache.indexedDbEnabled = false; cache.indexedDbExpected = false;
    return cache;
}
function setup({ sessions = 5, routines = 3 } = {}) {
    const cache = cacheStore();
    const queueListeners = new Set();
    const queue = { pendingOperations: [
        { descriptor: { type: 'session.save', payload: { userId: 'alice', secretPending: 'excluded' } } },
        { descriptor: { type: 'session.save', payload: { userId: 'bob', secretPending: 'foreign' } } },
        { ownerId: 'bob', descriptor: { type: 'session.save', payload: { userId: 'alice' } } },
        { ownerId: 'alice', operation: () => {} },
    ], restorePersistedQueue: jest.fn(async () => {}),
    addQueueListener: listener => { queueListeners.add(listener); return () => queueListeners.delete(listener); } };
    const requests = [];
    const fetchImpl = jest.fn(async (url, options) => {
        requests.push({ url, options });
        const parsed = new URL(url);
        const parts = parsed.pathname.split('/');
        const uid = parts[parts.indexOf('users') + 1];
        if (parsed.pathname.endsWith('/app_data/user_preferences')) return { status: 404, ok: false };
        const collection = parts.at(-1);
        const documents = backupFixtureDocuments(uid, collection, collection === 'routines' ? routines : sessions);
        const offset = Number(parsed.searchParams.get('pageToken') || 0);
        const end = offset + Number(parsed.searchParams.get('pageSize'));
        return { status: 200, ok: true, json: async () => ({ documents: documents.slice(offset, end),
            ...(end < documents.length ? { nextPageToken: String(end) } : {}) }) };
    });
    const downloaded = [];
    const instance = initBackupApplication({ projectId: 'backup-fixture', cache, queue, fetchImpl,
        pageSize: 2, downloadFile: value => downloaded.push(JSON.parse(JSON.stringify(value))) });
    instances.push(instance);
    return { ...instance, cache, queue, requests, fetchImpl, downloaded,
        notifyQueue: () => { for (const listener of queueListeners) listener(); } };
}

beforeEach(() => {
    document.documentElement.innerHTML = new DOMParser().parseFromString(html, 'text/html').documentElement.innerHTML;
    Object.defineProperty(globalThis.crypto, 'subtle', { configurable: true, value: webcrypto.subtle });
    globalThis.TextEncoder = TextEncoder;
    Object.defineProperty(navigator, 'onLine', { configurable: true, value: true });
    token = jest.fn(async () => 'request-only-fixture-token'); owner('alice');
});
afterEach(() => { for (const instance of instances.splice(0)) instance.ui.destroy(); setCurrentUser(null); });

describe('real backup application adapters', () => {
    it('uses durable epochs to reject a late export from a separate cache instance without a local generation event', async () => {
        const fixture = setup();
        const otherClient = cacheStore();
        fixture.fetchImpl.mockImplementationOnce(async () => {
            await otherClient.remove(backupCacheKey('alice'));
            return { status: 200, ok: true, json: async () => ({ documents: [] }) };
        });
        const save = jest.spyOn(fixture.cache, 'set');
        await expect(fixture.service.exportCloud()).rejects.toThrow('Saved data changed');
        expect(save).not.toHaveBeenCalled();
    });

    it('keeps other UID snapshots and fails before the server operation if durable invalidation fails', async () => {
        const fixture = setup();
        await fixture.cache.set(backupCacheKey('alice-extra'), { untouched: true });
        await fixture.cache.withBackupMutation('alice', async () => {});
        expect(await fixture.cache.get(backupCacheKey('alice-extra'))).toEqual({ untouched: true });
        const operation = jest.fn();
        jest.spyOn(fixture.cache, 'writeToLocalStorage').mockReturnValue(false);
        await expect(fixture.cache.withBackupMutation('alice', operation)).rejects.toThrow('Durable cache invalidation');
        expect(operation).not.toHaveBeenCalled();
    });
    it('keeps a raw cloud download available without acknowledging a local copy when storage epochs cannot be read', async () => {
        const fixture = setup({ sessions: 0, routines: 0 });
        fixture.cache.readInvalidations = async () => { throw new Error('storage blocked'); };
        const set = jest.spyOn(fixture.cache, 'set');
        const result = await fixture.service.exportCloud();
        expect(result).toMatchObject({ source: 'cloud', complete: true, localCopySaved: false });
        expect(set).not.toHaveBeenCalled();
    });
    it('enumerates complete raw REST pages twice, scopes pending descriptors and reopens durable local-only data', async () => {
        const fixture = setup();
        await fixture.ui.prepare();
        expect(document.querySelector('#backup-status').textContent).not.toMatch(/No se pudo|Could not/);
        expect({ status: document.querySelector('#backup-status').textContent, hidden: document.querySelector('#backup-download').hidden }).toMatchObject({ hidden: false });
        document.querySelector('#backup-download').click();
        const result = fixture.downloaded[0];
        expect(result).toMatchObject({ complete: true, source: 'cloud', owner: { uid: 'alice' },
            excludedPendingMutations: { count: 1, dataIncluded: false }, consistency: { passes: 2, atomicSnapshot: false } });
        expect(result.collections.sesiones_entrenamiento.count).toBe(5);
        expect(result.collections.routines.count).toBe(3);
        expect(fixture.requests).toHaveLength(12);
        expect(result.collections.sesiones_entrenamiento.records.map(record => record.id)).toEqual(['id-0001', 'id-0002', 'id-0003', 'id-0004', 'literal%2F-ñ']);
        const typed = result.collections.sesiones_entrenamiento.records.at(-1).fields;
        expect(typed.nan).toEqual({ doubleValue: 'NaN' });
        expect(typed.negativeZero).toEqual({ doubleValue: '-0' });
        expect(typed.maxInt).toEqual({ integerValue: '9223372036854775807' });
        expect(typed.fecha).toEqual({ timestampValue: '2026-11-01T10:11:12.123456789Z' });
        expect(JSON.stringify(result)).not.toMatch(/request-only-fixture-token|secretPending|refreshToken|"uid":"bob"/);
        expect(fixture.requests.every(request => request.options.headers.Authorization === 'Bearer request-only-fixture-token')).toBe(true);
        fixture.ui.destroy();
        const reopened = new (fixture.service.constructor)({ ...fixture.service, cache: { get: (...args) => cacheStore().get(...args) } });
        const local = await reopened.exportLocal();
        expect(local).toMatchObject({ source: 'local-only', complete: false });
        expect(local.collections.sesiones_entrenamiento.dataAsOf).toBe(result.exportedAt);
        expect(local.collections.sesiones_entrenamiento.records).toEqual(result.collections.sesiones_entrenamiento.records);
    });

    it('clears completed exports on A→B→A and only reacts to the current UID pending count', async () => {
        const fixture = setup({ sessions: 0, routines: 0 });
        await fixture.ui.prepare();
        fixture.queue.pendingOperations.push({ descriptor: { payload: { userId: 'bob' } } }); fixture.notifyQueue();
        expect(document.querySelector('#backup-download').hidden).toBe(false);
        fixture.queue.pendingOperations.push({ descriptor: { payload: { userId: 'alice' } } }); fixture.notifyQueue();
        expect(document.querySelector('#backup-download').hidden).toBe(true);
        await fixture.ui.prepare(); owner('bob'); owner('alice');
        expect(document.querySelector('#backup-summary').hidden).toBe(true);
        document.querySelector('#backup-download').click(); expect(fixture.downloaded).toHaveLength(0);
    });

    it('aborts late pages on auth transitions or mutations and evicts the durable copy before the server operation', async () => {
        const fixture = setup();
        await fixture.ui.prepare();
        let release;
        const operation = fixture.cache.withSessionMutation('alice', async () => {
            expect(await fixture.cache.get(backupCacheKey('alice'), { allowStale: true })).toBeNull();
            await new Promise(resolve => { release = resolve; });
        });
        await tick();
        expect(document.querySelector('#backup-download').hidden).toBe(true);
        await expect(fixture.service.exportCloud()).rejects.toThrow('Saved data is changing');
        release(); await operation;
        let page;
        fixture.fetchImpl.mockImplementationOnce((_url, options) => new Promise(resolve => {
            page = () => resolve({ status: 200, ok: true, json: async () => ({ documents: [] }) });
            expect(options.signal).toBeDefined();
        }));
        const prepared = fixture.ui.prepare(); await tick(); owner('bob'); owner('alice'); page(); await prepared;
        expect(document.querySelector('#backup-download').hidden).toBe(true);
    });
});
