import fs from 'node:fs';
import { webcrypto } from 'node:crypto';
import { TextEncoder } from 'node:util';
import { afterAll, beforeAll, describe, expect, it, jest } from '@jest/globals';
import { fileURLToPath } from 'node:url';
import { createSavedWorkoutRestFixture } from '../fixtures/saved-workout-rest-fixture.js';
import { __firestoreState, __resetMockFirebase } from '../mocks/firebase-state.js';
import { getCurrentUser } from '../../js/utils/auth-state.js';
import { savedWorkoutSdkData } from '../fixtures/saved-workout-sdk-fixture.js';
import { offlineManager } from '../../js/utils/offline-manager.js';
import { localFirstCache } from '../../js/utils/local-first-cache.js';
import { setLanguage } from '../../js/i18n.js';

const html = fs.readFileSync(fileURLToPath(new URL('../../index.html', import.meta.url)), 'utf8');
const fixture = createSavedWorkoutRestFixture();
let rejectEditCommits = false;
const query = selector => document.querySelector(selector);
const edit = key => query(`[data-edit-${key}]`);
const field = (name, index = null) =>
    query(`[data-edit-field="${name}"]${index === null ? '' : `[data-exercise-index="${index}"]`}`);
const wait = async predicate => {
    const deadline = Date.now() + 5000;
    while (!predicate()) {
        if (Date.now() > deadline) throw new Error(`Editor app timed out: ${edit('status')?.textContent}`);
        await new Promise(resolve => setTimeout(resolve, 10));
    }
};
function syncSdk() {
    for (const raw of fixture.documents.values()) {
        const projected = savedWorkoutSdkData(raw);
        __firestoreState.documents.set(
            raw.name.split('/documents/')[1],
            Object.fromEntries(Object.keys(raw.fields).map(key => [key, projected[key]]))
        );
    }
}
const online = value => {
    Object.defineProperty(navigator, 'onLine', { configurable: true, value });
    window.dispatchEvent(new Event(value ? 'online' : 'offline'));
};
const submit = () =>
    query('#saved-workout-editor form').dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
const open = async pending => {
    query(pending ? '#saved-workout-pending button' : '#history-list button[data-action="edit-session"]').click();
    await wait(
        () =>
            query('#saved-workout-editor').open &&
            query('#saved-workout-editor form').getAttribute('aria-busy') === 'false'
    );
};

