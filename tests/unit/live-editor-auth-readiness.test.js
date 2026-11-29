/** @jest-environment node */
import vm from 'node:vm';
import { describe, expect, it, jest } from '@jest/globals';
import { JSDOM } from 'jsdom';
import { QaBrowser } from '../../scripts/live-sync-qa-browser.mjs';
import { redactor } from '../../scripts/live-sync-qa-protocol.mjs';
import { EditorBrowser } from '../../scripts/live-editor-qa-browser.mjs';
import { PRIMARY_UID, PROJECT } from '../../scripts/live-editor-qa-protocol.mjs';

async function fixture() {
    // Explicit synthetic SDK/DOM boundary: no services, credentials or live proof.
    const dom = new JSDOM('<section id="auth-view"><form id="auth-form"><input id="auth-email"><input id="auth-password"><button id="login-email-btn">Login</button></form><p id="auth-error"></p></section><section id="dashboard-view" class="hidden"></section>', { runScripts: 'outside-only' });
    const context = dom.getInternalVMContext(), trace = [];
    let release;
    const initial = new Promise(resolve => { release = resolve; });
    const state = { sdkUser: null, appUser: null, readyCalls: 0, formReads: 0 };
    const auth = {
        app: { options: { projectId: PROJECT } },
        get currentUser() { return state.sdkUser; },
        authStateReady: () => { state.readyCalls++; return initial; },
    };
    const config = new vm.SyntheticModule(['auth'], function () { this.setExport('auth', auth); }, { context });
    const account = new vm.SyntheticModule(['getCurrentUser'], function () { this.setExport('getCurrentUser', () => state.appUser); }, { context });
    const manager = new vm.SyntheticModule(['getCurrentRoutineForSession', 'getSessionFormData'], function () {
        this.setExport('getCurrentRoutineForSession', () => state.formRoutineId ? { id: state.formRoutineId } : null);
        this.setExport('getSessionFormData', () => { state.formReads++; return state.formData || {}; });
    }, { context });
    for (const module of [config, account, manager]) { await module.link(() => { throw Error('No dependencies'); }); await module.evaluate(); }
    const browser = new EditorBrowser({ role: 'A', trace, signal: AbortSignal.timeout(3000) });
    browser.client = {
        evaluate: source => new vm.Script(source, { importModuleDynamically: async specifier => {
            if (specifier === './js/auth.js' || specifier === './js/utils/auth-state.js') return account;
            if (specifier === './js/firebase-config.js') return config;
            if (specifier === './js/modules/session-manager.js') return manager;
            throw Error('Unapproved synthetic import');
        } }).runInContext(context),
    };
    return { dom, browser, trace, state, release: () => { dom.window.document.getElementById('auth-form').reset(); release(); } };
}
const account = { uid: PRIMARY_UID, email: 'synthetic-email', password: 'synthetic-password' };
const tick = () => new Promise(resolve => setTimeout(resolve, 10));

