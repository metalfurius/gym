import { webcrypto } from 'node:crypto';
import { TextEncoder } from 'node:util';
import { beforeAll, describe, expect, it, jest } from '@jest/globals';
import { createSavedWorkoutRestFixture } from '../fixtures/saved-workout-rest-fixture.js';
import { createSavedWorkoutRepository } from '../../js/utils/saved-workout-repository.js';
import { createEditPayload } from '../../js/utils/saved-workout-wire.js';

beforeAll(() => {
    globalThis.TextEncoder = TextEncoder;
    Object.defineProperty(crypto, 'subtle', { configurable: true, value: webcrypto.subtle });
});
const scope = { uid: 'mock-user-1', assertCurrent: () => {}, getIdToken: async () => 'synthetic-request-only' };
describe('saved-workout REST transport', () => {
    it('snapshots the immutable wire before awaits even if a caller changes its original object', async () => {
        const fixture = createSavedWorkoutRestFixture();
        let external = null;
        const repo = createSavedWorkoutRepository({
            projectId: 'gymm-178fb',
            fetchImpl: async (url, options) => {
                if (external && options.method === 'GET') external.changes[0].value = 'Caller changed after dispatch';
                const result = fixture.handle(url, options);
                return { ok: result.status === 200, status: result.status, json: async () => result.body };
            },
        });
        external = createEditPayload(await repo.read(scope, 's1'), {
            userId: scope.uid,
            sessionId: 's1',
            operationId: 'edit-snapshot-original-operation',
            changes: [{ field: 'label', value: 'Original dispatched intent' }],
        });
        expect((await repo.commit(scope, external)).status).toBe('applied');
        expect(fixture.session.fields.nombreEntrenamiento.stringValue).toBe('Original dispatched intent');
        expect(external.changes[0].value).toBe('Caller changed after dispatch');
    });
    it('bounds counter contention and does not retry a permanent permission denial', async () => {
        for (const status of [409, 403]) {
            const fixture = createSavedWorkoutRestFixture();
            let posts = 0;
            const repo = createSavedWorkoutRepository({
                projectId: 'gymm-178fb',
                fetchImpl: async (url, options) => {
                    if (options.method === 'POST') {
                        posts++;
                        return {
                            ok: false,
                            status,
                            json: async () => ({ error: { status: status === 409 ? 'ABORTED' : 'PERMISSION_DENIED' } }),
                        };
                    }
                    const result = fixture.handle(url, options);
                    return { ok: result.status === 200, status: result.status, json: async () => result.body };
                },
            });
            const baseline = await repo.read(scope, 's1');
            const payload = createEditPayload(baseline, {
                userId: scope.uid,
                sessionId: 's1',
                operationId: 'edit-bounded-contention-operation',
                changes: [{ field: 'label', value: 'Retained' }],
            });
            if (status === 409) {
                await expect(repo.commit(scope, payload)).rejects.toMatchObject({ code: 'saved-edit/busy' });
            } else await expect(repo.commit(scope, payload)).rejects.toMatchObject({ status: 403 });
            expect(posts).toBe(status === 409 ? 4 : 1);
            expect(fixture.revision).toBe(0);
        }
    });
    it('rejects a malformed success acknowledgement, then recovers via the same immutable receipt', async () => {
        const fixture = createSavedWorkoutRestFixture();
        let lose = true;
        const repo = createSavedWorkoutRepository({
            projectId: 'gymm-178fb',
            fetchImpl: async (url, options) => {
                const result = fixture.handle(url, options);
                const body = options.method === 'POST' && lose ? {} : result.body;
                if (options.method === 'POST') lose = false;
                return { ok: result.status === 200, status: result.status, json: async () => body };
            },
        });
        const payload = createEditPayload(await repo.read(scope, 's1'), {
            userId: scope.uid,
            sessionId: 's1',
            operationId: 'edit-malformed-ack-operation',
            changes: [{ field: 'label', value: 'Once' }],
        });
        await expect(repo.commit(scope, payload)).rejects.toThrow('acknowledgement');
        expect(fixture.revision).toBe(1);
        expect((await repo.commit(scope, payload)).replayed).toBe(true);
        expect(fixture.revision).toBe(1);
    });
    it('sends one atomic CAS commit with exact negative-zero encoding, counter/head guards and immutable receipt', async () => {
        const fixture = createSavedWorkoutRestFixture();
        const requests = [];
        const repo = createSavedWorkoutRepository({
            projectId: 'gymm-178fb',
            fetchImpl: async (url, options) => {
                requests.push({ url, options });
                const result = fixture.handle(url, options);
                return { ok: result.status === 200, status: result.status, json: async () => result.body };
            },
        });
        const baseline = await repo.read(scope, 's1');
        expect(Object.is(baseline.fields.unknown.mapValue.fields.negativeZero.doubleValue, -0)).toBe(true);
        const payload = createEditPayload(baseline, {
            userId: scope.uid,
            sessionId: 's1',
            operationId: 'edit-wire-negative-zero-operation',
            changes: [{ field: 'label', value: 'Changed' }],
        });
        const result = await repo.commit(scope, JSON.parse(JSON.stringify(payload)));
        expect(result.status).toBe('applied');
        const commits = requests.filter(request => request.options.method === 'POST');
        expect(commits).toHaveLength(1);
        expect(commits[0].url).toMatch(/documents:commit$/);
        expect(commits[0].options.body).toContain('"doubleValue":"-0"');
        expect(commits[0].options.body).not.toMatch(/synthetic-request-only|Bearer|refreshToken/);
        const { writes } = JSON.parse(commits[0].options.body);
        expect(writes).toHaveLength(4);
        expect(writes[0].currentDocument).toEqual({ updateTime: baseline.updateTime });
        expect(writes[1].currentDocument.updateTime).toBeTruthy();
        expect(writes[2].currentDocument).toEqual({ exists: false });
        expect(writes[3].currentDocument).toEqual({ exists: false });
        expect(Object.keys(writes[1].update.fields).sort()).toEqual(['lastSessionId', 'revision']);
        expect(requests.some(request => /beginTransaction/.test(request.url))).toBe(false);
        for (const { options } of requests) {
            expect(options).toMatchObject({ cache: 'no-store', credentials: 'omit', redirect: 'error' });
        }
    });
    it('encodes literal document IDs once and fails on another document identity', async () => {
        const fetchImpl = jest.fn(async () => ({
            ok: true,
            status: 200,
            json: async () => ({ ...createSavedWorkoutRestFixture().session, name: 'foreign' }),
        }));
        const repo = createSavedWorkoutRepository({ projectId: 'gymm-178fb', fetchImpl });
        await expect(repo.read(scope, 'literal%2Fñ')).rejects.toThrow('different document');
        expect(fetchImpl.mock.calls[0][0]).toMatch(/literal%252F%C3%B1$/);
    });
    it('bounds a hung transport and honors cancellation before requesting a token', async () => {
        const fetchImpl = jest.fn(
            async (url, options) =>
                new Promise((resolve, reject) => {
                    options.signal.addEventListener('abort', () => reject(options.signal.reason), { once: true });
                })
        );
        const repo = createSavedWorkoutRepository({ projectId: 'gymm-178fb', fetchImpl, requestTimeoutMs: 5 });
        await expect(repo.read(scope, 's1')).rejects.toThrow('timed out');
        fetchImpl.mockClear();
        const stalledToken = jest.fn(() => new Promise(() => {}));
        await expect(repo.read({ ...scope, getIdToken: stalledToken }, 's1')).rejects.toThrow('timed out');
        expect(fetchImpl).not.toHaveBeenCalled();
        const cancelled = new AbortController();
        cancelled.abort(new Error('cancelled read'));
        const getIdToken = jest.fn();
        await expect(repo.read({ ...scope, getIdToken }, 's1', { signal: cancelled.signal })).rejects.toThrow(
            'cancelled read'
        );
        expect(getIdToken).not.toHaveBeenCalled();
    });
});