describe('saved editor integrated into the actual application', () => {
    beforeAll(async () => {
        __resetMockFirebase();
        document.open();
        document.write(html);
        document.close();
        globalThis.TextEncoder = TextEncoder;
        Object.defineProperty(crypto, 'subtle', { configurable: true, value: webcrypto.subtle });
        HTMLDialogElement.prototype.showModal = function () {
            this.setAttribute('open', '');
        };
        HTMLDialogElement.prototype.close = function () {
            this.removeAttribute('open');
        };
        window.alert = () => {};
        window.confirm = () => true;
        window.scrollTo = () => {};
        globalThis.Chart = window.Chart = class {
            destroy() {}
        };
        Object.defineProperty(navigator, 'serviceWorker', {
            configurable: true,
            value: { register: async () => ({ scope: '/' }) },
        });
        globalThis.fetch = jest.fn(async (url, options) => {
            if (!String(url).startsWith('https://firestore.googleapis.com/'))
            {return { ok: true, json: async () => ({ version: '2.8.5', revision: 'v2.8.5' }) };}
            if (rejectEditCommits && options.method === 'POST') {
                return { status: 403, ok: false, json: async () => ({ error: { code: 403, status: 'PERMISSION_DENIED' } }) };
            }
            const result = fixture.handle(url, options);
            if (result.status === 200 && options.method === 'POST') syncSdk();
            return { status: result.status, ok: result.status === 200, json: async () => result.body };
        });
        const stored = fixture.documents.get(fixture.session.name);
        for (const exercise of stored.fields.ejercicios.arrayValue.values) {
            const fields = exercise.mapValue.fields;
            fields.name = fields.nombreEjercicio; delete fields.nombreEjercicio;
            fields.type = fields.tipoEjercicio; delete fields.tipoEjercicio;
        }
        const neighbor = JSON.parse(JSON.stringify(stored));
        neighbor.name = stored.name.replace(/s1$/, 'valid-neighbor');
        neighbor.fields.nombreEntrenamiento = { stringValue: 'Untouched valid neighbor' };
        neighbor.fields.fecha = { timestampValue: '2026-11-19T10:00:00.123456789Z' };
        fixture.documents.set(neighbor.name, neighbor);
        stored.fields.ejercicios.arrayValue.values[0].mapValue.fields.sets.arrayValue.values.push({ nullValue: null });
        stored.fields.ejercicios.arrayValue.values.push({ nullValue: null });
        syncSdk();
        online(true);
        await import('../../js/app.js');
        document.dispatchEvent(new Event('DOMContentLoaded'));
        window.dispatchEvent(new Event('load'));
        query('#auth-email').value = 'edit-app@example.invalid';
        query('#auth-password').value = 'synthetic-password';
        query('#signup-email-btn').click();
        await wait(() => !query('#dashboard-view').classList.contains('hidden'));
        getCurrentUser().getIdToken = async () => 'synthetic-request-only';
        query('#nav-history').click();
        await wait(() => query('#history-list button[data-action="edit-session"]'));
    });
    afterAll(() => jest.restoreAllMocks());

    it('saves permitted values atomically from history and refreshes detail without changing counts, dates or raw variants', async () => {
        const before = fixture.session;
        expect(document.querySelectorAll('#history-list li[data-session-id]')).toHaveLength(2);
        expect(query('#history-list [data-session-id="valid-neighbor"]')).toBeTruthy();
        const count = query('#daily-hub-month-count').textContent;
        await open();
        field('label').value = 'App edited';
        field('weight', 0).value = '-2,5';
        field('reps', 0).value = '9';
        field('recordedDurationSeconds', 1).value = '180';
        submit();
        await wait(() => edit('status').textContent.includes('confirmados'));
        expect(fixture.writes.filter(write => write.writes.length === 4)).toHaveLength(1);
        expect(fixture.revision).toBe(1);
        expect(fixture.session.fields.unknown).toEqual(before.fields.unknown);
        expect(fixture.session.fields.ejercicios.arrayValue.values.at(-1)).toEqual({ nullValue: null });
        expect(fixture.session.fields.ejercicios.arrayValue.values[0].mapValue.fields.sets.arrayValue.values.at(-1)).toEqual({ nullValue: null });
        expect(query('#history-list [data-session-id="valid-neighbor"]')).toBeTruthy();
        expect(fixture.session.fields.fecha).toEqual(before.fields.fecha);
        expect(fixture.session.fields.routineId).toEqual(before.fields.routineId);
        expect(fixture.session.fields.ejercicios.arrayValue.values[0].mapValue.fields.objetivoDuracion).toEqual(
            before.fields.ejercicios.arrayValue.values[0].mapValue.fields.objetivoDuracion
        );
        expect(
            fixture.session.fields.ejercicios.arrayValue.values[0].mapValue.fields.sets.arrayValue.values[0].mapValue
                .fields.weight.doubleValue
        ).toBe('-2.5');
        edit('close').click();
        expect(document.activeElement.dataset.action).toBe('edit-session');
        expect(query('#history-list .session-name').textContent).toBe('App edited');
        expect(query('#daily-hub-month-count').textContent).toBe(count);
        query('#history-list button[data-action="view-session"]').click();
        await wait(() => query('#session-detail-modal').style.display === 'block');
        expect(query('#session-detail-title').textContent).toBe('App edited');
        expect(query('#session-detail-exercises').textContent).toContain('180');
        expect(query('#session-detail-exercises .sets-list li').textContent).toContain('-2.5');
        expect(fixture.session.fields.ejercicios.arrayValue.values[0].mapValue.fields).not.toHaveProperty('tipoEjercicio');
        expect(fixture.session.fields.ejercicios.arrayValue.values[0].mapValue.fields).not.toHaveProperty('nombreEjercicio');
        query('#session-detail-modal .modal-close').click();
    });
    it('repairs an evicted durable Hub snapshot after a certified edit rejection while retaining the exact edit for replay', async () => {
        const revision = fixture.revision;
        const original = fixture.session;
        rejectEditCommits = true;
        await open(); field('label').value = 'Retained rejected edit'; submit();
        await wait(() => edit('status').textContent.includes('pendiente de sincronizar'));
        edit('close').click();
        const entry = offlineManager.pendingOperations.find(item => item.descriptor?.type === 'session.edit');
        expect(entry).toBeDefined();
        const originalPayload = JSON.stringify(entry.descriptor.payload);
        expect((await offlineManager.outbox.read()).acknowledged.has(entry.id)).toBe(false);
        expect(fixture.revision).toBe(revision);
        expect(fixture.session).toEqual(original);
        const key = 'daily-hub:' + fixture.uid + ':weekly';
        const deadline = Date.now() + 5000;
        while (!(await localFirstCache.getPersistedEntries(key)).some(row => row.key === key)) {
            if (Date.now() > deadline) throw new Error('Idle edit repair did not restore the durable Hub snapshot');
            await new Promise(resolve => setTimeout(resolve, 10));
        }
        expect((await localFirstCache.invalidationRows()).filter(row => row.value?.pending)).toHaveLength(0);
        expect(query('#daily-hub-data-status').textContent).toBe('Edición pendiente');
        rejectEditCommits = false;
        await offlineManager.processPendingOperations();
        await wait(() => !offlineManager.pendingOperations.some(item => item.id === entry.id));
        expect(fixture.revision).toBe(revision + 1);
        expect(fixture.session.fields.nombreEntrenamiento.stringValue).toBe('Retained rejected edit');
        expect(JSON.stringify(entry.descriptor.payload)).toBe(originalPayload);
        expect((await offlineManager.outbox.read()).acknowledgements.get(entry.id)).toBe('accepted');
    });
    it('shows an owned durable offline overlay and exposes a deleted draft independently of persisted history', async () => {
        setLanguage('en', { persist: false, apply: true });
        online(false);
        const posts = fixture.writes.length;
        await open();
        field('label').value = 'Local pending';
        field('notes').value = 'Deletion draft';
        submit();
        await wait(() => edit('status').textContent.includes('waiting to sync'));
        edit('close').click();
        expect(fixture.writes).toHaveLength(posts);
        expect(query('#history-list .session-name').textContent).toBe('Local pending');
        expect(query('#saved-workout-pending').hidden).toBe(false);
        expect(query('#daily-hub-data-status').textContent).toBe('Edit pending');
        fixture.remote({ remove: true });
        __firestoreState.documents.delete(`users/${fixture.uid}/sesiones_entrenamiento/s1`);
        syncSdk();
        online(true);
        await offlineManager.processPendingOperations();
        await wait(() => offlineManager.pendingOperations.some(entry => entry.status === 'conflict'));
        expect(query('#saved-workout-pending').hidden).toBe(false);
        await open(true);
        edit('review').click();
        await wait(() => edit('status').textContent.includes('will not be recreated'));
        expect(edit('save').disabled).toBe(true);
        edit('copy').click();
        expect(edit('draft').value).toContain('Deletion draft');
        expect(fixture.session).toBeNull();
        edit('close').click();
        query('#logout-btn').click();
        await wait(() => !getCurrentUser());
        expect(query('#saved-workout-editor').open).toBe(false);
        expect(query('#saved-workout-pending').hidden).toBe(true);
        expect(edit('draft').value).toBe('');
    });
});