describe('editor public-login readiness and allowlisted diagnostics (synthetic only)', () => {
    it('settles initial SDK auth before delegating any public login fields/clicks', async () => {
        const f = await fixture();
        const parent = jest.spyOn(QaBrowser.prototype, 'login').mockResolvedValue(undefined);
        let pending;
        try {
            pending = f.browser.login(account);
            await tick();
            expect(parent).not.toHaveBeenCalled();
            expect(f.state.readyCalls).toBe(1);
            f.release();
            await pending;
            expect(parent).toHaveBeenCalledTimes(1);
            expect(parent).toHaveBeenCalledWith(account);
            expect(f.trace).toEqual([]);
        } finally { f.release(); await pending?.catch(() => {}); parent.mockRestore(); f.dom.window.close(); }
    });

    it('distinguishes authenticated-but-hidden dashboard without exposing account values', async () => {
        const f = await fixture(), failure = Error('QA_TIMEOUT:verified-authenticated-owner');
        f.state.sdkUser = f.state.appUser = { uid: PRIMARY_UID, email: account.email };
        const parent = jest.spyOn(QaBrowser.prototype, 'login').mockRejectedValue(failure);
        f.release();
        try {
            await expect(f.browser.login(account)).rejects.toBe(failure);
            expect(f.trace).toHaveLength(1);
            expect(f.trace[0]).toMatchObject({ method: 'EditorQa.authFailureDiagnostic', stage: 'public-login', status: 'available', sdkOwner: 'primary', appOwner: 'primary', authVisible: true, dashboardVisible: false, authErrorPresent: false });
            for (const secret of [PRIMARY_UID, account.email, account.password]) expect(JSON.stringify(f.trace)).not.toContain(secret);
        } finally { parent.mockRestore(); f.dom.window.close(); }
    });

    it('records error/field presence as booleans, never their text or values', async () => {
        const f = await fixture(), failure = Error('QA_TIMEOUT:verified-authenticated-owner');
        f.dom.window.document.getElementById('auth-error').textContent = 'private-error-payload';
        f.dom.window.document.getElementById('auth-email').value = account.email;
        f.dom.window.document.getElementById('auth-password').value = account.password;
        const parent = jest.spyOn(QaBrowser.prototype, 'login').mockRejectedValue(failure);
        f.release();
        // The initial callback reset is complete before the public login would fill.
        f.dom.window.document.getElementById('auth-email').value = account.email;
        f.dom.window.document.getElementById('auth-password').value = account.password;
        try {
            await expect(f.browser.login(account)).rejects.toBe(failure);
            expect(f.trace[0]).toMatchObject({ sdkOwner: 'none', appOwner: 'none', authErrorPresent: true, loginIdentifierPresent: true, loginSecretPresent: true });
            for (const secret of ['private-error-payload', account.email, account.password]) expect(JSON.stringify(f.trace)).not.toContain(secret);
        } finally { parent.mockRestore(); f.dom.window.close(); }
    });

    it('preserves the original failure if diagnostic collection also fails', async () => {
        const f = await fixture(), failure = Error('synthetic-original-failure');
        const parent = jest.spyOn(QaBrowser.prototype, 'login').mockRejectedValue(failure);
        f.release();
        const evaluate = f.browser.client.evaluate;
        f.browser.client.evaluate = source => source.includes('authStateReady') ? evaluate(source) : Promise.reject(Error('private-diagnostic-error'));
        try {
            await expect(f.browser.login(account)).rejects.toBe(failure);
            expect(f.trace).toHaveLength(1);
            expect(f.trace[0]).toMatchObject({ method: 'EditorQa.authFailureDiagnostic', stage: 'public-login', status: 'unavailable' });
            expect(JSON.stringify(f.trace)).not.toContain('private-diagnostic-error');
        } finally { parent.mockRestore(); f.dom.window.close(); }
    });

    it('does not delegate public login if initial SDK readiness fails', async () => {
        const f = await fixture(), failure = Error('synthetic-readiness-failure');
        const parent = jest.spyOn(QaBrowser.prototype, 'login').mockResolvedValue(undefined);
        const evaluate = f.browser.client.evaluate;
        f.browser.client.evaluate = source => source.includes('authStateReady') ? Promise.reject(failure) : evaluate(source);
        try {
            await expect(f.browser.login(account)).rejects.toBe(failure);
            expect(parent).not.toHaveBeenCalled();
            expect(f.trace[0]).toMatchObject({ stage: 'initial-auth-state', status: 'available', sdkOwner: 'none' });
        } finally { f.release(); parent.mockRestore(); f.dom.window.close(); }
    });

    it('copies only fixed enums and strict booleans from diagnostic results', async () => {
        const f = await fixture(), failure = Error('synthetic-original-failure');
        const parent = jest.spyOn(QaBrowser.prototype, 'login').mockRejectedValue(failure);
        f.browser.client.evaluate = source => Promise.resolve(source.includes('authStateReady') ? true : {
            sdkOwner: 'private-foreign-uid', appOwner: 'private-foreign-uid',
            readyState: 'private-document-value', authErrorPresent: 'private-error',
            loginIdentifierPresent: account.email, loginSecretPresent: account.password,
            extra: 'private-token', html: '<private>',
        });
        try {
            await expect(f.browser.login(account)).rejects.toBe(failure);
            expect(f.trace[0]).toMatchObject({ sdkOwner: 'unavailable', appOwner: 'unavailable', readyState: 'unavailable', authErrorPresent: false, loginIdentifierPresent: false, loginSecretPresent: false });
            expect(JSON.stringify(f.trace)).not.toMatch(/private-|synthetic-email|synthetic-password/);
            expect(f.trace[0]).not.toHaveProperty('extra');
            expect(f.trace[0]).not.toHaveProperty('html');
        } finally { f.release(); parent.mockRestore(); f.dom.window.close(); }
    });

    it('preserves only boolean field-presence signals through the final artifact redactor', async () => {
        const f = await fixture(), failure = Error('QA_TIMEOUT:verified-authenticated-owner');
        const parent = jest.spyOn(QaBrowser.prototype, 'login').mockRejectedValue(failure);
        f.release();
        f.dom.window.document.getElementById('auth-email').value = account.email;
        f.dom.window.document.getElementById('auth-password').value = account.password;
        f.dom.window.document.getElementById('auth-error').textContent = 'private-auth-message';
        try {
            await expect(f.browser.login(account)).rejects.toBe(failure);
            const artifact = JSON.parse(JSON.stringify(redactor([account.email, account.password])({ events: f.trace })));
            expect(artifact.events[0].authErrorPresent).toBe(true);
            const presence = [artifact.events[0].loginIdentifierPresent ?? artifact.events[0].emailPresent,
                artifact.events[0].loginSecretPresent ?? artifact.events[0].passwordPresent];
            expect(presence).toEqual([true, true]);
            for (const value of presence) expect(typeof value).toBe('boolean');
            expect(JSON.stringify(artifact)).not.toMatch(/private-auth-message|synthetic-email|synthetic-password/);
        } finally { parent.mockRestore(); f.dom.window.close(); }
    });

    it('retains all-operation queue metadata and only owned form validation/undefined-goal flags', async () => {
        const f = await fixture(), plan = { routineId: 'owned-routine', suggestionRoutineId: 'owned-suggestion' };
        f.browser.snapshot = async () => ({ owner: 'primary', queue: [{ type: 'session.save', status: 'pending' }], verified: true, staged: 0, unknown: 1, pendingAcks: 0 });
        f.state.formRoutineId = plan.routineId;
        f.state.formData = { validation: { isValid: true, errors: [] }, ejercicios: [
            { nombreEjercicio: 'private-exercise', objetivoDuracion: undefined, objetivoReps: 8, notasEjercicio: 'private-notes' },
        ] };
        try {
            const result = JSON.parse(JSON.stringify(redactor()({ failureObservation: await f.browser.failureObservation(plan) })));
            expect(result.failureObservation.ui.queue[0].type).toBe('session.save');
            expect(result.failureObservation.ui.unknown).toBe(1);
            expect(result.failureObservation.captureForm).toMatchObject({ ownedRoutine: true, validationValid: true, validationErrorCount: 0, exerciseCount: 1, undefinedSetGoals: 0, undefinedRepGoals: 0, undefinedDurationGoals: 1 });
            expect(JSON.stringify(result)).not.toMatch(/private-exercise|private-notes/);
            expect(f.state.formReads).toBe(1);
        } finally { f.release(); f.dom.window.close(); }
    });

    it('does not read an unrelated routine form during failure observation', async () => {
        const f = await fixture();
        f.browser.snapshot = async () => ({ owner: 'primary', queue: [] });
        f.state.formRoutineId = 'unrelated-routine';
        f.state.formData = { privateValue: 'must-not-read' };
        try {
            const result = await f.browser.failureObservation({ routineId: 'owned', suggestionRoutineId: 'owned-suggestion' });
            expect(result.captureForm.ownedRoutine).toBe(false);
            expect(result.captureForm.undefinedDurationGoals).toBeNull();
            expect(f.state.formReads).toBe(0);
            expect(JSON.stringify(result)).not.toContain('must-not-read');
        } finally { f.release(); f.dom.window.close(); }
    });

    it('keeps a safe queue observation if the form probe is unavailable', async () => {
        const f = await fixture();
        f.browser.snapshot = async () => ({ owner: 'primary', queue: [], verified: false });
        f.browser.client.evaluate = async () => { throw Error('private-probe-error'); };
        try {
            const result = await f.browser.failureObservation({ routineId: 'owned', suggestionRoutineId: 'owned-suggestion' });
            expect(result.ui.verified).toBe(false);
            expect(result.captureForm).toEqual({ status: 'unavailable' });
            expect(JSON.stringify(result)).not.toContain('private-probe-error');
        } finally { f.release(); f.dom.window.close(); }
    });
});
