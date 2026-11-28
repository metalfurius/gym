import fs from 'node:fs';
import { Blob as NodeBlob } from 'node:buffer';
import { fileURLToPath } from 'node:url';
import { afterEach, beforeEach, describe, expect, it, jest } from '@jest/globals';
import { initBackupExport, downloadBackupJson } from '../../js/modules/backup-export-ui.js';
import { setLanguage } from '../../js/i18n.js';

const indexHtml = fs.readFileSync(fileURLToPath(new URL('../../index.html', import.meta.url)), 'utf8');
const componentHtml = new DOMParser().parseFromString(indexHtml, 'text/html').getElementById('backup-export-section').outerHTML;
const css = ['buttons.css', 'backup-export.css'].map(file => fs.readFileSync(fileURLToPath(new URL(`../../css/components/${file}`, import.meta.url)), 'utf8')).join('\n');
const originalBlob = globalThis.Blob;
const originalCreateUrl = URL.createObjectURL;
const originalRevokeUrl = URL.revokeObjectURL;
const instances = [];
const deferred = () => {
    let resolve;
    let reject;
    const promise = new Promise((done, fail) => { resolve = done; reject = fail; });
    return { promise, resolve, reject };
};

function backup({ source = 'cloud', complete = source === 'cloud', preferenceExists = true, noLocal = false } = {}) {
    const record = { id: 's1', fields: { load: { doubleValue: '62.512345678901' }, timestamp: { timestampValue: '2026-11-18T10:00:00.123456789Z' } } };
    const collection = records => ({ records, count: records.length, source, complete,
        dataAsOf: noLocal ? null : '2026-11-18T10:00:00.000Z' });
    return {
        format: 'gym-workout-history-backup', schemaVersion: 1, source, complete,
        owner: { uid: 'alice' }, exportedAt: '2026-11-20T12:00:00.000Z',
        excludedPendingMutations: { count: 2, dataIncluded: false },
        collections: {
            sesiones_entrenamiento: collection(noLocal ? [] : [record]), routines: collection([]),
            user_preferences: { ...collection(preferenceExists === true && !noLocal ? [{ id: 'user_preferences', fields: {} }] : []),
                exists: noLocal ? null : preferenceExists },
        },
    };
}

function setup({ language = 'es', online = true, authenticated = true } = {}) {
    document.body.innerHTML = componentHtml;
    const style = document.createElement('style'); style.textContent = css; document.head.appendChild(style);
    Object.defineProperty(navigator, 'onLine', { configurable: true, value: online });
    setLanguage(language, { persist: false, apply: true });
    let context = authenticated ? { uid: 'alice', generation: 1 } : null;
    const callbacks = new Set();
    const unsubscribe = jest.fn();
    const cloud = backup();
    const local = backup({ source: 'local-only' });
    const service = { exportCloud: jest.fn(async () => cloud), exportLocal: jest.fn(async () => local) };
    const download = jest.fn();
    const ui = initBackupExport({ service, getOwnerContext: () => context, downloadFile: download,
        subscribeAuth: callback => {
            callbacks.add(callback);
            return () => { callbacks.delete(callback); unsubscribe(); };
        } });
    instances.push(ui);
    const element = id => document.getElementById(`backup-${id}`);
    return { ui, service, download, cloud, local, element, unsubscribe,
        changeOwner(uid, generation, notify = true) {
            context = uid ? { uid, generation } : null;
            if (notify) for (const callback of callbacks) callback();
        },
    };
}

beforeEach(() => { document.head.innerHTML = ''; });
afterEach(() => {
    instances.splice(0).forEach(instance => instance?.destroy());
    jest.restoreAllMocks(); jest.useRealTimers();
    globalThis.Blob = originalBlob;
    if (originalCreateUrl === undefined) delete URL.createObjectURL; else URL.createObjectURL = originalCreateUrl;
    if (originalRevokeUrl === undefined) delete URL.revokeObjectURL; else URL.revokeObjectURL = originalRevokeUrl;
});

