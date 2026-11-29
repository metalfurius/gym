import fs from 'node:fs';
import { fileURLToPath } from 'node:url';
import { afterEach, describe, expect, it, jest } from '@jest/globals';
import { initSavedWorkoutEditor } from '../../js/modules/saved-workout-editor.js';
import { setLanguage } from '../../js/i18n.js';
import { savedWorkoutDocument } from '../fixtures/saved-workout-fixture.js';
import { createEditPayload, projectEdit } from '../../js/utils/saved-workout-wire.js';

const html = new DOMParser()
    .parseFromString(fs.readFileSync(fileURLToPath(new URL('../../index.html', import.meta.url)), 'utf8'), 'text/html')
    .getElementById('saved-workout-editor').outerHTML;
const css = ['buttons.css', 'saved-workout-editor.css']
    .map(file => fs.readFileSync(fileURLToPath(new URL(`../../css/components/${file}`, import.meta.url)), 'utf8'))
    .join('\n');
const instances = [];
const flush = async () => {
    for (let index = 0; index < 20; index++) await Promise.resolve();
};
function setup(language = 'es') {
    document.body.innerHTML = `<button id="opener">Open</button>${html}`;
    document.head.innerHTML = '';
    const style = document.createElement('style');
    style.textContent = css;
    document.head.append(style);
    const dialog = document.querySelector('dialog');
    dialog.showModal = () => dialog.setAttribute('open', '');
    dialog.close = () => dialog.removeAttribute('open');
    setLanguage(language, { persist: false, apply: true });
    let owner = 'alice:1';
    const subscribers = new Set();
    const service = {
        scope: () => ({ uid: 'alice' }),
        open: jest.fn(async () => ({ baseline: savedWorkoutDocument() })),
        save: jest.fn(async () => ({ status: 'applied' })),
        reviewConflict: jest.fn(async () => ({ baseline: savedWorkoutDocument(), supersede: ['old-op'] })),
        discardPending: jest.fn(async () => {}),
        projectDraft: projectEdit,
    };
    const ui = initSavedWorkoutEditor({
        service,
        getOwnerKey: () => owner,
        subscribeAuth: callback => {
            subscribers.add(callback);
            return () => subscribers.delete(callback);
        },
    });
    instances.push(ui);
    const query = name => dialog.querySelector(`[data-edit-${name}]`);
    const input = (name, exercise = 0, set = 0) =>
        dialog.querySelector(
            `[data-edit-field="${name}"]` +
                (['label', 'notes'].includes(name) ? '' : `[data-exercise-index="${exercise}"]`) +
                (['weight', 'reps'].includes(name) ? `[data-set-index="${set}"]` : '')
        );
    const opener = document.querySelector('#opener');
    return {
        ui,
        service,
        dialog,
        query,
        input,
        opener,
        submit() {
            dialog.querySelector('form').dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
            return flush();
        },
        auth(next) {
            owner = next;
            for (const callback of subscribers) callback();
        },
    };
}
afterEach(() => {
    instances.splice(0).forEach(ui => ui?.destroy());
    jest.restoreAllMocks();
});

