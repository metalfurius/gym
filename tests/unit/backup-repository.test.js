/** @jest-environment node */
import { describe, expect, it, jest } from '@jest/globals';
import { createBackupRepository } from '../../js/utils/backup-repository.js';

const root = 'projects/test/databases/(default)/documents/users/alice';
const response = (payload, status = 200) => ({ ok: status >= 200 && status < 300, status, json: async () => payload });
const scope = () => ({ uid: 'alice', assertCurrent: jest.fn(), getIdToken: async () => 'synthetic-test-token' });

describe('dedicated raw backup repository', () => {
    it('reads every raw field and the explicit cursor without date/UI filtering', async () => {
        const fetchImpl = jest.fn().mockResolvedValue(response({
            documents: [{ name: `${root}/sesiones_entrenamiento/s2`, fields: {
                fecha: { timestampValue: '2026-11-20T00:00:00.123456Z' }, future: { integerValue: '9223372036854775807' },
            } }], nextPageToken: 'not EOF despite a short page',
        }));
        const trackRead = jest.fn();
        const repository = createBackupRepository({ projectId: 'test', fetchImpl, pageSize: 100, trackRead });
        const result = await repository.listPage(scope(), 'sesiones_entrenamiento', { pageToken: 'prior/cursor' });
        const [url, options] = fetchImpl.mock.calls[0];
        const parsed = new URL(url);
        expect(parsed.pathname).toBe(`/v1/${root}/sesiones_entrenamiento`);
        expect(Object.fromEntries(parsed.searchParams)).toEqual({ pageSize: '100', orderBy: '__name__ asc', pageToken: 'prior/cursor' });
        expect(options).toMatchObject({ cache: 'no-store', credentials: 'omit', redirect: 'error' });
        expect(result).toEqual({ records: [{ id: 's2', fields: {
            fecha: { timestampValue: '2026-11-20T00:00:00.123456Z' }, future: { integerValue: '9223372036854775807' },
        } }], nextPageToken: 'not EOF despite a short page', eof: false });
        expect(trackRead).toHaveBeenCalledWith(1, 'backup.sesiones_entrenamiento.page');
    });

    it('retains a cursor on an empty page and distinguishes an exhausted empty collection', async () => {
        const fetchImpl = jest.fn().mockResolvedValueOnce(response({ nextPageToken: 'next' })).mockResolvedValueOnce(response({}));
        const repository = createBackupRepository({ projectId: 'test', fetchImpl });
        expect(await repository.listPage(scope(), 'routines')).toEqual({ records: [], eof: false, nextPageToken: 'next' });
        expect(await repository.listPage(scope(), 'routines', { pageToken: 'next' })).toEqual({ records: [], eof: true, nextPageToken: null });
    });

    it('preserves missing preferences as distinct from a stored default', async () => {
        const fetchImpl = jest.fn().mockResolvedValueOnce(response({}, 404)).mockResolvedValueOnce(response({
            name: `${root}/app_data/user_preferences`, fields: { weeklyTargetSessions: { integerValue: '3' } },
        }));
        const repository = createBackupRepository({ projectId: 'test', fetchImpl });
        expect(await repository.readPreferences(scope())).toEqual({ exists: false, record: null });
        expect(await repository.readPreferences(scope())).toEqual({ exists: true, record: {
            id: 'user_preferences', fields: { weeklyTargetSessions: { integerValue: '3' } },
        } });
    });

    it('aborts account-change races before token use, request and result application', async () => {
        const fetchImpl = jest.fn().mockResolvedValue(response({}));
        const repository = createBackupRepository({ projectId: 'test', fetchImpl });
        for (const failAt of [1, 2, 3, 4]) {
            const owner = scope();
            let checks = 0;
            owner.assertCurrent.mockImplementation(() => { if (++checks === failAt) throw new Error('Account changed'); });
            await expect(repository.listPage(owner, 'routines')).rejects.toThrow('Account changed');
        }
        expect(fetchImpl).toHaveBeenCalledTimes(2);
    });

    it('does not read or accept foreign accounts, extra collections or a different preference ID', async () => {
        const fetchImpl = jest.fn().mockResolvedValueOnce(response({ documents: [{ name: `${root.replace('/alice', '/bob')}/routines/r1` }] }))
            .mockResolvedValueOnce(response({ name: `${root}/app_data/another-document` }));
        const repository = createBackupRepository({ projectId: 'test', fetchImpl });
        await expect(repository.listPage(scope(), 'auth')).rejects.toThrow('Unsupported');
        await expect(repository.listPage({ ...scope(), uid: '../bob' }, 'routines')).rejects.toThrow('owner');
        expect(fetchImpl).not.toHaveBeenCalled();
        await expect(repository.listPage(scope(), 'routines')).rejects.toThrow('outside the captured owner');
        await expect(repository.readPreferences(scope())).rejects.toThrow('preference document');
    });

    it('fails on cancellation, permission errors and malformed pages rather than claiming EOF', async () => {
        const fetchImpl = jest.fn().mockResolvedValueOnce(response({}, 403))
            .mockResolvedValueOnce(response({ documents: {} })).mockResolvedValueOnce(response({ nextPageToken: 2 }));
        const repository = createBackupRepository({ projectId: 'test', fetchImpl });
        const controller = new AbortController();
        controller.abort();
        await expect(repository.listPage(scope(), 'routines', { signal: controller.signal })).rejects.toThrow();
        expect(fetchImpl).not.toHaveBeenCalled();
        await expect(repository.listPage(scope(), 'routines')).rejects.toThrow('HTTP 403');
        await expect(repository.listPage(scope(), 'routines')).rejects.toThrow('documents');
        await expect(repository.listPage(scope(), 'routines')).rejects.toThrow('cursor');
    });
});