describe('injected backup export UI', () => {
    it.each(['es', 'en'])('presents an explicit %s summary before any download and retains keyboard focus', async language => {
        const f = setup({ language });
        expect(f.element('export-section').hidden).toBe(false);
        expect(f.element('status').getAttribute('role')).toBe('status');
        expect(f.element('status').getAttribute('aria-live')).toBe('polite');
        expect(getComputedStyle(f.element('cancel')).display).toBe('none');
        expect(getComputedStyle(f.element('download')).display).toBe('none');
        await f.ui.prepare();
        expect(f.download).not.toHaveBeenCalled();
        expect(f.element('status').textContent).toContain(language === 'es' ? 'Copia completa observada' : 'Complete observed copy');
        expect(f.element('summary').textContent).toContain(language === 'es' ? 'Entrenamientos: 1' : 'Workouts: 1');
        expect(f.element('summary').textContent).toContain(language === 'es' ? '2 cambios pendientes conocidos en esta sesión' : '2 pending changes known in this session');
        expect(f.element('summary').textContent).toContain('2026');
        expect(document.activeElement).toBe(f.element('status'));
        expect(f.element('export-section').getAttribute('aria-busy')).toBe('false');
        f.element('download').focus(); f.element('download').click();
        expect(f.download).toHaveBeenCalledWith(f.cloud);
    });

    it('keeps controls unavailable without an account and does not invoke either service', async () => {
        const f = setup({ authenticated: false });
        expect(f.element('prepare').disabled).toBe(true);
        expect(f.element('status').textContent).toContain('Inicia sesión');
        await f.ui.prepare();
        expect(f.service.exportCloud).not.toHaveBeenCalled(); expect(f.service.exportLocal).not.toHaveBeenCalled();
    });

    it.each(['es', 'en'])('labels a single known pending change honestly in %s', async language => {
        const f = setup({ language }); f.cloud.excludedPendingMutations.count = 1;
        await f.ui.prepare();
        expect(f.element('summary').textContent).toContain(language === 'es' ? '1 cambio pendiente conocido' : '1 pending change known');
        expect(f.element('summary').textContent).toContain(language === 'es' ? 'otras ventanas' : 'other windows');
    });

    it('retains translated per-page progress when language changes during an active export', async () => {
        const f = setup(); const gate = deferred(); let progress;
        f.service.exportCloud.mockImplementation(({ onProgress }) => { progress = onProgress; onProgress({ collection: 'sesiones_entrenamiento', count: 101, pass: 2 }); return gate.promise; });
        const preparing = f.ui.prepare();
        expect(f.element('prepare').disabled).toBe(true); expect(f.element('source').disabled).toBe(true);
        expect(f.element('cancel').hidden).toBe(false);
        expect(f.element('status').textContent).toContain('Entrenamientos: 101');
        setLanguage('en', { persist: false, apply: true });
        expect(f.element('status').textContent).toBe('Reading Workouts: 101 records (verification 2).');
        progress({ collection: 'routines', count: 203, pass: 2 });
        expect(f.element('status').textContent).toBe('Reading Routines: 203 records (verification 2).');
        gate.resolve(f.cloud); await preparing;
        expect(f.element('prepare').textContent).toBe('Prepare backup');
    });

    it.each(['button', 'Escape'])('cancels through %s, restores focus and ignores late progress/results', async method => {
        const f = setup(); const gate = deferred(); let signal; let progress;
        f.service.exportCloud.mockImplementation(options => { signal = options.signal; progress = options.onProgress; return gate.promise; });
        const preparing = f.ui.prepare();
        expect(document.activeElement).toBe(f.element('cancel'));
        if (method === 'button') f.element('cancel').click();
        else f.element('cancel').dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true, cancelable: true }));
        expect(signal.aborted).toBe(true);
        expect(document.activeElement).toBe(f.element('prepare'));
        expect(f.element('status').textContent).toContain('cancelada');
        progress({ collection: 'routines', count: 999, pass: 3 }); gate.resolve(f.cloud); await preparing;
        expect(f.element('status').textContent).toContain('cancelada');
        expect(f.element('download').hidden).toBe(true); expect(f.download).not.toHaveBeenCalled();
    });

    it.each(['es', 'en'])('shows service errors in %s and focuses an enabled retry action', async language => {
        const f = setup({ language });
        f.service.exportCloud.mockRejectedValueOnce(new Error('page unavailable'));
        await f.ui.prepare();
        expect(f.element('status').textContent).toContain(language === 'es' ? 'No se pudo preparar' : 'Could not prepare');
        expect(f.element('status').textContent).toContain('page unavailable');
        expect(f.element('prepare').disabled).toBe(false); expect(document.activeElement).toBe(f.element('prepare'));
        expect(f.element('summary').hidden).toBe(true); expect(f.element('download').hidden).toBe(true);
        await f.ui.prepare(); expect(f.element('download').hidden).toBe(false);
    });

    it('rejects A→B→A results and requires a newly prepared file for the new auth generation', async () => {
        const f = setup(); const gate = deferred(); let signal;
        f.service.exportCloud.mockImplementationOnce(options => { signal = options.signal; return gate.promise; });
        const preparing = f.ui.prepare();
        f.changeOwner('bob', 2); f.changeOwner('alice', 3);
        expect(signal.aborted).toBe(true);
        gate.resolve(f.cloud); await preparing;
        expect(f.element('download').hidden).toBe(true);
        await f.ui.prepare(); f.element('download').click(); expect(f.download).toHaveBeenCalledTimes(1);
    });

    it('checks generation again at download even if an auth notification was missed', async () => {
        const f = setup(); await f.ui.prepare(); f.element('download').focus();
        f.changeOwner('alice', 3, false); f.element('download').click();
        expect(f.download).not.toHaveBeenCalled(); expect(f.element('summary').hidden).toBe(true);
        expect(document.activeElement).toBe(f.element('prepare'));
    });

    it('moves focus away from a hidden prepared download after sign-out', async () => {
        const f = setup(); await f.ui.prepare(); f.element('download').focus(); f.changeOwner(null);
        expect(f.element('download').hidden).toBe(true); expect(f.element('prepare').disabled).toBe(true);
        expect(document.activeElement).toBe(f.element('status')); expect(f.element('status').textContent).toContain('Inicia sesión');
    });

    it.each(['es', 'en'])('keeps download failures visible in %s without claiming another preparation is needed', async language => {
        const f = setup({ language }); await f.ui.prepare();
        f.download.mockImplementation(() => { throw new Error('download blocked'); }); f.element('download').click();
        expect(f.element('status').textContent).toContain(language === 'es' ? 'No se pudo descargar' : 'Could not download');
        expect(document.activeElement).toBe(f.element('status')); expect(f.element('summary').hidden).toBe(false);
    });

    it('defaults offline export to local-only and shows its original observation date and missing preferences', async () => {
        const f = setup({ online: false, language: 'en' });
        f.service.exportLocal.mockResolvedValueOnce(backup({ source: 'local-only', preferenceExists: false }));
        expect(f.element('source').value).toBe('local-only');
        expect(f.element('source').querySelector('[value="cloud"]').disabled).toBe(true);
        await f.ui.prepare();
        expect(f.service.exportCloud).not.toHaveBeenCalled(); expect(f.service.exportLocal).toHaveBeenCalledTimes(1);
        expect(f.element('status').textContent).toContain('Incomplete local copy');
        expect(f.element('summary').textContent).toContain('Preferences: not saved');
        expect(f.element('summary').textContent).toContain('11/18/2026');
    });

    it('distinguishes no local observation from confirmed cloud emptiness', async () => {
        const f = setup({ online: false, language: 'en' });
        f.service.exportLocal.mockResolvedValueOnce(backup({ source: 'local-only', noLocal: true }));
        await f.ui.prepare();
        expect(f.element('status').textContent).toContain('No previous local copy');
        expect(f.element('summary').textContent).toContain('Preferences: availability unknown');
        expect(f.element('summary').textContent).toContain('Data observation date unknown');
    });

    it('cancels cloud reading on disconnection and offers a local-only retry', async () => {
        const f = setup(); const gate = deferred(); let signal;
        f.service.exportCloud.mockImplementationOnce(options => { signal = options.signal; return gate.promise; });
        const preparing = f.ui.prepare();
        Object.defineProperty(navigator, 'onLine', { configurable: true, value: false }); window.dispatchEvent(new Event('offline'));
        expect(signal.aborted).toBe(true); expect(f.element('source').value).toBe('local-only');
        gate.resolve(f.cloud); await preparing; expect(f.element('download').hidden).toBe(true);
        window.dispatchEvent(new Event('online'));
        expect(f.element('source').querySelector('[value="cloud"]').disabled).toBe(false);
        expect(f.element('source').value).toBe('local-only');
    });

    it('labels a changed cloud enumeration incomplete and shows local-copy persistence failure separately', async () => {
        const f = setup({ language: 'en' });
        f.service.exportCloud.mockResolvedValueOnce({ ...backup({ complete: false }), localCopySaved: false });
        await f.ui.prepare();
        expect(f.element('status').textContent).toContain('This copy is incomplete');
        expect(f.element('summary').textContent).toContain('A copy could not be kept on this device');
    });

    it.each([
        value => { value.owner.uid = 'bob'; },
        value => { value.collections.routines.count = 999; },
        value => { value.source = 'local-only'; },
    ])('rejects a service result with a foreign owner or inconsistent source/counts', async corrupt => {
        const f = setup(); const invalid = backup(); corrupt(invalid);
        f.service.exportCloud.mockResolvedValueOnce(invalid); await f.ui.prepare();
        expect(f.element('status').textContent).toContain('no coincide con la cuenta');
        expect(f.element('download').hidden).toBe(true); expect(f.download).not.toHaveBeenCalled();
    });

    it('pagehide and destroy invalidate prepared/in-flight results and remove subscriptions', async () => {
        const f = setup(); const gate = deferred(); let signal;
        f.service.exportCloud.mockImplementationOnce(options => { signal = options.signal; return gate.promise; });
        const preparing = f.ui.prepare(); window.dispatchEvent(new Event('pagehide')); expect(signal.aborted).toBe(true);
        gate.resolve(f.cloud); await preparing; expect(f.element('download').hidden).toBe(true);
        f.ui.destroy(); f.ui.destroy(); expect(f.unsubscribe).toHaveBeenCalledTimes(1);
        expect(f.element('export-section').hidden).toBe(true);
        f.element('prepare').click(); await f.ui.prepare(); expect(f.service.exportCloud).toHaveBeenCalledTimes(1);
    });
});

