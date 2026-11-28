/** @jest-environment node */
import { describe, expect, it, jest } from '@jest/globals';
import { PortableBackupService, BACKUP_FORMAT } from '../../js/utils/backup-service.js';

const timestamp = '2026-11-20T00:00:00.123456789Z';
const records = count => Array.from({ length: count }, (_, i) => ({ id: `id-${String(i).padStart(4, '0')}`, fields: {
    fecha: { timestampValue: timestamp }, peso: { doubleValue: '62.512345678901' },
    legacy: { stringValue: 'alias' }, unknown: { integerValue: '9223372036854775807' },
} }));

function setup({ sessions = records(0), routines = records(0), preferences = null, dataForPass } = {}) {
    let uid = 'alice';
    let generation = 1;
    let pass = 0;
    const store = new Map();
    const cache = { get: jest.fn(async key => store.get(key)), set: jest.fn(async (key, value) => store.set(key, structuredClone(value))) };
    const repository = {
        listPage: jest.fn(async (scope, name, { pageToken }) => {
            expect(scope.uid).toBe('alice');
            if (name === 'sesiones_entrenamiento' && !pageToken) pass += 1;
            const data = dataForPass ? dataForPass(name, pass) : name === 'routines' ? routines : sessions;
            const offset = pageToken ? Number(pageToken) : 0;
            const end = offset + 100;
            return { records: structuredClone(data.slice(offset, end)), nextPageToken: end < data.length ? String(end) : null, eof: end >= data.length };
        }),
        readPreferences: jest.fn(async () => ({ exists: !!preferences, record: preferences ? structuredClone(preferences) : null })),
    };
    const service = new PortableBackupService({ repository, cache, getUser: () => ({ uid, getIdToken() { throw new Error('token must not enter backup'); } }),
        getAuthGeneration: () => generation, getPendingCount: owner => owner === 'alice' ? 2 : 100,
        getRevision: () => 'v2.8.4', now: () => Date.parse('2026-11-20T12:00:00Z') });
    return { service, repository, cache, store, switchAwayAndBack: () => { uid = 'bob'; generation++; uid = 'alice'; generation++; } };
}

