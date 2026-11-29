import './saved-workout-translations.js';
import { t, applyTranslations, onLanguageChange } from '../i18n.js';
import { editScalar, encodeEditDocument } from '../utils/saved-workout-wire.js';
import { prepareWorkoutPatch, applyWorkoutPatch } from '../utils/saved-workout-patch.js';

const changeKey = change => JSON.stringify([change.field, change.exerciseIndex ?? null, change.setIndex ?? null]);
const values = value => value?.arrayValue?.values || [];
const scalarText = value => String(editScalar(value));
const pathValue = (document, change) => {
    const fields = document.fields;
    if (change.field === 'label') return fields.nombreEntrenamiento;
    if (change.field === 'notes') return fields.notas;
    const exercise = values(fields.ejercicios)[change.exerciseIndex]?.mapValue?.fields || {};
    if (change.field === 'exerciseNotes') return exercise.notasEjercicio;
    if (change.field === 'recordedDurationSeconds') return exercise.duracionRegistradaSegundos;
    const set = values(exercise.sets)[change.setIndex]?.mapValue?.fields || {};
    return change.field === 'weight' ? (set.peso ?? set.weight) : (set.reps ?? set.repeticiones);
};

export function initSavedWorkoutEditor({ service, getOwnerKey, subscribeAuth, root = document }) {
    const dialog = root.querySelector('#saved-workout-editor');
    if (!dialog) return null;
    const form = dialog.querySelector('form');
    const inputs = dialog.querySelector('[data-edit-fields]');
    const status = dialog.querySelector('[data-edit-status]');
    const context = dialog.querySelector('[data-edit-context]');
    const save = dialog.querySelector('[data-edit-save]');
    const cancel = dialog.querySelector('[data-edit-close]');
    const review = dialog.querySelector('[data-edit-review]');
    const discardPending = dialog.querySelector('[data-edit-discard-pending]');
    const discard = dialog.querySelector('[data-edit-discard]');
    const comparison = dialog.querySelector('[data-edit-comparison]');
    const draftText = dialog.querySelector('[data-edit-draft]');
    let state = null;
    let sequence = 0;
    let returnFocus = null;
    let statusKey = 'edit.loading';
    let busy = false;
    let fields = [];
    let lastError = null;
    let discardAction = null;
    const disposers = [];
    const listen = (node, type, callback) => {
        node.addEventListener(type, callback);
        disposers.push(() => node.removeEventListener(type, callback));
    };
    const current = (owner, request) => !!state && getOwnerKey() === owner && sequence === request;
    const changes = () =>
        fields
            .filter(item => item.input.value !== item.initial)
            .map(item => ({ ...item.change, value: item.input.value }));
    const dirty = () => changes().length > 0;
    const setStatus = key => {
        statusKey = key;
        status.textContent = t(key);
    };
    function clearCopy() {
        draftText.value = '';
        draftText.hidden = true;
        delete draftText.dataset.operationId;
    }
    function setBusy(value) {
        busy = value;
        form.setAttribute('aria-busy', String(value));
        inputs.disabled = value || !state?.baseline;
        save.disabled = value || !state?.baseline || state?.blocked === true;
        review.disabled = value;
        discardPending.disabled = value;
        cancel.disabled = value && statusKey === 'edit.saving';
        for (const select of comparison.querySelectorAll('select')) select.disabled = value;
    }
    function labelFor(change) {
        return (
            `${Number.isInteger(change.exerciseIndex) ? `${t('edit.exercise', { number: change.exerciseIndex + 1 })} · ` : ''}` +
            `${Number.isInteger(change.setIndex) ? `${t('edit.set', { number: change.setIndex + 1 })} · ` : ''}${t(`edit.${change.field}`)}`
        );
    }
    function clearErrors() {
        for (const item of fields) {
            item.input.removeAttribute('aria-invalid');
            item.error.textContent = '';
        }
        lastError = null;
    }
    function validation(error, submitted) {
        clearErrors();
        lastError = { error, submitted };
        const change = submitted[error.index];
        const item = change && fields.find(item => changeKey(item.change) === changeKey(change));
        const key =
            error.code === 'limit'
                ? 'edit.limit'
                : error.code === 'unchanged'
                    ? 'edit.unchanged'
                    : change?.field === 'weight'
                        ? 'edit.invalid_weight'
                        : change?.field === 'reps'
                            ? 'edit.invalid_reps'
                            : change?.field === 'recordedDurationSeconds'
                                ? 'edit.invalid_duration'
                                : 'edit.invalid_text';
        setStatus(key);
        if (item) {
            item.error.textContent = t('edit.field_error', { field: labelFor(change), message: t(key) });
            item.input.setAttribute('aria-invalid', 'true');
            item.input.focus();
        } else status.focus();
    }
    function addField(parent, change, baseline, intended) {
        const wrapper = document.createElement('div');
        wrapper.className = 'saved-edit-field';
        const label = document.createElement('label');
        label.textContent = labelFor(change);
        const input = document.createElement(['notes', 'exerciseNotes'].includes(change.field) ? 'textarea' : 'input');
        const id = `saved-edit-field-${fields.length}`;
        input.id = id;
        label.htmlFor = id;
        if (input.tagName === 'INPUT') input.type = 'text';
        if (['weight', 'reps', 'recordedDurationSeconds'].includes(change.field)) {
            input.inputMode = change.field === 'weight' ? 'decimal' : 'numeric';
        }
        input.dataset.editField = change.field;
        if (Number.isInteger(change.exerciseIndex)) input.dataset.exerciseIndex = String(change.exerciseIndex);
        if (Number.isInteger(change.setIndex)) input.dataset.setIndex = String(change.setIndex);
        const initial = scalarText(pathValue(baseline, change));
        input.value = intended?.value ?? initial;
        const error = document.createElement('p');
        error.id = `${id}-error`;
        error.className = 'saved-edit-error';
        input.setAttribute('aria-describedby', error.id);
        wrapper.append(label, input, error);
        parent.append(wrapper);
        fields.push({ change, input, initial, error, label });
    }
    function render(baseline, intended = []) {
        fields = [];
        inputs.replaceChildren();
        clearErrors();
        clearCopy();
        if (!baseline) return;
        const desired = new Map(intended.map(change => [changeKey(change), change]));
        const add = (parent, change) => addField(parent, change, baseline, desired.get(changeKey(change)));
        const raw = baseline.fields;
        context.textContent = t('edit.context', {
            id: state.sessionId,
            date: raw.fecha?.timestampValue || t('edit.unknown'),
            routine: scalarText(raw.routineId ?? raw.rutinaId ?? raw.diaEntrenamiento) || t('edit.unknown'),
        });
        add(inputs, { field: 'label' });
        add(inputs, { field: 'notes' });
        values(raw.ejercicios).forEach((value, exerciseIndex) => {
            const exercise = value.mapValue?.fields;
            if (!exercise) return;
            const section = document.createElement('fieldset');
            const legend = document.createElement('legend');
            legend.textContent =
                scalarText(exercise.nombreEjercicio ?? exercise.nombre) ||
                t('edit.exercise', { number: exerciseIndex + 1 });
            section.append(legend);
            if (exercise.objetivoDuracion) {
                const goal = document.createElement('p');
                goal.dataset.editGoal = scalarText(exercise.objetivoDuracion);
                goal.textContent = t('edit.goal', { value: goal.dataset.editGoal });
                section.append(goal);
            }
            add(section, { field: 'exerciseNotes', exerciseIndex });
            add(section, { field: 'recordedDurationSeconds', exerciseIndex });
            const help = document.createElement('p');
            help.dataset.i18n = 'edit.measurement';
            help.textContent = t('edit.measurement');
            section.append(help);
            values(exercise.sets).forEach((set, setIndex) => {
                if (!set.mapValue?.fields) return;
                const row = document.createElement('div');
                row.className = 'saved-edit-set';
                add(row, { field: 'weight', exerciseIndex, setIndex });
                add(row, { field: 'reps', exerciseIndex, setIndex });
                section.append(row);
            });
            inputs.append(section);
        });
    }
    function confirmDiscard(action) {
        discardAction = action;
        discard.hidden = false;
        discard.querySelector('button').focus();
    }
    function close({ force = false, restoreFocus = true } = {}) {
        // Until queue persistence returns, the only complete draft may still
        // be this form. Keep it reachable if that durable write fails.
        if (!force && busy && statusKey === 'edit.saving') return;
        if (!force && !busy && dirty()) {
            confirmDiscard(() => close({ force: true, restoreFocus }));
            return;
        }
        const sessionId = state?.sessionId;
        ++sequence;
        state = null;
        fields = [];
        inputs.replaceChildren();
        comparison.replaceChildren();
        clearCopy();
        discard.hidden = true;
        discardAction = null;
        if (dialog.open) dialog.close();
        if (restoreFocus) {
            const target = returnFocus?.isConnected
                ? returnFocus
                : [...root.querySelectorAll('button[data-action="edit-session"]')].find(
                    button => button.dataset.sessionId === sessionId
                );
            target?.focus();
        }
    }
    function pendingChanges() {
        const entries = state.drafts || [];
        const byId = new Map(entries.map(entry => [entry.descriptor.payload.operationId, entry]));
        const chain = [];
        const seen = new Set();
        let entry = entries.find(entry => entry.descriptor.payload.operationId === state.operationId);
        while (entry && !seen.has(entry.id)) {
            seen.add(entry.id);
            chain.unshift(entry);
            entry = byId.get(entry.descriptor.payload.predecessorOperationId);
        }
        return [
            ...new Map(
                [...chain.flatMap(entry => entry.descriptor.payload.changes), ...changes()].map(change => [
                    changeKey(change),
                    change,
                ])
            ).values(),
        ];
    }
    function showComparison(baseline, intended) {
        comparison.replaceChildren();
        const table = document.createElement('table');
        const head = document.createElement('tr');
        for (const key of ['edit.field', 'edit.remote', 'edit.local']) {
            const th = document.createElement('th');
            th.textContent = t(key);
            head.append(th);
        }
        table.append(head);
        for (const change of intended) {
            const tr = document.createElement('tr');
            for (const value of [
                labelFor(change),
                baseline ? scalarText(pathValue(baseline, change)) : t('edit.deleted'),
                change.value,
            ]) {
                const td = document.createElement('td');
                td.textContent = String(value);
                tr.append(td);
            }
            table.append(tr);
        }
        comparison.append(table);
        state.comparison = { baseline, intended };
    }
    async function open(sessionId, opener = document.activeElement) {
        close({ force: true, restoreFocus: false });
        returnFocus = opener;
        const request = ++sequence;
        const owner = getOwnerKey();
        if (!owner) return;
        state = { sessionId, owner, baseline: null, blocked: true };
        context.textContent = '';
        review.hidden = true;
        discardPending.hidden = true;
        setStatus('edit.loading');
        setBusy(true);
        dialog.showModal();
        cancel.focus();
        try {
            const result = await service.open(sessionId);
            if (!current(owner, request)) return;
            Object.assign(state, result, { blocked: result.conflict === true || result.deleted === true });
            state.copyContext = { document: result.baseline, operationId: result.operationId, changes: [] };
            render(result.baseline);
            setStatus(
                result.deleted
                    ? 'edit.deleted'
                    : result.conflict
                        ? 'edit.conflict'
                        : result.pending
                            ? 'edit.pending'
                            : 'edit.ready'
            );
            review.hidden = !result.conflict;
            discardPending.hidden = !result.pending;
            const drafts = result.drafts || [];
            if (drafts.length) {
                const select = document.createElement('select');
                select.setAttribute('aria-label', t('edit.drafts'));
                drafts.forEach(entry => {
                    const option = document.createElement('option');
                    option.value = entry.id;
                    option.textContent = entry.descriptor.payload.operationId;
                    select.append(option);
                });
                select.value = result.operationId;
                select.addEventListener('change', () => {
                    const entry = drafts.find(entry => entry.id === select.value);
                    select.value = state.operationId;
                    if (!entry || busy || entry.descriptor.payload.operationId === state.operationId) return;
                    const selectDraft = () => {
                        state.operationId = entry.descriptor.payload.operationId;
                        select.value = entry.id;
                        // Saved branches remain immutable. New typing becomes
                        // a separate patch against this selected raw projection.
                        state.baseline = service.projectDraft(entry.descriptor.payload);
                        state.copyContext = { document: state.baseline, operationId: state.operationId, changes: [] };
                        render(state.baseline);
                        fields[0]?.input.focus();
                    };
                    if (dirty()) confirmDiscard(selectDraft);
                    else selectDraft();
                });
                comparison.append(select);
                const branchHelp = document.createElement('p');
                branchHelp.dataset.i18n = 'edit.branch_help';
                branchHelp.textContent = t('edit.branch_help');
                comparison.append(branchHelp);
            }
            setBusy(false);
            if (fields[0]) fields[0].input.focus();
            else status.focus();
        } catch (error) {
            if (current(owner, request)) {
                setStatus(error.message?.startsWith('Connect once') ? 'edit.offline_raw' : 'edit.error');
                status.focus();
            }
        } finally {
            if (current(owner, request)) setBusy(false);
        }
    }
    listen(form, 'submit', async event => {
        event.preventDefault();
        if (!state?.baseline || busy || state.blocked) return;
        const submitted = changes();
        clearErrors();
        let prepared;
        try {
            prepared = prepareWorkoutPatch(state.baseline, {
                ownerId: service.scope().uid,
                sessionId: state.sessionId,
                operationId: 'edit-validation-operation-000000',
                changes: submitted,
                predecessorOperationId: state.pending ? state.operationId : null,
            });
        } catch (error) {
            validation(error, submitted);
            return;
        }
        const request = sequence;
        const owner = state.owner;
        setStatus('edit.saving');
        setBusy(true);
        try {
            const result = await service.save(state.baseline, state.sessionId, submitted, {
                predecessorOperationId: state.pending ? state.operationId : null,
                supersede: state.supersede || [],
            });
            if (!current(owner, request)) return;
            if (result.status === 'conflict') {
                await open(state.sessionId, returnFocus);
                return;
            }
            state.copyContext = {
                document: applyWorkoutPatch(prepared.baseline, prepared, prepared.ownerId).document,
                operationId: result.operationId,
                changes: [],
            };
            state.baseline = null;
            state.blocked = true;
            fields.forEach(item => {
                item.initial = item.input.value;
            });
            setStatus(result.status === 'applied' ? 'edit.saved' : 'edit.pending');
            setBusy(false);
            cancel.focus();
        } catch {
            if (current(owner, request)) {
                setStatus('edit.error');
                status.focus();
            }
        } finally {
            if (current(owner, request)) setBusy(false);
        }
    });
    listen(cancel, 'click', () => close());
    listen(dialog, 'cancel', event => {
        event.preventDefault();
        close();
    });
    listen(discard.querySelector('[data-edit-keep]'), 'click', () => {
        discard.hidden = true;
        discardAction = null;
        fields[0]?.input.focus();
    });
    listen(discard.querySelector('[data-edit-confirm-discard]'), 'click', () => {
        const action = discardAction;
        discardAction = null;
        discard.hidden = true;
        action?.();
    });
    listen(review, 'click', async () => {
        if (!state || busy) return;
        const owner = state.owner;
        const request = sequence;
        const intended = pendingChanges();
        setBusy(true);
        setStatus('edit.loading');
        try {
            const result = await service.reviewConflict(state.sessionId, { operationId: state.operationId });
            if (!current(owner, request)) return;
            state.copyContext = {
                document: result.deleted ? state.baseline : result.baseline,
                operationId: state.operationId,
                changes: result.deleted ? intended : [],
            };
            clearCopy();
            showComparison(result.baseline, intended);
            Object.assign(state, result, { pending: false, operationId: null, blocked: result.deleted });
            if (!result.deleted) render(result.baseline, intended);
            setStatus(result.deleted ? 'edit.deleted' : 'edit.reviewed');
            review.hidden = true;
            status.focus();
        } catch {
            if (current(owner, request)) {
                setStatus('edit.error');
                status.focus();
            }
        } finally {
            if (current(owner, request)) setBusy(false);
        }
    });
    listen(discardPending, 'click', async () => {
        if (!state || busy) return;
        const request = sequence;
        const owner = state.owner;
        setBusy(true);
        try {
            await service.discardPending(state.sessionId);
            if (!current(owner, request)) return;
            state.baseline = null;
            fields.forEach(item => {
                item.initial = item.input.value;
            });
            state.blocked = true;
            setStatus('edit.discarded');
            discardPending.hidden = true;
            review.hidden = true;
            cancel.focus();
        } catch {
            if (current(owner, request)) setStatus('edit.error');
        } finally {
            if (current(owner, request)) setBusy(false);
        }
    });
    listen(dialog.querySelector('[data-edit-copy]'), 'click', () => {
        const snapshot = state?.copyContext;
        if (!snapshot?.document) return;
        const intended = state.baseline ? changes() : snapshot.changes;
        const document = encodeEditDocument(snapshot.document);
        draftText.value = JSON.stringify(
            intended.length
                ? { document, changes: intended, sourceOperationId: snapshot.operationId ?? null }
                : document,
            null,
            2
        );
        draftText.dataset.operationId = snapshot.operationId || '';
        draftText.hidden = false;
        draftText.focus();
        draftText.select();
        setStatus('edit.copy_help');
    });
    listen(inputs, 'input', clearCopy);
    disposers.push(subscribeAuth(() => close({ force: true, restoreFocus: false })));
    disposers.push(
        onLanguageChange(() => {
            applyTranslations(dialog);
            setStatus(statusKey);
            for (const item of fields) item.label.textContent = labelFor(item.change);
            for (const goal of dialog.querySelectorAll('[data-edit-goal]')) {
                goal.textContent = t('edit.goal', { value: goal.dataset.editGoal });
            }
            for (const select of comparison.querySelectorAll('select')) {
                select.setAttribute('aria-label', t('edit.drafts'));
            }
            if (state?.baseline) {
                const raw = state.baseline.fields;
                context.textContent = t('edit.context', {
                    id: state.sessionId,
                    date: raw.fecha?.timestampValue || t('edit.unknown'),
                    routine: scalarText(raw.routineId ?? raw.rutinaId ?? raw.diaEntrenamiento) || t('edit.unknown'),
                });
            }
            if (lastError) validation(lastError.error, lastError.submitted);
            if (state?.comparison) showComparison(state.comparison.baseline, state.comparison.intended);
        })
    );
    return {
        open,
        close,
        destroy() {
            close({ force: true });
            disposers.forEach(dispose => dispose?.());
        },
    };
}
