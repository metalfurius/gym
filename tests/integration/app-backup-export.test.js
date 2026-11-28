import fs from 'node:fs';
import { webcrypto } from 'node:crypto';
import { Blob } from 'node:buffer';
import { TextEncoder } from 'node:util';
import { fileURLToPath } from 'node:url';
import { afterAll, beforeAll, describe, expect, it, jest } from '@jest/globals';
import { __resetMockFirebase } from '../mocks/firebase-state.js';
import { backupFixtureDocuments } from '../fixtures/backup-rest-fixture.js';
import { getCurrentUser } from '../../js/utils/auth-state.js';
import { offlineManager } from '../../js/utils/offline-manager.js';
import { setLanguage } from '../../js/i18n.js';

const html = fs.readFileSync(fileURLToPath(new URL('../../index.html', import.meta.url)), 'utf8');
const requests = [];
const blobs = [];
let phase = 'normal';
const waitUntil = async predicate => {
    const end = Date.now() + 5_000;
    while (!predicate()) {
        if (Date.now() > end) throw new Error(`Backup app timed out: ${document.querySelector('#backup-status')?.textContent}`);
        await new Promise(resolve => setTimeout(resolve, 10));
    }
};
const click = id => document.getElementById(id).click();
const online = value => {
    Object.defineProperty(navigator, 'onLine', { configurable: true, value });
    window.dispatchEvent(new Event(value ? 'online' : 'offline'));
};

describe('backup export wired into the actual app', () => {
    beforeAll(async () => {
        __resetMockFirebase(); localStorage.clear(); sessionStorage.clear();
        document.open(); document.write(html); document.close();
        globalThis.TextEncoder = TextEncoder; globalThis.Blob = Blob;
        Object.defineProperty(globalThis.crypto, 'subtle', { configurable: true, value: webcrypto.subtle });
        URL.createObjectURL = jest.fn(blob => { blobs.push(blob); return `blob:fixture-${blobs.length}`; });
        URL.revokeObjectURL = jest.fn();
        jest.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});
        window.confirm = () => true; window.alert = () => {}; window.scrollTo = () => {};
        globalThis.Chart = window.Chart = class { destroy() {} };
        Object.defineProperty(navigator, 'serviceWorker', { configurable: true, value: { register: async () => ({ scope: '/' }) } });
        online(true);
        globalThis.fetch = jest.fn(async (url, options) => {
            if (!String(url).startsWith('https://firestore.googleapis.com/')) return { ok: true, json: async () => ({ version: '2.8.5', revision: 'v2.8.5' }) };
            requests.push({ url, options });
            const parsed = new URL(url); const parts = parsed.pathname.split('/');
            const uid = parts[parts.indexOf('users') + 1];
            if (phase === 'failure') return { status: 503, ok: false };
            if (parts.at(-1) === 'user_preferences') return { status: 404, ok: false };
            const collection = parts.at(-1);
            const all = backupFixtureDocuments(uid, collection, collection === 'routines' ? 103 : 205)
                .map(document => ({ ...document, name: document.name.replace('projects/backup-fixture/', `projects/${parts[parts.indexOf('projects') + 1]}/`) }));
            const offset = Number(parsed.searchParams.get('pageToken') || 0);
            const end = offset + Number(parsed.searchParams.get('pageSize'));
            return { status: 200, ok: true, json: async () => ({ documents: all.slice(offset, end),
                ...(end < all.length ? { nextPageToken: String(end) } : {}) }) };
        });
        await import('../../js/app.js'); document.dispatchEvent(new Event('DOMContentLoaded'));
        window.dispatchEvent(new Event('load'));
        await waitUntil(() => !document.querySelector('#backup-export-section').hidden);
        document.querySelector('#auth-email').value = 'backup-fixture@example.invalid';
        document.querySelector('#auth-password').value = 'fixture-password'; click('signup-email-btn');
        await waitUntil(() => !document.querySelector('#dashboard-view').classList.contains('hidden'));
        getCurrentUser().getIdToken = async () => 'fixture-request-only';
        click('settings-btn');
    });
    afterAll(() => { jest.restoreAllMocks(); });

    it('downloads a complete raw two-pass file, offers dated offline data, reports errors and clears on logout', async () => {
        const ownPendingId = offlineManager.queueOperation(null, 'Synthetic own pending observation', {
            descriptor: { type: 'backup.fixture-pending', payload: { userId: getCurrentUser().uid, privatePending: 'excluded' } },
        });
        offlineManager.queueOperation(null, 'Synthetic prior foreign pending observation', {
            descriptor: { type: 'backup.fixture-pending', payload: { userId: 'foreign-owner', privatePending: 'foreign' } },
        });
        await offlineManager.persistQueue();
        click('backup-prepare');
        await waitUntil(() => !document.querySelector('#backup-download').hidden);
        expect(document.activeElement.id).toBe('backup-status');
        expect(requests).toHaveLength(12);
        click('backup-download');
        const cloud = JSON.parse(await blobs[0].text());
        expect(cloud).toMatchObject({ source: 'cloud', complete: true, excludedPendingMutations: { count: 1, dataIncluded: false } });
        expect(cloud.collections.sesiones_entrenamiento.count).toBe(205);
        expect(cloud.collections.routines.count).toBe(103);
        expect(cloud.collections.user_preferences).toMatchObject({ exists: false, count: 0 });
        expect(cloud.collections.sesiones_entrenamiento.records.at(-1).fields.negativeInfinity).toEqual({ doubleValue: '-Infinity' });
        expect(JSON.stringify(cloud)).not.toMatch(/fixture-request-only|privatePending|foreign-owner|refreshToken/);
        setLanguage('en', { persist: false, apply: true });
        expect(document.querySelector('#backup-status').textContent).toContain('Complete observed');
        online(false); click('backup-prepare');
        await waitUntil(() => !document.querySelector('#backup-download').hidden);
        expect(document.querySelector('#backup-status').textContent).toContain('Incomplete local');
        expect(requests).toHaveLength(12);
        click('backup-download');
        const local = JSON.parse(await blobs[1].text());
        expect(local).toMatchObject({ source: 'local-only', complete: false });
        expect(local.collections.routines.dataAsOf).toBe(cloud.exportedAt);
        await offlineManager.acknowledgeOperation(ownPendingId);
        online(true); phase = 'failure';
        document.querySelector('#backup-source').value = 'cloud';
        document.querySelector('#backup-source').dispatchEvent(new Event('change'));
        click('backup-prepare');
        await waitUntil(() => document.querySelector('#backup-status').textContent.includes('503'));
        expect(document.activeElement.id).toBe('backup-prepare');
        expect(document.querySelector('#backup-download').hidden).toBe(true);
        await import('../mocks/firebase-auth.js').then(module => module.signOut());
        expect(document.querySelector('#backup-summary').hidden).toBe(true);
        expect(document.querySelector('#backup-prepare').disabled).toBe(true);
    });
});