describe('full portable backup enumeration and completeness', () => {
    it('rejects a local data generation change and a durable cross-client fence change during enumeration', async () => {
        const local = setup();
        let generation = 0;
        local.service.getDataGeneration = () => generation;
        await expect(local.service.exportCloud({ onProgress: () => { generation++; } })).rejects.toThrow('Saved data changed');
        expect(local.cache.set).not.toHaveBeenCalled();
        const crossClient = setup();
        let fence = 'old';
        crossClient.cache.getFence = async () => fence;
        await expect(crossClient.service.exportCloud({ onProgress: () => { fence = 'new'; } })).rejects.toThrow('Saved data changed');
        expect(crossClient.cache.set).not.toHaveBeenCalled();
    });
    it('enumerates over a page of both collections twice, with equal dates and raw values', async () => {
        const fixture = setup({ sessions: records(205), routines: records(103), preferences: { id: 'user_preferences', fields: {
            weeklyTargetSessions: { integerValue: '4' }, weeklyTargetDays: { integerValue: '4' },
        } } });
        const progress = jest.fn();
        const result = await fixture.service.exportCloud({ onProgress: progress });
        expect(result).toMatchObject({ format: BACKUP_FORMAT, schemaVersion: 1, owner: { uid: 'alice' },
            source: 'cloud', complete: true, consistency: { stable: true, atomicSnapshot: false, passes: 2 },
            excludedPendingMutations: { count: 2, dataIncluded: false } });
        expect(fixture.repository.listPage).toHaveBeenCalledTimes(10);
        expect(fixture.repository.readPreferences).toHaveBeenCalledTimes(2);
        expect(result.collections.sesiones_entrenamiento).toMatchObject({ count: 205, pages: 3, reachedEnd: true, complete: true });
        expect(result.collections.routines).toMatchObject({ count: 103, pages: 2, complete: true });
        expect(result.collections.sesiones_entrenamiento.records.map(x => x.id)).toEqual(Array.from({ length: 205 }, (_, i) => `id-${String(i).padStart(4, '0')}`));
        expect(result.collections.sesiones_entrenamiento.records[204].fields).toEqual({
            fecha: { timestampValue: timestamp }, peso: { doubleValue: '62.512345678901' },
            legacy: { stringValue: 'alias' }, unknown: { integerValue: '9223372036854775807' },
        });
        const text = JSON.stringify(result);
        expect(text).not.toMatch(/getIdToken|synthetic-test-token|refreshToken/);
        expect(progress).toHaveBeenCalledTimes(10);
    });

    it('recognizes fully enumerated empty collections and a missing preference document', async () => {
        const { service, repository } = setup();
        const result = await service.exportCloud();
        expect(result.complete).toBe(true);
        expect(result.collections.user_preferences).toMatchObject({ exists: false, count: 0, complete: true, records: [] });
        expect(result.collections.routines).toMatchObject({ count: 0, pages: 1, reachedEnd: true });
        expect(repository.listPage).toHaveBeenCalledTimes(4);
    });

    it('verifies a changed enumeration again and completes only when the next complete pass agrees', async () => {
        const { service } = setup({ dataForPass: (name, pass) => name === 'routines' ? [] : [{
            id: 'same-id', fields: { value: { integerValue: String(Math.min(pass, 2)) } },
        }] });
        const result = await service.exportCloud();
        expect(result.consistency.passes).toBe(3);
        expect(result.complete).toBe(true);
        expect(result.collections.sesiones_entrenamiento.records[0].fields.value).toEqual({ integerValue: '2' });
    });

    it('labels persistent concurrent changes incomplete after the stated bound', async () => {
        const { service, repository } = setup({ dataForPass: (name, pass) => name === 'routines' ? [] : [{
            id: 'same-id', fields: { value: { integerValue: String(pass) } },
        }] });
        const result = await service.exportCloud();
        expect(result.complete).toBe(false);
        expect(result.consistency).toMatchObject({ passes: 3, stable: false, atomicSnapshot: false });
        expect(result.warnings).toContain('changed-during-export');
        expect(Object.values(result.collections).every(x => x.complete === false)).toBe(true);
        expect(repository.listPage).toHaveBeenCalledTimes(6);
    });

    it('returns no file result or persisted snapshot after mid-page failure, cancellation or A→B→A', async () => {
        const failed = setup({ sessions: records(101) });
        failed.repository.listPage.mockImplementationOnce(async () => ({ records: records(100), eof: false, nextPageToken: '100' }))
            .mockRejectedValueOnce(new Error('second page unavailable'));
        await expect(failed.service.exportCloud()).rejects.toThrow('second page unavailable');
        expect(failed.cache.set).not.toHaveBeenCalled();
        const cancelled = setup();
        const controller = new AbortController();
        await expect(cancelled.service.exportCloud({ signal: controller.signal, onProgress: () => controller.abort() })).rejects.toThrow();
        expect(cancelled.cache.set).not.toHaveBeenCalled();
        const switched = setup();
        await expect(switched.service.exportCloud({ onProgress: switched.switchAwayAndBack })).rejects.toThrow('Account changed');
        expect(switched.cache.set).not.toHaveBeenCalled();
    });

    it('rejects duplicate IDs and nonadvancing cursors rather than skipping or claiming exhaustion', async () => {
        const fixture = setup({ sessions: records(101) });
        fixture.repository.listPage.mockResolvedValue({ records: records(1), eof: false, nextPageToken: 'same' });
        await expect(fixture.service.exportCloud()).rejects.toThrow('repeated an ID');
        fixture.repository.listPage.mockResolvedValue({ records: [], eof: false, nextPageToken: 'same' });
        await expect(fixture.service.exportCloud()).rejects.toThrow('cursor did not advance');
        expect(fixture.cache.set).not.toHaveBeenCalled();
    });

    it('downloads complete server data even when the local copy cannot be saved', async () => {
        const { service, cache } = setup();
        cache.set.mockRejectedValue(new Error('quota exceeded'));
        expect(await service.exportCloud()).toMatchObject({ complete: true, localCopySaved: false });
    });

    it('exports an explicitly incomplete last local observation without network or credential reads', async () => {
        const { service, repository } = setup({ sessions: records(1) });
        const cloud = await service.exportCloud();
        repository.listPage.mockClear();
        repository.readPreferences.mockClear();
        const local = await service.exportLocal();
        expect(local).toMatchObject({ source: 'local-only', complete: false, consistency: { stable: false, atomicSnapshot: false, passes: 0 } });
        expect(local.collections.sesiones_entrenamiento.records).toEqual(cloud.collections.sesiones_entrenamiento.records);
        expect(local.collections.sesiones_entrenamiento.dataAsOf).toBe(cloud.exportedAt);
        expect(local.collections.sesiones_entrenamiento.complete).toBe(false);
        expect(repository.listPage).not.toHaveBeenCalled();
        expect(repository.readPreferences).not.toHaveBeenCalled();
    });

    it('reports absent local data as unknown, and rejects foreign/corrupt cached data', async () => {
        const { service, store } = setup();
        const missing = await service.exportLocal();
        expect(missing.collections.user_preferences).toMatchObject({ exists: null, count: 0, dataAsOf: null, reachedEnd: false });
        await service.exportCloud();
        const saved = store.get('portable-backup:raw:v1:alice');
        store.set('portable-backup:raw:v1:alice', { ...saved, ownerId: 'bob' });
        await expect(service.exportLocal()).rejects.toThrow('Invalid local backup');
        store.set('portable-backup:raw:v1:alice', { ...saved, collections: { ...saved.collections,
            routines: { ...saved.collections.routines, count: 1 },
        } });
        await expect(service.exportLocal()).rejects.toThrow('count');
    });

    it.each([
        ['changed typed value', value => { value.collections.sesiones_entrenamiento.records[0].fields.peso.doubleValue = '65.5'; }, 'fingerprint'],
        ['changed observation metadata', value => { value.collections.routines.pages += 1; }, 'fingerprint'],
        ['future observation date', value => { value.dataAsOf = '2027-01-01T00:00:00.000Z'; }, 'future observation'],
        ['invalid calendar observation', value => { value.dataAsOf = '2026-02-30T12:00:00.000Z'; }, 'calendar timestamp'],
        ['invalid record timestamp', value => { value.collections.sesiones_entrenamiento.records[0].updateTime = 'invalid'; }, 'updateTime'],
        ['extra record payload', value => { value.collections.sesiones_entrenamiento.records[0].refreshToken = 'must-not-export'; }, 'unsupported property'],
        ['duplicate record identity', value => {
            value.collections.sesiones_entrenamiento.records.push(value.collections.sesiones_entrenamiento.records[0]);
            value.collections.sesiones_entrenamiento.count++;
        }, 'duplicate identity'],
        ['wrong preference identity', value => { value.collections.user_preferences.records[0].id = 'another-preference'; }, 'preferences observation'],
        ['false preference presence', value => { value.collections.user_preferences.exists = false; }, 'preferences observation'],
        ['unknown preference presence', value => { value.collections.user_preferences.exists = null; }, 'preferences observation'],
        ['extra root credentials', value => { value.auth = { token: 'must-not-export' }; }, 'Invalid local backup snapshot'],
    ])('rejects corrupted local cache: %s', async (_label, corrupt, message) => {
        const { service, store } = setup({ sessions: records(1), preferences: { id: 'user_preferences', fields: {} } });
        await service.exportCloud();
        const key = 'portable-backup:raw:v1:alice';
        const cached = structuredClone(store.get(key));
        corrupt(cached); store.set(key, cached);
        await expect(service.exportLocal()).rejects.toThrow(message);
    });

    it('does not refresh the original observation timestamp when an old local copy is downloaded again', async () => {
        const { service } = setup({ sessions: records(1) });
        const cloud = await service.exportCloud();
        service.now = () => Date.parse('2026-11-22T12:00:00.000Z');
        const local = await service.exportLocal();
        expect(local.exportedAt).toBe('2026-11-22T12:00:00.000Z');
        expect(local.collections.sesiones_entrenamiento.dataAsOf).toBe(cloud.exportedAt);
        expect(local.consistency.startedAt).toBe(cloud.exportedAt);
        expect(local.complete).toBe(false);
    });

    it('bounds verification to at most three passes and rejects invalid pending counts', async () => {
        const { service } = setup();
        expect(() => new PortableBackupService({ maxPasses: 4 })).toThrow('verification bound');
        service.getPendingCount = () => -1;
        await expect(service.exportCloud()).rejects.toThrow('owner-scoped pending');
    });

    it('passes an account guard and a real durability requirement to the cache adapter', async () => {
        const { service, cache, switchAwayAndBack } = setup();
        await service.exportCloud();
        const options = cache.set.mock.calls[0][2];
        expect(options.requireDurable).toBe(true);
        expect(options.ifCurrent()).toBe(true);
        switchAwayAndBack();
        expect(options.ifCurrent()).toBe(false);
    });
});