describe('saved workout editor keyboard and draft contract', () => {
    it.each(['es', 'en'])('copies the selected immutable branch and fresh unsaved values in %s', async language => {
        const f = setup(language);
        const branches = ['A', 'B'].map(label =>
            createEditPayload(savedWorkoutDocument(), {
                userId: 'alice',
                sessionId: 's1',
                operationId: `edit-selected-branch-operation-${label}`,
                changes: [{ field: 'label', value: `Draft ${label}` }],
            })
        );
        const drafts = branches.map(payload => ({
            id: payload.operationId,
            descriptor: { type: 'session.edit', payload },
        }));
        const original = JSON.stringify(drafts);
        f.service.open.mockResolvedValue({
            baseline: projectEdit(branches[1]),
            pending: true,
            conflict: true,
            operationId: branches[1].operationId,
            drafts,
        });
        await f.ui.open('s1');
        f.query('copy').click();
        expect(JSON.parse(f.query('draft').value).fields.nombreEntrenamiento.stringValue).toBe('Draft B');
        const select = f.query('comparison').querySelector('select');
        select.value = branches[0].operationId;
        select.dispatchEvent(new Event('change'));
        expect(f.input('label').value).toBe('Draft A');
        expect(f.query('draft').value).toBe('');
        f.query('copy').click();
        const selected = JSON.parse(f.query('draft').value);
        expect(selected.fields.nombreEntrenamiento.stringValue).toBe('Draft A');
        expect(f.query('draft').dataset.operationId).toBe(branches[0].operationId);
        expect(selected.fields.unknown.mapValue.fields.negativeZero.doubleValue).toBe('-0');
        f.input('notes').value = 'Unsaved selected A';
        f.input('notes').dispatchEvent(new Event('input', { bubbles: true }));
        expect(f.query('draft').hidden).toBe(true);
        f.query('copy').click();
        const changed = JSON.parse(f.query('draft').value);
        expect(changed.document.fields.nombreEntrenamiento.stringValue).toBe('Draft A');
        expect(changed.sourceOperationId).toBe(branches[0].operationId);
        expect(changed.changes).toEqual([{ field: 'notes', value: 'Unsaved selected A' }]);
        expect(JSON.stringify(drafts)).toBe(original);
        expect(f.service.save).not.toHaveBeenCalled();
        select.value = branches[1].operationId;
        select.dispatchEvent(new Event('change'));
        expect(f.query('discard').hidden).toBe(false);
        expect(select.value).toBe(branches[0].operationId);
        f.query('keep').click();
        expect(f.input('notes').value).toBe('Unsaved selected A');
        select.value = branches[1].operationId;
        select.dispatchEvent(new Event('change'));
        f.query('confirm-discard').click();
        expect(f.dialog.open).toBe(true);
        expect(f.input('label').value).toBe('Draft B');
        f.query('copy').click();
        expect(JSON.parse(f.query('draft').value).fields.nombreEntrenamiento.stringValue).toBe('Draft B');
        f.auth('bob:2');
        expect(f.query('draft').value).toBe('');
        expect(f.query('draft').dataset.operationId).toBeUndefined();
    });

    it('appends to the selected pending branch with a new save and copies its resulting projection', async () => {
        const f = setup('en');
        const branches = ['A', 'B'].map(label =>
            createEditPayload(savedWorkoutDocument(), {
                userId: 'alice',
                sessionId: 's1',
                operationId: `edit-selected-save-operation-${label}`,
                changes: [{ field: 'label', value: `Draft ${label}` }],
            })
        );
        const drafts = branches.map(payload => ({
            id: payload.operationId,
            descriptor: { type: 'session.edit', payload },
        }));
        f.service.open.mockResolvedValue({
            baseline: projectEdit(branches[1]),
            pending: true,
            conflict: false,
            operationId: branches[1].operationId,
            drafts,
        });
        f.service.save.mockResolvedValue({ status: 'pending', operationId: 'edit-new-result-operation-0000' });
        await f.ui.open('s1');
        const select = f.query('comparison').querySelector('select');
        select.value = branches[0].operationId;
        select.dispatchEvent(new Event('change'));
        f.input('notes').value = 'Additional selected change';
        await f.submit();
        expect(f.service.save).toHaveBeenCalledWith(
            projectEdit(branches[0]),
            's1',
            [{ field: 'notes', value: 'Additional selected change' }],
            { predecessorOperationId: branches[0].operationId, supersede: [] }
        );
        f.query('copy').click();
        const copied = JSON.parse(f.query('draft').value);
        expect(copied.fields.nombreEntrenamiento.stringValue).toBe('Draft A');
        expect(copied.fields.notas.stringValue).toBe('Additional selected change');
        expect(f.query('draft').dataset.operationId).toBe('edit-new-result-operation-0000');
        expect(branches[0].changes).toEqual([{ field: 'label', value: 'Draft A' }]);
    });
    it.each(['es', 'en'])(
        'opens the original %s context and submits only intended values without mutating the baseline',
        async language => {
            const f = setup(language);
            const raw = savedWorkoutDocument();
            f.service.open.mockResolvedValue({ baseline: raw });
            await f.ui.open('s1', f.opener);
            expect(f.dialog.open).toBe(true);
            expect(document.activeElement).toBe(f.input('label'));
            expect(f.query('context').textContent).toContain('2026-11-20T10:00:00.123456789Z');
            expect(f.dialog.textContent).toContain('routine-original');
            expect(f.dialog.textContent).toContain('20 min goal');
            f.input('label').value = 'Changed';
            f.input('weight').value = '-2,5';
            f.input('reps').value = '9';
            f.input('recordedDurationSeconds', 1).value = '180';
            await f.submit();
            expect(f.service.save).toHaveBeenCalledWith(
                raw,
                's1',
                [
                    { field: 'label', value: 'Changed' },
                    { field: 'weight', exerciseIndex: 0, setIndex: 0, value: '-2,5' },
                    { field: 'reps', exerciseIndex: 0, setIndex: 0, value: '9' },
                    { field: 'recordedDurationSeconds', exerciseIndex: 1, value: '180' },
                ],
                { predecessorOperationId: null, supersede: [] }
            );
            expect(raw.fields.nombreEntrenamiento.stringValue).toBe('Original workout');
            expect(raw.fields.ejercicios.arrayValue.values[1].mapValue.fields.objetivoDuracion.stringValue).toBe(
                '20 min goal'
            );
            expect(f.query('status').textContent).toContain(language === 'es' ? 'confirmados' : 'acknowledged');
            expect(document.activeElement).toBe(f.query('close'));
            expect(f.query('fields').disabled).toBe(true);
            f.query('close').click();
            expect(document.activeElement).toBe(f.opener);
        }
    );
    it.each([
        ['weight', '1.234', 'decimal'],
        ['reps', '8.5', 'entero'],
        ['recordedDurationSeconds', '-1', 'segundos'],
        ['label', '   ', 'vacío'],
    ])('announces a field-specific error for %s and preserves its draft', async (name, value, message) => {
        const f = setup();
        await f.ui.open('s1');
        const input = f.input(name);
        input.value = value;
        await f.submit();
        expect(f.service.save).not.toHaveBeenCalled();
        expect(input.getAttribute('aria-invalid')).toBe('true');
        expect(document.activeElement).toBe(input);
        const error = document.getElementById(input.getAttribute('aria-describedby'));
        expect(error.textContent).toContain(message);
        expect(input.value).toBe(value);
    });
    it('keeps malformed untouched legacy values, but requires corrected values only when edited', async () => {
        const f = setup();
        const raw = savedWorkoutDocument();
        raw.fields.ejercicios.arrayValue.values[0].mapValue.fields.sets.arrayValue.values[0].mapValue.fields.reps = {
            stringValue: 'legacy malformed',
        };
        f.service.open.mockResolvedValue({ baseline: raw });
        await f.ui.open('s1');
        f.input('notes').value = 'Notes only';
        await f.submit();
        expect(f.service.save.mock.calls[0][2]).toEqual([{ field: 'notes', value: 'Notes only' }]);
    });
    it('Escape offers explicit discard and returns focus without saving', async () => {
        const f = setup();
        await f.ui.open('s1', f.opener);
        f.input('notes').value = 'Draft';
        f.dialog.dispatchEvent(new Event('cancel', { cancelable: true }));
        expect(f.dialog.open).toBe(true);
        expect(f.query('discard').hidden).toBe(false);
        expect(document.activeElement).toBe(f.query('keep'));
        f.query('keep').click();
        expect(f.input('notes').value).toBe('Draft');
        f.query('close').click();
        f.query('confirm-discard').click();
        expect(f.dialog.open).toBe(false);
        expect(document.activeElement).toBe(f.opener);
        expect(f.service.save).not.toHaveBeenCalled();
    });
    it('cancelled loading and A to B to A transitions never reveal a stale document', async () => {
        const f = setup();
        let release;
        f.service.open.mockImplementation(
            () =>
                new Promise(resolve => {
                    release = resolve;
                })
        );
        const pending = f.ui.open('s1');
        f.auth('bob:2');
        f.auth('alice:3');
        release({ baseline: savedWorkoutDocument() });
        await pending;
        expect(f.dialog.open).toBe(false);
        expect(f.query('fields').textContent).toBe('');
        const next = f.ui.open('s1');
        f.query('close').click();
        release({ baseline: savedWorkoutDocument() });
        await next;
        expect(f.dialog.open).toBe(false);
    });
    it('language changes update labels and validation while preserving typed values and focus', async () => {
        const f = setup();
        await f.ui.open('s1');
        f.input('reps').value = '1,5';
        await f.submit();
        setLanguage('en', { persist: false, apply: true });
        expect(f.query('status').textContent).toContain('whole repetitions');
        expect(f.input('reps').value).toBe('1,5');
        expect(document.activeElement).toBe(f.input('reps'));
    });
    it('failed save retains the complete draft, announces error and permits retry', async () => {
        const f = setup();
        await f.ui.open('s1');
        f.input('notes').value = 'Retain';
        f.service.save.mockRejectedValueOnce(new Error('disk full'));
        await f.submit();
        expect(f.input('notes').value).toBe('Retain');
        expect(f.query('status').textContent).toContain('Conservamos');
        expect(document.activeElement).toBe(f.query('status'));
        await f.submit();
        expect(f.service.save).toHaveBeenCalledTimes(2);
    });
    it('retains the only draft while a save is awaiting durable acknowledgement, including Escape', async () => {
        const f = setup();
        await f.ui.open('s1');
        f.input('notes').value = 'Only local form draft';
        let fail;
        f.service.save.mockImplementation(
            () =>
                new Promise((resolve, reject) => {
                    fail = reject;
                })
        );
        const pending = f.submit();
        expect(f.query('close').disabled).toBe(true);
        f.dialog.dispatchEvent(new Event('cancel', { cancelable: true }));
        expect(f.dialog.open).toBe(true);
        fail(new Error('durable storage unavailable'));
        await pending;
        expect(f.input('notes').value).toBe('Only local form draft');
        expect(f.query('close').disabled).toBe(false);
        expect(f.query('status').textContent).toContain('Conservamos');
    });
    it('compares local and remote intentions, retains unrelated remote values, then uses a fresh baseline', async () => {
        const f = setup('en');
        const baseline = savedWorkoutDocument();
        const payload = createEditPayload(baseline, {
            userId: 'alice',
            sessionId: 's1',
            operationId: 'edit-fixture-conflict-operation',
            changes: [{ field: 'label', value: 'Local draft' }],
        });
        f.service.open.mockResolvedValue({
            baseline: projectEdit(payload),
            pending: true,
            conflict: true,
            operationId: payload.operationId,
            drafts: [{ id: payload.operationId, descriptor: { type: 'session.edit', payload } }],
        });
        const remote = savedWorkoutDocument();
        remote.fields.nombreEntrenamiento.stringValue = 'Remote name';
        remote.fields.notas.stringValue = 'Other notes';
        remote.updateTime = '2026-11-21T10:00:00Z';
        f.service.reviewConflict.mockResolvedValue({ baseline: remote, supersede: [payload.operationId] });
        await f.ui.open('s1');
        expect(f.query('save').disabled).toBe(true);
        f.query('review').click();
        await flush();
        expect(f.query('comparison').textContent).toContain('Remote name');
        expect(f.query('comparison').textContent).toContain('Local draft');
        expect(f.input('notes').value).toBe('Other notes');
        expect(f.input('label').value).toBe('Local draft');
        await f.submit();
        expect(f.service.save).toHaveBeenCalledWith(remote, 's1', [{ field: 'label', value: 'Local draft' }], {
            predecessorOperationId: null,
            supersede: [payload.operationId],
        });
    });
    it('deleted conflict permits draft selection for copying and never recreates the record', async () => {
        const f = setup('en');
        const payload = createEditPayload(savedWorkoutDocument(), {
            userId: 'alice',
            sessionId: 's1',
            operationId: 'edit-fixture-deleted-operation',
            changes: [{ field: 'notes', value: 'Keep me' }],
        });
        f.service.open.mockResolvedValue({
            baseline: projectEdit(payload),
            pending: true,
            conflict: true,
            operationId: payload.operationId,
            drafts: [{ id: payload.operationId, descriptor: { type: 'session.edit', payload } }],
        });
        f.service.reviewConflict.mockResolvedValue({ baseline: null, deleted: true, supersede: [payload.operationId] });
        await f.ui.open('s1');
        f.query('review').click();
        await flush();
        expect(f.query('status').textContent).toContain('will not be recreated');
        expect(f.query('save').disabled).toBe(true);
        f.query('copy').click();
        expect(f.query('draft').value).toContain('Keep me');
        expect(document.activeElement).toBe(f.query('draft'));
        expect(f.query('draft').selectionStart).toBe(0);
        expect(f.service.save).not.toHaveBeenCalled();
    });
    it('pending/compare controls respect hidden even with global button display styles', async () => {
        const f = setup();
        await f.ui.open('s1');
        expect(getComputedStyle(f.query('review')).display).toBe('none');
        expect(getComputedStyle(f.query('discard')).display).toBe('none');
    });
});
