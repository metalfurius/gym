import fs from 'node:fs';
import { execFileSync } from 'node:child_process';
import path from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { afterAll, beforeAll, describe, expect, it, jest } from '@jest/globals';
import * as firestore from '../mocks/firebase-firestore.js';
import { __authState, __firestoreState, __notifyAuthListeners, __resetMockFirebase, MockTimestamp } from '../mocks/firebase-state.js';

const RealDate = Date;
const CLOCK_ISO = '2026-11-20T12:00:00.000Z';
const sourceRoot = process.env.DAILY_HUB_SOURCE_ROOT || fileURLToPath(new URL('../../', import.meta.url));
const sourceUrl = file => pathToFileURL(path.join(sourceRoot, file)).href;
const expectFreshZero = process.env.DAILY_HUB_EXPECT_FRESH_ZERO !== '0';
let clockMs = RealDate.parse(CLOCK_ISO);
const requests = [];
const telemetry = [];
const scenarios = [];
let weeklyGate = null;
let pendingRequests = 0;
let lastRequestAt = 0;

function labelFor(path, constraints = []) {
    if (path === 'runtime_config/sync_protocol') return 'metadata.globalProtocol';
    if (path.endsWith('/app_data/sync_protocol')) return 'metadata.uidProtocol';
    if (path.endsWith('/session_revision')) return 'metadata.sessionRevision';
    if (path.endsWith('/user_preferences')) return 'preferences.weeklyTarget.read';
    if (path.endsWith('/exercise_cache')) return 'exerciseCache.restoreBackup';
    if (path.endsWith('/routines')) return 'routines.fetch';
    const cap = constraints.find(item => item.__constraint === 'limit')?.count;
    const conditions = constraints.filter(item => item.__constraint === 'where');
    if (path.endsWith('/sesiones_entrenamiento')) {
        if (cap >= 1500 && conditions.length === 1) return 'dashboard.dailyHub';
        if (cap === 1 && conditions.length === 0) return 'dashboard.dailyHubLatestWorkout';
        if (conditions.length === 2) return 'calendar.monthlyActivity';
        if (constraints.some(item => item.__constraint === 'orderBy' && item.direction === 'asc')) return 'calendar.minimumBound';
        return `sessions.other.limit${cap || 'none'}`;
    }
    return `other:${path}`;
}

async function measuredRead(kind, source, read) {
    const path = source.__type === 'query' ? source.source.path : source.path;
    const constraints = source.constraints || [];
    const label = labelFor(path, constraints);
    pendingRequests++;
    try {
        if (label === 'dashboard.dailyHub' && weeklyGate) await weeklyGate;
        const result = await read(source);
        const documents = kind === 'query' ? result.docs.length : Number(result.exists());
        requests.push({ label, kind, path, returnedDocuments: documents, minimumDocumentReads: Math.max(1, documents),
            limit: constraints.find(item => item.__constraint === 'limit')?.count || null,
            timestamp: new Date().toISOString() });
        lastRequestAt = RealDate.now();
        return result;
    } finally {
        pendingRequests--;
    }
}

jest.unstable_mockModule('https://www.gstatic.com/firebasejs/11.6.1/firebase-firestore.js', () => ({
    ...firestore,
    getDoc: source => measuredRead('document', source, firestore.getDoc),
    getDocFromServer: source => measuredRead('server-document', source, firestore.getDocFromServer),
    getDocs: source => measuredRead('query', source, firestore.getDocs),
    runTransaction: (db, reducer, options) => firestore.runTransaction(db, transaction => reducer({
        get: source => measuredRead('transaction-document', source, transaction.get.bind(transaction)),
        set: (...args) => transaction.set(...args), delete: (...args) => transaction.delete(...args),
    }), options),
}));

async function settle(extraDelay = 0) {
    if (extraDelay) await new Promise(resolve => setTimeout(resolve, extraDelay));
    // Advance the controlled clock as the real calendar debounce elapses; a
    // frozen Date.now would suppress these reads and undercount the baseline.
    clockMs += 350;
    await new Promise(resolve => setTimeout(resolve, 350));
    const deadline = RealDate.now() + 3_000;
    while (pendingRequests || RealDate.now() - lastRequestAt < 30) {
        if (RealDate.now() > deadline) throw new Error('App read measurement did not settle');
        await new Promise(resolve => setTimeout(resolve, 5));
    }
    await new Promise(resolve => setTimeout(resolve, 10));
}