describe('JSON download payload', () => {
    it('creates a reopenable typed-value file, removes its temporary anchor and revokes only its own object URL', async () => {
        jest.useFakeTimers(); globalThis.Blob = NodeBlob;
        let blob; let filename;
        URL.createObjectURL = jest.fn(value => { blob = value; return 'blob:owned-backup'; });
        URL.revokeObjectURL = jest.fn();
        jest.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function () { filename = this.download; });
        localStorage.setItem('unrelated-auth-storage', 'secret-must-not-enter-file');
        const value = backup(); downloadBackupJson(value);
        expect(filename).toBe('gym-backup-cloud-2026-11-20.json'); expect(blob.type).toBe('application/json');
        const text = await blob.text(); const parsed = JSON.parse(text);
        expect(parsed).toEqual(value); expect(text.endsWith('\n')).toBe(true);
        expect(parsed.collections.sesiones_entrenamiento.records[0].fields).toEqual({ load: { doubleValue: '62.512345678901' }, timestamp: { timestampValue: '2026-11-18T10:00:00.123456789Z' } });
        expect(text).not.toContain('secret-must-not-enter-file'); expect(document.querySelector('a[download]')).toBeNull();
        expect(URL.revokeObjectURL).not.toHaveBeenCalled(); jest.advanceTimersByTime(1000);
        expect(URL.revokeObjectURL).toHaveBeenCalledWith('blob:owned-backup');
    });
});
