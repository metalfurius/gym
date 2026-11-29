/** @jest-environment node */
import vm from 'node:vm';
import { describe, expect, it, jest } from '@jest/globals';
import { JSDOM } from 'jsdom';
import { EditorApi, fixturePlan, verifyRoutineSeed, hash, ROOT, PRIMARY_UID } from '../../scripts/live-editor-qa-protocol.mjs';
import { encode } from '../../scripts/live-sync-qa-protocol.mjs';
import { EditorBrowser } from '../../scripts/live-editor-qa-browser.mjs';

const runId = '23f19b4c-5b27-452e-a09d-1e9c20b7df82';
const calendar = { baseCalendarIso: '2026-12-25T12:00:00.000Z', currentCalendarIso: '2027-01-01T12:00:00.000Z' };
const plan = fixturePlan(runId, calendar);
const name = ROOT + '/users/' + PRIMARY_UID + '/routines/' + plan.routineId;
const document = () => ({ name, fields: encode(plan.routine).mapValue.fields, createTime: '2026-11-29T01:00:00Z', updateTime: '2026-11-29T01:00:00Z' });

describe('real editor routine fixture contract', () => {
    it('creates both fixtures with the Timestamp field used by the public app ordered query', async () => {
        const fetchImpl = jest.fn(async (_url, options) => ({ status: 200, ok: true, json: async () => ({ ...document(), fields: JSON.parse(options.body).fields }) }));
        const api = new EditorApi({ apiKey: 'synthetic-only', account: { uid: PRIMARY_UID }, clean: x => x, signal: AbortSignal.timeout(1000), runId, plan, fetchImpl });
        api.token = 'synthetic-only';
        for (const [id, data] of [[plan.routineId, plan.routine], [plan.suggestionRoutineId, plan.suggestionRoutine]]) {
            expect(data.createdAt).toBeInstanceOf(Date);
            await api.request('PATCH', 'users/' + PRIMARY_UID + '/routines/' + id, { data, query: { 'currentDocument.exists': 'false' } });
            const wire = JSON.parse(fetchImpl.mock.calls.at(-1)[1].body);
            expect(wire.fields.createdAt).toEqual({ timestampValue: calendar.baseCalendarIso });
        }
        expect(fetchImpl).toHaveBeenCalledTimes(2);
    });
    it('refuses a string Date collision before sending a malformed fixture', async () => {
        const data = { ...plan.routine, createdAt: plan.routine.createdAt.toISOString() };
        expect(hash(data)).toBe(hash(plan.routine));
        const fetchImpl = jest.fn();
        const api = new EditorApi({ apiKey: 'synthetic-only', account: { uid: PRIMARY_UID }, clean: x => x, signal: AbortSignal.timeout(1000), runId, plan, fetchImpl });
        api.token = 'synthetic-only';
        await expect(api.request('PATCH', 'users/' + PRIMARY_UID + '/routines/' + plan.routineId, { data, query: { 'currentDocument.exists': 'false' } })).rejects.toThrow('CREATE_ONLY_OR_CAS');
        expect(fetchImpl).not.toHaveBeenCalled();
    });
    it('checks exact typed fields while accepting server-equivalent zero fractional timestamp spelling', () => {
        const raw = document();
        raw.fields.createdAt.timestampValue = '2026-12-25T12:00:00Z';
        const proof = verifyRoutineSeed(raw, plan.routine, name);
        expect(proof.storedCreatedAt).toBe(raw.fields.createdAt.timestampValue);
        expect(proof.requestedCreatedAt).toBe(calendar.baseCalendarIso);
        expect(proof.rawHash).toMatch(/^[a-f0-9]{64}$/);
        const missing = document(); delete missing.fields.createdAt;
        expect(() => verifyRoutineSeed(missing, plan.routine, name)).toThrow();
        const changed = document(); changed.fields.extra = { stringValue: 'unrequested' };
        expect(() => verifyRoutineSeed(changed, plan.routine, name)).toThrow('FIELDS_CHANGED');
        expect(() => verifyRoutineSeed(raw, plan.routine, name + '-foreign')).toThrow('OWNER_ID');
    });
    it('rejects hidden sub-millisecond changes and wrong Timestamp wire types', () => {
        const raw = document(); raw.fields.createdAt.timestampValue = '2026-12-25T12:00:00.000000001Z';
        expect(() => verifyRoutineSeed(raw, plan.routine, name)).toThrow('PRECISION');
        raw.fields.createdAt = { stringValue: calendar.baseCalendarIso };
        expect(() => verifyRoutineSeed(raw, plan.routine, name)).toThrow();
    });
});

function selectionFixture() {
    const dom = new JSDOM('<select id="day-select"><option value="">Choose</option></select><button id="start-session-btn" disabled>Start</button>', { runScripts: 'outside-only' });
    const context = dom.getInternalVMContext(), controller = new AbortController();
    const browser = new EditorBrowser({ role: 'A', trace: [], signal: controller.signal });
    browser.client = { evaluate: async expression => vm.runInContext(expression, context) };
    const select = dom.window.document.getElementById('day-select'), start = dom.window.document.getElementById('start-session-btn');
    select.addEventListener('change', () => { start.disabled = !select.value; });
    browser.field = jest.fn(async (_selector, value) => { select.value = value; select.dispatchEvent(new dom.window.Event('change')); });
    return { dom, browser, controller, select, start };
}
describe('public routine selection barrier (DOM fixture, not live/native)', () => {
    it('waits for the actual option, then requires applied selection and enabled Start', async () => {
        const f = selectionFixture();
        try {
            const pending = f.browser.selectRoutine(plan.routineId);
            await new Promise(resolve => setTimeout(resolve, 10));
            expect(f.browser.field).not.toHaveBeenCalled();
            const option = f.dom.window.document.createElement('option'); option.value = plan.routineId; f.select.append(option);
            await pending;
            expect(f.select.value).toBe(plan.routineId);
            expect(f.start.disabled).toBe(false);
            expect(f.browser.field).toHaveBeenCalledTimes(1);
        } finally { f.controller.abort(); f.dom.window.close(); }
    });
    it('does not silently assign a nonexistent option or enable Start', async () => {
        const f = selectionFixture();
        try {
            const pending = f.browser.selectRoutine(plan.routineId);
            const rejected = expect(pending).rejects.toMatchObject({ name: 'AbortError' });
            f.controller.abort(new Error('scoped-selection-stop')); await rejected;
            expect(f.browser.field).not.toHaveBeenCalled();
            expect(f.select.value).toBe(''); expect(f.start.disabled).toBe(true);
        } finally { f.dom.window.close(); }
    });
});