function summary(items, tracked) {
    const labels = {};
    for (const item of items) {
        labels[item.label] ||= { requests: 0, returnedDocuments: 0, minimumDocumentReads: 0, telemetryReadUnits: 0 };
        labels[item.label].requests++;
        labels[item.label].returnedDocuments += item.returnedDocuments;
        labels[item.label].minimumDocumentReads += item.minimumDocumentReads;
    }
    for (const operation of tracked) {
        labels[operation.label] ||= { requests: 0, returnedDocuments: 0, minimumDocumentReads: 0, telemetryReadUnits: 0 };
        labels[operation.label].telemetryReadUnits += operation.count;
    }
    return labels;
}

describe('Daily Hub actual-app read measurement (mock Firestore, no live billing claim)', () => {
    let setLanguage;
    let firebaseUsageTracker;
    beforeAll(async () => {
        __resetMockFirebase(); localStorage.clear(); sessionStorage.clear();
        global.Date = class extends RealDate {
            constructor(...args) { super(...(args.length ? args : [clockMs])); }
            static now() { return clockMs; }
        };
        document.open();
        document.write(fs.readFileSync(path.join(sourceRoot, 'index.html'), 'utf8'));
        document.close();
        Object.defineProperty(navigator, 'onLine', { configurable: true, value: true });
        Object.defineProperty(navigator, 'serviceWorker', { configurable: true, value: { register: async () => ({ scope: '/' }) } });
        Object.defineProperty(navigator, 'clipboard', { configurable: true, value: { writeText: async () => {} } });
        window.confirm = () => true; window.alert = () => {};
        window.Chart = global.Chart = class { destroy() {} };
        ({ firebaseUsageTracker } = await import(sourceUrl('js/utils/firebase-usage-tracker.js')));
        const track = firebaseUsageTracker.trackRead.bind(firebaseUsageTracker);
        jest.spyOn(firebaseUsageTracker, 'trackRead').mockImplementation((count, label, details) => {
            telemetry.push({ count, label });
            track(count, label, details);
        });
        await import(sourceUrl('js/app.js'));
        ({ setLanguage } = await import(sourceUrl('js/i18n.js')));
        document.dispatchEvent(new Event('DOMContentLoaded'));
        await settle(150);
    });

    it.each([
        { name: 'nonempty', count: 3, old: false },
        { name: 'empty', count: 0, old: false },
        { name: 'old-history-only', count: 3, old: true },
        { name: 'exact-1500', count: 1500, old: false },
        { name: 'over-1500', count: 1501, old: false },
    ])('records login/navigation/overlap for $name with exact request/document counters', async scenario => {
        __authState.currentUser = null; await __notifyAuthListeners(); await settle();
        // Each seeded account starts with a cold history fixture, as a separate
        // client would; objective 2 owns the existing app's auth-cache repair.
        const { invalidateHistoryCache } = await import(sourceUrl('js/modules/history-manager.js'));
        invalidateHistoryCache();
        __firestoreState.documents.clear();
        const uid = `read-measurement-${scenario.name}`;
        __firestoreState.documents.set('runtime_config/sync_protocol', { version: 1, epoch: 'gym-sync-v1-2026-11' });
        __firestoreState.documents.set(`users/${uid}/app_data/sync_protocol`, { version: 1, epoch: 'gym-sync-v1-2026-11' });
        __firestoreState.documents.set(`users/${uid}/app_data/session_revision`, { revision: 0, lastSessionId: null });
        for (let index = 0; index < scenario.count; index++) {
            __firestoreState.documents.set(`users/${uid}/sesiones_entrenamiento/s-${index}`, {
                fecha: MockTimestamp.fromDate(new Date(scenario.old ? '2024-01-15T10:00:00.000Z' : '2026-11-19T10:00:00.000Z')),
                userId: uid, nombreEntrenamiento: `Session ${index}`, ejercicios: [],
            });
        }
        __firestoreState.documents.set(`users/${uid}/routines/routine-1`, { name: 'Routine', exercises: [] });
        __firestoreState.documents.set(`users/${uid}/app_data/user_preferences`, { weeklyTargetDays: 3 });
        requests.length = 0; telemetry.length = 0;
        const phases = [];
        let requestStart = 0; let telemetryStart = 0;
        const recordPhase = name => {
            const phase = { name, clockIso: new Date().toISOString(), labels: summary(requests.slice(requestStart), telemetry.slice(telemetryStart)) };
            phases.push(phase);
            if (expectFreshZero && ['dashboard-from-history', 'dashboard-from-routines', 'language-and-routine-selection', 'three-overlapping-dashboard-refreshes'].includes(name)) {
                expect(phase.labels['dashboard.dailyHub']?.requests || 0).toBe(0);
                expect(phase.labels['dashboard.dailyHubLatestWorkout']?.requests || 0).toBe(0);
            }
            requestStart = requests.length; telemetryStart = telemetry.length;
        };
        __authState.currentUser = { uid, email: `${uid}@example.test` };
        await __notifyAuthListeners(); await settle(150); recordPhase('login-dashboard');
        for (const [name, id] of [['history', 'nav-history'], ['dashboard-from-history', 'nav-dashboard'],
            ['routines', 'nav-manage-routines'], ['dashboard-from-routines', 'nav-dashboard']]) {
            document.getElementById(id).click(); await settle(40); recordPhase(name);
        }
        setLanguage('en', { persist: false, apply: true });
        document.getElementById('day-select').dispatchEvent(new Event('change', { bubbles: true }));
        await settle(40); recordPhase('language-and-routine-selection');
        let release;
        weeklyGate = new Promise(resolve => { release = resolve; });
        for (let index = 0; index < 3; index++) document.getElementById('nav-dashboard').click();
        await new Promise(resolve => setTimeout(resolve, 20));
        weeklyGate = null; release(); await settle(40); recordPhase('three-overlapping-dashboard-refreshes');
        // Real expiry is a separate phase; do not inflate the fresh-navigation
        // baseline. Hold each cycle long enough for independent callers to join.
        clockMs += 30_001;
        weeklyGate = new Promise(resolve => { release = resolve; });
        for (let index = 0; index < 3; index++) {
            document.getElementById('nav-dashboard').click();
            await new Promise(resolve => setTimeout(resolve, 50));
        }
        weeklyGate = null; release(); await settle(40); recordPhase('expired-overlap');
        if (expectFreshZero) {
            const expired = phases.at(-1).labels;
            expect(expired['dashboard.dailyHub']?.requests).toBe(1);
            expect(expired['dashboard.dailyHubLatestWorkout']?.requests || 0).toBe(scenario.old || scenario.count === 0 ? 1 : 0);
        }
        const labels = summary(requests, telemetry);
        for (const label of ['dashboard.dailyHub', 'dashboard.dailyHubLatestWorkout', 'calendar.monthlyActivity', 'calendar.minimumBound']) {
            if (labels[label] && expectFreshZero) expect(labels[label].telemetryReadUnits).toBe(labels[label].minimumDocumentReads);
        }
        expect(requests.filter(item => item.label === 'dashboard.dailyHub').every(item => item.limit === 1500 || item.limit === 1501)).toBe(true);
        expect(labels['dashboard.dailyHub'].requests).toBeGreaterThan(0);
        const telemetryReconciliation = Object.fromEntries(['dashboard.dailyHub', 'dashboard.dailyHubLatestWorkout', 'calendar.monthlyActivity', 'calendar.minimumBound']
            .filter(label => labels[label]).map(label => [label, { rawMinimumUnits: labels[label].minimumDocumentReads,
            telemetryReadUnits: labels[label].telemetryReadUnits, matches: labels[label].minimumDocumentReads === labels[label].telemetryReadUnits }]));
        scenarios.push({ fixture: scenario, phases, labels, telemetryReconciliation, requests });
        scenarios[scenarios.length - 1].requests = [...requests];
    }, 15_000);

    afterAll(async () => {
        __authState.currentUser = null; await __notifyAuthListeners(); await settle(120);
        const evidence = {
            status: 'measured-mock', source: process.env.DAILY_HUB_SOURCE_PROVENANCE ? JSON.parse(process.env.DAILY_HUB_SOURCE_PROVENANCE)
                : { kind: 'worktree', parentHead: execFileSync('git', ['rev-parse', 'HEAD'], { encoding: 'utf8' }).trim() },
            clockIso: CLOCK_ISO, transport: 'mock-firestore-in-actual-app',
            notes: ['Returned documents and minimum read units are separate; these are not live billed reads.',
                'Telemetry excludes zero-count operations; raw request counters retain missing-document reads.',
                'Other limit-10 session queries are grouped in raw counters; history/exercise telemetry labels remain separate.'],
            scenarios,
        };
        if (process.env.DAILY_HUB_MEASUREMENT_PATH) fs.writeFileSync(process.env.DAILY_HUB_MEASUREMENT_PATH, `${JSON.stringify(evidence, null, 2)}\n`);
        global.Date = RealDate;
        jest.restoreAllMocks();
    });
});
