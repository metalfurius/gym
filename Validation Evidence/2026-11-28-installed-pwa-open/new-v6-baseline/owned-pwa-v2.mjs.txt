import fs from 'node:fs/promises';
import path from 'node:path';
import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';

export const profile = "C:/tmp/gym-pwa-retained-v6-920e146d-ec37-4fe5-a821-636239236594";
export const manifestId = 'https://codeoverdose.es/gym/index.html';
const storageObserver = await fs.readFile(new URL('./storage-observer.js', import.meta.url), 'utf8');
export const uid = 'pYgi8HRcyGTKYbugkGKI60YN6Zw1';
export const fieldNames = ["user-weight","session-execution-mode","session-load-type","weight-0-0","reps-0-0","weight-0-1","reps-0-1","weight-0-2","reps-0-2","notes-0"];
export const log = stage => console.log(JSON.stringify({ stage, at: new Date().toISOString() }));

export async function withOwnedPwa(output, action, { initialOffline = true, install = false, configureStandalone = false } = {}) {
    await fs.access(output).then(() => { throw Error('Output already exists; preserve it'); }, error => {
        if (error.code !== 'ENOENT') throw error;
    });
    if (install) await fs.mkdir(profile);
    const resolved = await fs.realpath(profile);
    assert.equal(resolved.toLowerCase(), path.resolve(profile).toLowerCase());
    const record = { startedAt: new Date().toISOString(), profile, existingInstalledProfile: !install, installedInThisRun: install,
        reinstalled: false, storageCleared: false, oldDeniedProfileTouched: false, cleanupErrors: [],
        transportIsolation: initialOffline ? 'Owned cold Chrome: DNS denied, direct connection, QUIC disabled, plus page offline; reconnect requires closing and reopening online' : 'Normal online browser' };
    const child = spawn('C:/Program Files/Google/Chrome/Application/chrome.exe', [
        '--remote-debugging-pipe', '--no-first-run', '--no-default-browser-check', '--disable-extensions',
        '--no-startup-window', '--window-position=-32000,-32000', '--window-size=1000,800',
        ...(initialOffline ? ['--host-resolver-rules=MAP * ~NOTFOUND', '--no-proxy-server', '--disable-quic'] : []),
        '--user-data-dir=' + profile,
    ], { windowsHide: true, stdio: ['ignore', 'ignore', 'pipe', 'pipe', 'pipe'] });
    const closed = new Promise(resolve => child.once('exit', (code, signal) => { record.processExit = { at: new Date().toISOString(), code, signal }; resolve(code); }));
    child.stderr.resume();
    const pending = new Map(), pages = new Map();
    let nextId = 0, buffer = '', offline = initialOffline;
    const call = (method, params = {}, sessionId) => new Promise((resolve, reject) => {
        const id = ++nextId;
        const timer = setTimeout(() => { pending.delete(id); reject(Error(method + ' timeout')); }, 20000);
        pending.set(id, { resolve, reject, timer });
        child.stdio[3].write(JSON.stringify({ id, method, params, ...(sessionId ? { sessionId } : {}) }) + '\0');
    });
    child.on('error', error => {
        for (const item of pending.values()) { clearTimeout(item.timer); item.reject(error); }
        pending.clear();
    });
    const network = (sid, value) => call('Network.emulateNetworkConditions', {
        offline: value, latency: 0, downloadThroughput: value ? 0 : -1, uploadThroughput: value ? 0 : -1,
    }, sid);
    child.stdio[4].on('data', bytes => {
        buffer += bytes.toString('utf8');
        let boundary;
        while ((boundary = buffer.indexOf('\0')) >= 0) {
            const raw = buffer.slice(0, boundary); buffer = buffer.slice(boundary + 1);
            if (!raw) continue;
            const event = JSON.parse(raw), item = pending.get(event.id);
            if (item) {
                clearTimeout(item.timer); pending.delete(event.id);
                event.error ? item.reject(Error(event.error.message)) : item.resolve(event.result);
            } else if (event.method === 'Runtime.bindingCalled' && event.params.name === '__gymPwaObserve') {
                try {
                    const value = JSON.parse(event.params.payload);
                    if (['observer-installed', 'draft-storage-mutation'].includes(value.kind)) (record.storageEvents ??= []).push(value);
                } catch { record.invalidStorageObservation = true; }
            } else if (event.method === 'Network.responseReceived') {
                const response = event.params.response;
                try {
                    const url = new URL(response.url);
                    if (['https://codeoverdose.es', 'https://www.gstatic.com', 'https://identitytoolkit.googleapis.com', 'https://securetoken.googleapis.com', 'https://firestore.googleapis.com'].includes(url.origin)) {
                        const clearHeader = Object.entries(response.headers || {}).find(([key]) => key.toLowerCase() === 'clear-site-data');
                        (record.responses ??= []).push({ at: new Date().toISOString(), url: url.origin + url.pathname,
                            status: response.status, fromServiceWorker: response.fromServiceWorker === true,
                            fromDiskCache: response.fromDiskCache === true, whileOffline: offline,
                            clearSiteData: clearHeader ? String(clearHeader[1]) : null });
                    }
                } catch {}
            } else if (event.method === 'ServiceWorker.workerVersionUpdated') {
                for (const version of event.params.versions || []) (record.workerVersions ??= []).push({
                    at: new Date().toISOString(), id: version.versionId, status: version.status,
                    runningStatus: version.runningStatus, scriptURL: version.scriptURL?.split('?')[0], registrationId: version.registrationId });
            } else if (event.method === 'Target.attachedToTarget') {
                const { targetInfo, sessionId } = event.params;
                const ready = (async () => {
                    await call('Network.enable', {}, sessionId);
                    await network(sessionId, offline);
                    await call('Runtime.enable', {}, sessionId);
                    await call('Page.enable', {}, sessionId);
                    await call('Runtime.addBinding', { name: '__gymPwaObserve' }, sessionId);
                    await call('Page.addScriptToEvaluateOnNewDocument', { source: storageObserver, runImmediately: true }, sessionId);
                    await call('ServiceWorker.enable', {}, sessionId);
                    await call('Runtime.runIfWaitingForDebugger', {}, sessionId);
                    return sessionId;
                })();
                pages.set(targetInfo.targetId, ready); ready.catch(() => {});
                (record.targets ??= []).push({ id: targetInfo.targetId, type: targetInfo.type, url: targetInfo.url });
            }
        }
    });
    let sid;
    const evaluate = async expression => {
        const result = await call('Runtime.evaluate', { expression, awaitPromise: true, returnByValue: true }, sid);
        if (result.exceptionDetails) throw Error('Owned application evaluation failed');
        return result.result.value;
    };
    const wait = async (expression, predicate, label, timeout = 90000) => {
        const end = Date.now() + timeout;
        while (Date.now() < end) {
            try { const value = await evaluate(expression); if (predicate(value)) return value; }
            catch (error) {
                if (!/Execution context was destroyed|Cannot find context|Inspected target navigated/i.test(error.message)) throw error;
                (record.transientContextErrors ??= []).push(error.message);
            }
            await new Promise(resolve => setTimeout(resolve, 150));
        }
        throw Error('PWA_TIMEOUT:' + label);
    };
    const snapshotExpression = `(async()=>{if(location.origin!=='https://codeoverdose.es'||!location.pathname.startsWith('/gym/'))return {loading:true};const registration=await navigator.serviceWorker.getRegistration();return {url:location.href,online:navigator.onLine,standalone:matchMedia('(display-mode: standalone)').matches,revision:document.querySelector('meta[name="gym-release-revision"]')?.content||null,footer:document.getElementById('app-version-info')?.textContent||null,ready:document.readyState,controller:navigator.serviceWorker.controller?.scriptURL||null,controllerIsActive:!!registration&&navigator.serviceWorker.controller===registration.active,activeState:registration?.active?.state||null,installing:!!registration?.installing,waiting:!!registration?.waiting,cacheNames:await caches.keys(),ownedDraft:JSON.parse(localStorage.getItem('gymTracker_inProgressSession:${uid}')||'null'),legacyDraft:JSON.parse(localStorage.getItem('gymTracker_inProgressSession')||'null'),backup:JSON.parse(localStorage.getItem('gym-tracker-backup-session')||'null'),sessionVisible:!document.getElementById('session-view')?.classList.contains('hidden')};})()`;
    const snapshot = () => evaluate(snapshotExpression);
    const click = async selector => {
        const rect = await wait(`(()=>{const e=document.querySelector(${JSON.stringify(selector)});if(!e||e.disabled||!e.getClientRects().length)return null;e.scrollIntoView({block:'center'});const r=e.getBoundingClientRect();return {x:r.x+r.width/2,y:r.y+r.height/2};})()`, Boolean, 'control:' + selector);
        await evaluate('document.querySelector(' + JSON.stringify(selector) + ').click()');
    };
    try {
        record.browser = (await call('Browser.getVersion')).product;
        if (!install) record.osState = await call('PWA.getOsAppState', { manifestId });
        await call('Target.setAutoAttach', { autoAttach: true, waitForDebuggerOnStart: true, flatten: true,
            filter: [{ type: 'page', exclude: false }, { exclude: true }] });
        if (install) {
            const regular = await call('Target.createTarget', { url: 'https://codeoverdose.es/gym/' });
            const readyUntil = Date.now() + 20000;
            while (!pages.has(regular.targetId) && Date.now() < readyUntil) await new Promise(resolve => setTimeout(resolve, 100));
            assert(pages.has(regular.targetId), 'Owned installation page missing');
            sid = await pages.get(regular.targetId);
            record.installPage = await wait(snapshotExpression, state => state.ready === 'complete' && state.revision === 'v2.8.6' && state.controller, 'published-v6-installation-page');
            await call('PWA.install', { manifestId, installUrlOrBundleUrl: 'https://codeoverdose.es/gym/' });
            record.installApiSucceeded = true;
            await call('Target.closeTarget', { targetId: regular.targetId }); pages.delete(regular.targetId);
            record.osState = await call('PWA.getOsAppState', { manifestId });
        }
        if (install || configureStandalone) { await call('PWA.changeAppUserSettings', { manifestId, displayMode: 'standalone' }); record.configuredStandalone = true; }
        record.launch = await call('PWA.launch', { manifestId });
        const until = Date.now() + 20000;
        while (!pages.size && Date.now() < until) await new Promise(resolve => setTimeout(resolve, 100));
        assert(pages.size > 0, 'Own installed PWA page missing');
        sid = await pages.values().next().value;
        await wait(snapshotExpression, state => state.ready === 'complete' && state.controller && /^v\d/.test(state.footer || ''), 'installed-shell-ready');
        const context = { record, call: (method, params) => call(method, params, sid), evaluate, wait,
            snapshot, snapshotExpression, click,
            async network(value) { if (initialOffline && !value) throw Error('Close DNS-isolated cold client and reopen same profile online'); offline = value; await network(sid, value); },
            async formValues() { return evaluate(`(${JSON.stringify(fieldNames.map(name => ({ name })))}).map(({name})=>({name,value:document.querySelector('[name="'+name+'"]')?.value??null}))`); },
        };
        await action(context);
        record.status = 'passed';
    } catch (error) {
        record.status = 'failed'; record.primaryError = error.message;
        if (sid) { try { record.failureState = await snapshot(); } catch { record.failureStateUnavailable = true; } }
    } finally {
        try { await call('Browser.close'); } catch (error) { record.cleanupErrors.push(error.message); }
        let timer;
        const exited = await Promise.race([closed.then(() => true), new Promise(resolve => { timer = setTimeout(() => resolve(false), 5000); })]);
        clearTimeout(timer);
        if (!exited) record.cleanupErrors.push('Owned process did not close; preserve profile and inspect PID ' + child.pid);
        for (const item of pending.values()) clearTimeout(item.timer);
        if (exited) { child.stdio[3].destroy(); child.stdio[4].destroy(); child.stderr.destroy(); }
        if (record.cleanupErrors.length) record.status = 'failed';
        record.completedAt = new Date().toISOString();
        await fs.writeFile(output, JSON.stringify(record, null, 2) + '\n', { flag: 'wx' });
        console.log(JSON.stringify({ status: record.status, primaryError: record.primaryError || null,
            cleanupErrors: record.cleanupErrors, output, profilePreserved: true }));
        if (record.status !== 'passed') process.exitCode = 1;
    }
    return record;
}
