/**
 * Session Manager module
 * Handles session storage, form data collection, and session saving
 */

import { db } from '../firebase-config.js';
import { Timestamp } from 'https://www.gstatic.com/firebasejs/11.6.1/firebase-firestore.js';
import { getCurrentUser } from '../auth.js';
import { showView, sessionElements, dashboardElements, showLoading, hideLoading, renderSessionView } from '../ui.js';
import { logger } from '../utils/logger.js';
import { toast } from '../utils/notifications.js';
import { clearTimerData } from '../timer.js';
import { invalidateProgressCache } from '../progress.js';
import { offlineManager } from '../utils/offline-manager.js';
import { registerSessionMutationListener, publishSessionMutation } from '../utils/session-mutations.js';
import { writeSessionDocument } from '../utils/session-store.js';
import { captureAccountScope, isAccountScopeCurrent } from '../utils/account-scope.js';
import { calendarNow } from '../utils/calendar-clock.js';
import { createSecureId } from '../utils/secure-id.js';
import { stableOutboxJson, validOutboxId } from '../utils/outbox-order.js';
import { normalizeExecutionMode } from '../utils/execution-mode.js';
import { normalizeLoadType, resolveExerciseLoadType } from '../utils/load-type.js';
import { saveSessionVariantOverrides } from '../utils/session-variant-overrides.js';
import { getLastKnownBodyweight, saveLastKnownBodyweight, computeBodyweightTotalLoad } from '../utils/bodyweight.js';
import { LIMITS, getValidationMessage, validateReps, validateUserWeight, validateWeight } from '../utils/validation.js';
import { setInputValidationState } from '../utils/input-validation.js';
import { parseDecimalInput, parseIntegerInput } from '../utils/numeric-input.js';
import { normalizeQuickLogPayload, buildQuickLogSessionModel } from '../utils/quick-log.js';
import { t } from '../i18n.js';

// Constants
const IN_PROGRESS_SESSION_KEY = 'gymTracker_inProgressSession';

// State
let currentRoutineForSession = null;
let sessionCaptureGeneration = 0;
let activeCapture = null;
let resumeRequestId = 0;
let captureStartRequestId = 0;
const savingSessions = new Set();
const savingQuickLogs = new Set();


function normalizeSessionIdentity(value) {
    if (typeof value !== 'string') {
        return null;
    }

    const normalized = value.trim();
    if (!normalized || normalized.includes('/') || normalized.length > 1500) {
        return null;
    }

    return normalized;
}

export function createPersistedSessionId() {
    return createSecureId('session');
}

export function registerSessionPersistenceListener(listener) {
    return registerSessionMutationListener(listener);
}

async function notifySessionPersisted(detail, mutation) {
    try {
        await invalidateProgressCache(detail.userId, { durable: false });
        await publishSessionMutation(detail, mutation);
    } catch (error) { logger.warn('Session accepted; surface refresh deferred:', error); }
}

function collectSessionVariantOverridesFromDom(
    routine = currentRoutineForSession,
    exerciseListRoot = sessionElements.exerciseList
) {
    if (!routine?.id || !exerciseListRoot) {
        return [];
    }

    const overrides = [];
    const exerciseBlocks = exerciseListRoot.querySelectorAll('.exercise-block');

    exerciseBlocks.forEach(block => {
        const exerciseIndex = parseInt(block.dataset.exerciseIndex, 10);
        if (Number.isNaN(exerciseIndex)) {
            return;
        }

        const routineExercise = routine.exercises?.[exerciseIndex];
        if (!routineExercise || routineExercise.type !== 'strength') {
            return;
        }

        const executionModeInput = block.querySelector('select[name="session-execution-mode"]');
        const loadTypeInput = block.querySelector('select[name="session-load-type"]');

        overrides.push({
            routineId: routine.id,
            exerciseName: routineExercise.name,
            executionMode: normalizeExecutionMode(
                executionModeInput?.value ?? block.dataset.executionMode ?? routineExercise.executionMode
            ),
            loadType: normalizeLoadType(
                loadTypeInput?.value ?? block.dataset.loadType ?? resolveExerciseLoadType(routineExercise)
            ),
        });
    });

    return overrides;
}

function buildSessionQueuePayload(userId, sessionData, sessionId = null) {
    const { fecha, ...rest } = sessionData;
    const fechaIso = fecha?.toDate?.()?.toISOString?.() || new Date().toISOString();
    const normalizedSessionId = normalizeSessionIdentity(sessionId || sessionData?.sessionId);

    const payload = {
        userId,
        sessionData: {
            ...rest,
            fechaIso,
        },
    };

    if (normalizedSessionId) {
        payload.sessionId = normalizedSessionId;
    }

    return payload;
}

function resolveQueuedSessionId(payload) {
    return normalizeSessionIdentity(payload?.sessionId || payload?.sessionData?.sessionId);
}

function legacyQueuedSessionId(payload) {
    let hash = 2166136261;
    const source = JSON.stringify(payload);
    for (let index = 0; index < source.length; index++) hash = Math.imul(hash ^ source.charCodeAt(index), 16777619);
    return `legacy-session-${(hash >>> 0).toString(16)}`;
}

function validateQueuedSessionNumericFields(sessionData) {
    const userWeightResult = parseDecimalInput(sessionData?.pesoUsuario, {
        min: LIMITS.USER_WEIGHT.min,
        max: LIMITS.USER_WEIGHT.max,
        maxFractionDigits: null,
        roundTo: null,
    });
    if (!userWeightResult.isValid) {
        throw new Error('Invalid queued user bodyweight value');
    }

    const exercises = Array.isArray(sessionData?.ejercicios) ? sessionData.ejercicios : [];
    exercises.forEach(exercise => {
        if (exercise?.tipoEjercicio !== 'strength' || !Array.isArray(exercise.sets)) {
            return;
        }

        const loadType = resolveExerciseLoadType(exercise);
        exercise.sets.forEach(set => {
            const weightResult = parseDecimalInput(set?.peso ?? set?.weight, {
                allowSign: loadType === 'bodyweight',
                min: loadType === 'bodyweight' ? -LIMITS.WEIGHT.max : LIMITS.WEIGHT.min,
                max: LIMITS.WEIGHT.max,
                maxFractionDigits: null,
                roundTo: null,
            });
            if (!weightResult.isValid) {
                throw new Error('Invalid queued set weight value');
            }

            const repsResult = parseIntegerInput(set?.reps ?? set?.repeticiones, {
                min: LIMITS.REPS.min,
                max: LIMITS.REPS.max,
            });
            if (!repsResult.isValid) {
                throw new Error('Invalid queued set repetition value');
            }
        });
    });
}

function buildSessionFromQueuePayload(payload) {
    if (!payload?.sessionData) return null;

    const { fechaIso, ...rest } = payload.sessionData;
    validateQueuedSessionNumericFields(rest);
    const parsedDate = fechaIso ? new Date(fechaIso) : new Date();
    const safeDate = Number.isNaN(parsedDate.getTime()) ? new Date() : parsedDate;

    return {
        ...rest,
        fecha: Timestamp.fromDate(safeDate),
    };
}

async function persistSessionDocument(userId, sessionId, sessionData) {
    return writeSessionDocument(db, userId, sessionId, sessionData);
}

offlineManager.registerOperationHandler('session.save', async payload => {
    const hydratedSession = buildSessionFromQueuePayload(payload);
    if (!hydratedSession || !payload?.userId) {
        throw new Error('Invalid queued session payload');
    }

    const sessionId = resolveQueuedSessionId(payload) || legacyQueuedSessionId(payload);
    const mutation = await persistSessionDocument(payload.userId, sessionId, hydratedSession);
    await notifySessionPersisted({
        userId: payload.userId,
        sessionId,
        source: 'session',
        replayed: true
    }, mutation);
});

offlineManager.registerOperationHandler('quicklog.save', async payload => {
    const hydratedSession = buildSessionFromQueuePayload(payload);
    if (!hydratedSession || !payload?.userId) {
        throw new Error('Invalid queued quick-log payload');
    }

    const sessionId = resolveQueuedSessionId(payload) || legacyQueuedSessionId(payload);
    const mutation = await persistSessionDocument(payload.userId, sessionId, hydratedSession);
    await notifySessionPersisted({
        userId: payload.userId,
        sessionId,
        source: 'quick_log',
        replayed: true
    }, mutation);
});

/**
 * Saves a session in progress to localStorage
 * @param {string|Object} routineIdOrSnapshot - The routine ID or a full snapshot object
 * @param {Object} data - The session data to save
 */
function draftKey(userId) { return `${IN_PROGRESS_SESSION_KEY}:${encodeURIComponent(userId)}`; }

function readDraft(key, strict = false) {
    try { const value = localStorage.getItem(key); return value ? JSON.parse(value) : null; }
    catch (error) { if (strict) throw error; logger.warn('Could not parse saved workout draft:', error); return null; }
}

export function saveInProgressSession(routineIdOrSnapshot, data, { restoring = false } = {}) {
    const userId = getCurrentUser()?.uid;
    const snapshot = routineIdOrSnapshot && typeof routineIdOrSnapshot === 'object' && data === undefined
        ? routineIdOrSnapshot : { routineId: routineIdOrSnapshot, data };
    if (!userId || (snapshot.ownerId && snapshot.ownerId !== userId)) return false;
    const sessionToStore = { routineId: snapshot.routineId ?? null, data: snapshot.data ?? {}, timestamp: snapshot.timestamp ?? Date.now() };
    if (restoring && !snapshot.ownerId) {
        // Legacy update backups have no provable owner. Keep the legacy record
        // recoverable, without silently assigning it to whoever next signs in.
        const existing = readDraft(IN_PROGRESS_SESSION_KEY);
        if (!existing) localStorage.setItem(IN_PROGRESS_SESSION_KEY, JSON.stringify(sessionToStore));
        return !existing || !existing.ownerId;
    }
    sessionToStore.ownerId = userId;
    const capture = activeCapture?.ownerId === userId && currentRoutineForSession?.id === sessionToStore.routineId ? activeCapture : null;
    const captureId = snapshot.captureId ?? capture?.captureId;
    const submission = Object.hasOwn(snapshot, 'submission') ? snapshot.submission : capture?.submission;
    if (captureId) sessionToStore.captureId = captureId;
    if (submission) sessionToStore.submission = submission;
    const serialized = JSON.stringify(sessionToStore);
    localStorage.setItem(draftKey(userId), serialized);
    // Compatibility mirror used by retained PWA shells. Its owner is mandatory.
    localStorage.setItem(IN_PROGRESS_SESSION_KEY, serialized);
    if (localStorage.getItem(draftKey(userId)) !== serialized || localStorage.getItem(IN_PROGRESS_SESSION_KEY) !== serialized) {
        throw new Error('Capture identity could not be verified in both draft slots');
    }
    return true;
}

function readOwnedDraft({ verifiedRoutines = [], strict = false } = {}) {
    const userId = getCurrentUser()?.uid;
    if (!userId) return null;
    const primary = readDraft(draftKey(userId), strict);
    if (primary?.ownerId === userId) return primary;
    const legacy = readDraft(IN_PROGRESS_SESSION_KEY, strict);
    if (!legacy || (legacy.ownerId && legacy.ownerId !== userId)) return null;
    if (legacy.ownerId === userId) return legacy;
    // Only offer a legacy draft for a routine fetched for this account. No set
    // values are rendered or adopted until the user explicitly presses Resume.
    if (verifiedRoutines.some(routine => routine.id === legacy.routineId)) return { ...legacy, legacyOwnerUnverified: true };
    return null;
}

function captureRelation(snapshot, userId) {
    const entries = new Map([
        ...(offlineManager.knownIntents || []), ...(offlineManager.retiredIntents || []),
        ...(offlineManager.pendingOperations || []).map(entry => [entry.id, entry]),
    ]);
    return [...entries.values()].find(entry => entry.descriptor?.type === 'session.save'
        && entry.descriptor.payload?.userId === userId && entry.descriptor.payload.sessionId === snapshot.captureId
        && !(offlineManager.acknowledgementOutcomes?.get(entry.id) === 'cancelled'
            && !offlineManager.knownIntents?.has(entry.id) && !offlineManager.unknownIds?.has(entry.id)
            && !(offlineManager.pendingOperations || []).some(pending => pending.id === entry.id))
        && !['cancelled', 'resolved'].includes(offlineManager.acknowledged?.get(entry.id))) || null;
}

function hasDurableCaptureRelation(entry) {
    return !!entry && offlineManager.knownIntents?.has(entry.id)
        && !offlineManager.stagedIds?.has(entry.id) && !offlineManager.unknownIds?.has(entry.id);
}

// Synchronous PWA backup readers preserve identity/write-ahead metadata. Resume
// entry points must additionally await reconcileInProgressSession before use.
export function loadInProgressSession(options = {}) {
    const snapshot = readOwnedDraft(options);
    return snapshot?.captureId && captureRelation(snapshot, getCurrentUser()?.uid) ? null : snapshot;
}

function validateCaptureDraft(snapshot, userId) {
    if (Object.hasOwn(snapshot, 'captureId') && (!snapshot.captureId || normalizeSessionIdentity(snapshot.captureId) !== snapshot.captureId)) throw new Error('Invalid capture identity');
    const submission = snapshot.submission;
    if (!submission) return;
    if (!snapshot.captureId || !validOutboxId(submission.queueId) || submission.payload?.userId !== userId
        || submission.payload.sessionId !== snapshot.captureId || submission.payload.sessionData?.sessionId !== snapshot.captureId
        || submission.payload.sessionData.routineId !== snapshot.routineId
        || !buildSessionFromQueuePayload(submission.payload)) throw new Error('Invalid capture submission identity');
    const existing = offlineManager.knownIntents?.get(submission.queueId)
        || offlineManager.retiredIntents?.get(submission.queueId)
        || offlineManager.pendingOperations?.find(entry => entry.id === submission.queueId);
    if (existing && (existing.descriptor?.type !== 'session.save'
        || stableOutboxJson(existing.descriptor.payload) !== stableOutboxJson(submission.payload))) throw new Error('Conflicting capture submission');
}

export async function reconcileInProgressSession(options = {}) {
    const userId = getCurrentUser()?.uid;
    if (!userId) return null;
    const scope = captureAccountScope(userId, { mutations: false });
    await offlineManager.restorePersistedQueue();
    if (!isAccountScopeCurrent(scope, getCurrentUser()?.uid)) return null;
    const snapshot = readOwnedDraft({ ...options, strict: true });
    if (!snapshot) return null;
    validateCaptureDraft(snapshot, userId);
    if (snapshot.captureId && hasDurableCaptureRelation(captureRelation(snapshot, userId))) {
        try { clearInProgressSession(userId, { captureId: snapshot.captureId }); }
        catch (error) { logger.warn('Consumed capture draft cleanup deferred:', error); }
        return null;
    }
    if (snapshot.submission && ['cancelled', 'resolved'].includes(offlineManager.acknowledged.get(snapshot.submission.queueId))) {
        return { ...snapshot, submission: null };
    }
    return snapshot;
}

function retireLegacyUpdateBackup(snapshot, userId) {
    const key = 'gym-tracker-backup-session';
    const backup = readDraft(key, true);
    if (backup && !backup.captureId && (!backup.ownerId || backup.ownerId === userId) && backup.routineId === snapshot.routineId) {
        // The old PWA backup has no link to an immutable capture. Retire this
        // superseded same-routine recovery slot before any enqueue/RPC, or fail.
        localStorage.removeItem(key);
        if (localStorage.getItem(key) !== null) throw new Error('Legacy capture backup could not be retired');
    }
}

function persistCaptureDraft(snapshot, userId) {
    if (saveInProgressSession({ ...snapshot, ownerId: userId }) !== true) throw new Error('Capture draft owner changed');
    retireLegacyUpdateBackup(snapshot, userId);
}

function lockSubmittedCapture(locked) {
    for (const input of sessionElements.form.querySelectorAll('input, textarea, select, .timer-button')) input.disabled = locked;
}

function submittedCaptureFormValues() {
    const controls = sessionElements.form.querySelectorAll('#user-weight, input[name^="weight-"], input[name^="reps-"], textarea[name^="notes-"], select[name="session-execution-mode"], select[name="session-load-type"]');
    return stableOutboxJson([...controls].map(input => [input.name || input.id, input.value]));
}

export function clearInProgressSession(userId = getCurrentUser()?.uid, { captureId = null } = {}) {
    if (!userId) return;
    let failure;
    for (const key of [draftKey(userId), IN_PROGRESS_SESSION_KEY]) {
        const snapshot = readDraft(key);
        if (key === IN_PROGRESS_SESSION_KEY && snapshot?.ownerId !== userId) continue;
        if (captureId && snapshot?.captureId !== captureId) continue;
        try { localStorage.removeItem(key); } catch (error) { failure ||= error; }
    }
    if (failure) throw failure;
}

/**
 * Gets the current routine being used for the active session
 * @returns {Object|null} The current routine or null
 */
export function getCurrentRoutineForSession() {
    return currentRoutineForSession;
}

/**
 * Sets the current routine for the session
 * @param {Object|null} routine - The routine to set
 */
export function setCurrentRoutineForSession(routine, snapshot = null) {
    ++sessionCaptureGeneration;
    currentRoutineForSession = routine;
    activeCapture = routine ? { ownerId: getCurrentUser()?.uid, captureId: snapshot?.captureId || createPersistedSessionId(),
        timestamp: snapshot?.timestamp ?? Date.now(), submission: snapshot?.submission || null } : null;
}

function buildFieldValidationError(input, fieldType, result, options = {}) {
    return {
        fieldId: input?.id || null,
        fieldName: input?.name || null,
        fieldType,
        result,
        options,
        message: getValidationMessage(result, fieldType, options),
    };
}

function findValidationInput(error) {
    if (!error) {
        return null;
    }

    if (error.fieldId) {
        const byId = document.getElementById(error.fieldId);
        if (byId) {
            return byId;
        }
    }

    if (error.fieldName && sessionElements.exerciseList) {
        return (
            Array.from(sessionElements.exerciseList.querySelectorAll('input')).find(
                input => input.name === error.fieldName
            ) || null
        );
    }

    return null;
}

function clearSessionInputValidationStates() {
    const inputs = sessionElements.exerciseList?.querySelectorAll('input[aria-invalid="true"]') || [];
    inputs.forEach(input => setInputValidationState(input, { isValid: true }));
}

function applySessionValidationErrors(validation) {
    clearSessionInputValidationStates();

    const errors = Array.isArray(validation?.errors) ? validation.errors : [];
    errors.forEach(error => {
        const input = findValidationInput(error);
        if (input) {
            setInputValidationState(input, {
                isValid: false,
                message: error.message,
            });
        }
    });

    const firstInvalidInput = errors.map(findValidationInput).find(Boolean);
    if (firstInvalidInput && typeof firstInvalidInput.focus === 'function') {
        firstInvalidInput.focus();
    }
}

/**
 * Collects form data from the current session
 * @param {Object} options - Collection options.
 * @param {boolean} [options.includeEmptyExercises=false] - Include exercises even when they have no sets/notes.
 * @returns {Object} The session data from the form
 */
export function getSessionFormData(options = {}) {
    const { includeEmptyExercises = false } = options;

    if (!currentRoutineForSession) return {};

    // Keep invalid or incomplete text in the in-progress snapshot, but only
    // expose normalized numbers when the value is valid for persistence.
    const userWeightInput = document.getElementById('user-weight');
    const userWeightValue = userWeightInput ? userWeightInput.value : '';
    const userWeightResult = validateUserWeight(userWeightValue);
    const validationErrors = [];

    if (userWeightValue && !userWeightResult.isValid) {
        validationErrors.push(
            buildFieldValidationError(userWeightInput, 'userWeight', userWeightResult, {
                min: LIMITS.USER_WEIGHT.min,
                max: LIMITS.USER_WEIGHT.max,
            })
        );
    }

    const pesoUsuario = userWeightValue
        ? userWeightResult.isValid
            ? userWeightResult.value
            : userWeightResult.normalized
        : null;

    const sessionData = {
        ejercicios: [],
        pesoUsuario,
        validation: {
            isValid: true,
            errors: validationErrors,
        },
    };

    const currentUser = getCurrentUser();
    const fallbackBodyweight = getLastKnownBodyweight(currentUser?.uid);
    const effectiveBodyweight = userWeightResult.isValid ? (userWeightResult.value ?? fallbackBodyweight) : null;

    const exerciseBlocks = sessionElements.exerciseList.querySelectorAll('.exercise-block');
    exerciseBlocks.forEach(block => {
        const exerciseIndex = parseInt(block.dataset.exerciseIndex, 10);
        if (Number.isNaN(exerciseIndex)) {
            return;
        }

        const exerciseFromRoutine = currentRoutineForSession.exercises?.[exerciseIndex];
        if (!exerciseFromRoutine) {
            return;
        }

        const exerciseEntry = {
            nombreEjercicio: exerciseFromRoutine.name,
            tipoEjercicio: exerciseFromRoutine.type,
            // Optional legacy goals stay absent. Passing undefined to the SDK
            // rejects the first online write, while the durable JSON omits it.
            ...(exerciseFromRoutine.sets === undefined ? {} : { objetivoSets: exerciseFromRoutine.sets }),
            ...(exerciseFromRoutine.reps === undefined ? {} : { objetivoReps: exerciseFromRoutine.reps }),
            ...(exerciseFromRoutine.duration === undefined ? {} : { objetivoDuracion: exerciseFromRoutine.duration }),
            sets: [],
            notasEjercicio: block.querySelector(`textarea[name="notes-${exerciseIndex}"]`)?.value.trim() || '',
        };

        let shouldIncludeExercise = exerciseEntry.notasEjercicio.length > 0;

        if (exerciseFromRoutine.type === 'strength') {
            const executionModeInput = block.querySelector('select[name="session-execution-mode"]');
            const loadTypeInput = block.querySelector('select[name="session-load-type"]');

            exerciseEntry.modoEjecucion = normalizeExecutionMode(
                executionModeInput?.value ?? block.dataset.executionMode ?? exerciseFromRoutine.executionMode
            );
            exerciseEntry.tipoCarga = normalizeLoadType(
                loadTypeInput?.value ?? block.dataset.loadType ?? resolveExerciseLoadType(exerciseFromRoutine)
            );
            const setRows = block.querySelectorAll('.set-row');
            setRows.forEach((row, setIndex) => {
                const weightInput = row.querySelector(`input[name="weight-${exerciseIndex}-${setIndex}"]`);
                const repsInput = row.querySelector(`input[name="reps-${exerciseIndex}-${setIndex}"]`);

                const weightValue = weightInput?.value || '';
                const repsValue = repsInput?.value || '';

                if (!weightValue && !repsValue) {
                    return;
                }

                const allowSignedLoad = exerciseEntry.tipoCarga === 'bodyweight';
                const weightLimits = {
                    min: allowSignedLoad ? -LIMITS.WEIGHT.max : LIMITS.WEIGHT.min,
                    max: LIMITS.WEIGHT.max,
                };
                const weightResult = validateWeight(weightValue, {
                    allowSigned: allowSignedLoad,
                    ...weightLimits,
                });
                const repsResult = validateReps(repsValue);

                if (weightValue && !weightResult.isValid) {
                    validationErrors.push(buildFieldValidationError(weightInput, 'weight', weightResult, weightLimits));
                }

                if (repsValue && !repsResult.isValid) {
                    validationErrors.push(
                        buildFieldValidationError(repsInput, 'reps', repsResult, {
                            min: LIMITS.REPS.min,
                            max: LIMITS.REPS.max,
                        })
                    );
                }

                const setEntry = {
                    peso: weightValue ? (weightResult.isValid ? weightResult.value : weightResult.normalized) : 0,
                    reps: repsValue ? (repsResult.isValid ? repsResult.value : repsResult.normalized) : 0,
                    tiempoDescanso:
                        document.getElementById(`timer-display-${exerciseIndex}-${setIndex}`)?.textContent || '00:00',
                };

                if (exerciseEntry.tipoCarga === 'bodyweight' && weightResult.isValid && effectiveBodyweight !== null) {
                    const totalLoad = computeBodyweightTotalLoad(setEntry.peso, effectiveBodyweight);
                    if (totalLoad !== null) {
                        setEntry.pesoTotal = totalLoad;
                    }
                }

                exerciseEntry.sets.push(setEntry);
            });

            shouldIncludeExercise = shouldIncludeExercise || exerciseEntry.sets.length > 0;
        }

        if (includeEmptyExercises || shouldIncludeExercise) {
            sessionData.ejercicios.push(exerciseEntry);
        }
    });

    sessionData.validation = {
        isValid: validationErrors.length === 0,
        errors: validationErrors,
    };

    return sessionData;
}

/**
 * Saves the current session to Firestore
 * @param {Function} onSuccess - Callback on successful save
 */
export async function saveSessionData(onSuccess) {
    const user = getCurrentUser();
    const captureGeneration = sessionCaptureGeneration;
    const scope = user ? captureAccountScope(user.uid, { mutations: false }) : null;
    const isCurrent = () => captureGeneration === sessionCaptureGeneration && isAccountScopeCurrent(scope, getCurrentUser()?.uid);
    if (!currentRoutineForSession || !user) {
        toast.error(t('session.no_active_routine'));
        return;
    }

    const saveKey = `${user.uid}:${scope.generation}:${captureGeneration}`;
    if (savingSessions.has(saveKey)) {
        toast.info(t('session.saved_busy'));
        return;
    }

    const captureState = activeCapture;
    let submittedSessionData = null;
    if (captureState?.submission) {
        if (captureState.lockedForm && captureState.lockedForm !== submittedCaptureFormValues()) {
            toast.error(t('session.retry_original'));
            return { ok: false, reason: 'immutable-submission' };
        }
        try {
            validateCaptureDraft({ routineId: currentRoutineForSession.id, captureId: captureState.captureId, submission: captureState.submission }, user.uid);
            submittedSessionData = buildSessionFromQueuePayload(captureState.submission.payload);
            if (!submittedSessionData) throw new Error('Invalid original capture submission');
        } catch (error) {
            logger.warn('Original capture submission could not be verified:', error);
            toast.error(t('session.save_error'));
            return { ok: false, reason: 'invalid-submission' };
        }
    }
    // A prepared submission is a retry of its immutable body, not a fresh form
    // capture. The routine may have changed during reauthentication, including
    // goals, exercise type or load rules. Its disabled controls cannot replace
    // the original payload or make that previously validated attempt invalid.
    const sessionDataFromForm = submittedSessionData ? {
        ejercicios: submittedSessionData.ejercicios, pesoUsuario: submittedSessionData.pesoUsuario ?? null,
        validation: { isValid: true },
    } : getSessionFormData();
    if (!sessionDataFromForm.validation?.isValid) {
        applySessionValidationErrors(sessionDataFromForm.validation);
        toast.warning(t('session.invalid_inputs'));
        return;
    }

    if (sessionDataFromForm.ejercicios.length === 0) {
        toast.warning(t('session.save_no_data'));
        return;
    }

    const sessionVariantOverrides = submittedSessionData ? null : collectSessionVariantOverridesFromDom(currentRoutineForSession);
    const sessionId = captureState.captureId;
    const finalSessionData = submittedSessionData || {
        sessionId,
        fecha: Timestamp.fromDate(calendarNow()),
        routineId: currentRoutineForSession.id,
        nombreEntrenamiento: currentRoutineForSession.name,
        userId: user.uid,
        ejercicios: sessionDataFromForm.ejercicios,
        pesoUsuario: sessionDataFromForm.pesoUsuario ?? null,
    };

    showLoading(sessionElements.saveBtn, t('common.saving'));
    savingSessions.add(saveKey);

    const finishCapture = queued => {
        if (!isCurrent()) return;
        // Acceptance transfers this capture to its immutable queue/server ID.
        // Make it terminal before any fallible local cleanup or observer runs.
        currentRoutineForSession = null;
        for (const cleanup of [
            () => saveLastKnownBodyweight(user.uid, finalSessionData.pesoUsuario),
            () => sessionElements.form.reset(),
            () => {
                // An unconfirmed journal append may never have committed. Its
                // write-ahead draft is still the durable retry source after a
                // cold restart; RAM staging alone cannot consume that source.
                if (!queued || hasDurableCaptureRelation(captureRelation({ captureId: sessionId }, user.uid))) {
                    clearInProgressSession(user.uid, { captureId: sessionId });
                }
            },
            () => clearTimerData(),
            () => showView('dashboard'),
            () => queued ? toast.info(t('session.saved_queued')) : toast.success(t('session.saved_success')),
        ]) {
            if (!isCurrent()) break;
            try { cleanup(); } catch (error) { logger.warn('Session accepted; local cleanup deferred:', error); }
        }
    };

    try {
        await offlineManager.restorePersistedQueue();
        if (!isCurrent()) return { ok: false, reason: 'owner-changed' };
        if (captureState.submission) validateCaptureDraft({ routineId: currentRoutineForSession.id, captureId: sessionId, submission: captureState.submission }, user.uid);
        const relation = captureRelation({ captureId: sessionId }, user.uid);
        if (hasDurableCaptureRelation(relation)) {
            const queued = offlineManager.acknowledged.get(relation.id) !== 'accepted';
            finishCapture(queued);
            return { ok: true, queued, sessionId };
        }
        if (captureState.submission && ['cancelled', 'resolved'].includes(offlineManager.acknowledged.get(captureState.submission.queueId))) {
            captureState.submission = null;
            captureState.lockedForm = null;
        }
        captureState.submission ||= { queueId: createSecureId('capture-save'), payload: buildSessionQueuePayload(user.uid, finalSessionData, sessionId) };
        captureState.lockedForm ||= submittedCaptureFormValues();
        const snapshot = { ownerId: user.uid, routineId: currentRoutineForSession.id, data: sessionDataFromForm,
            timestamp: captureState.timestamp, captureId: sessionId, submission: captureState.submission };
        // Every recoverable draft slot must carry the immutable relation before
        // any journal append or RPC. A partial local write is not acceptance.
        persistCaptureDraft(snapshot, user.uid);
        lockSubmittedCapture(true);
        try {
            if (sessionVariantOverrides) saveSessionVariantOverrides(user.uid, sessionVariantOverrides);
        } catch (overridesError) {
            logger.warn('Could not persist session variant overrides:', overridesError);
        }

        const saveOperation = () => persistSessionDocument(user.uid, sessionId, finalSessionData);

        const mutation = await offlineManager.executeWithOfflineHandling(saveOperation, t('session.saved_when_online'), true, {
            type: 'session.save',
            payload: captureState.submission.payload,
        }, { id: captureState.submission.queueId });

        finishCapture(false);
        await notifySessionPersisted({ userId: user.uid, sessionId, source: 'session', replayed: false }, mutation);
        if (isCurrent() && typeof onSuccess === 'function') {
            try { onSuccess(); } catch (error) { logger.warn('Session accepted; success callback failed:', error); }
        }
        return { ok: true, queued: false, sessionId };
    } catch (error) {
        if (error.code === 'sync/queued') {
            // Retained intent/unknown acknowledgement is not a server-persisted
            // event and must not invoke the online success callback.
            finishCapture(true);
            return { ok: true, queued: true, sessionId };
        }
        if (!isCurrent()) return;
        if (error.provenNotCommitted === true) {
            captureState.submission = null;
            captureState.lockedForm = null;
            try { saveInProgressSession({ routineId: currentRoutineForSession.id, data: sessionDataFromForm,
                timestamp: captureState.timestamp, captureId: sessionId, submission: null }); }
            catch (cleanupError) { logger.warn('Aborted capture marker cleanup deferred:', cleanupError); }
        }
        lockSubmittedCapture(!!captureState.submission);
        logger.error('Error adding document:', error);

        if (error.message?.startsWith('Offline:')) {
            toast.info(t('session.saved_queued'));
        } else {
            toast.error(t('session.save_error'));

            // Load diagnostics on Firestore errors
            if (error.message?.includes('Failed to fetch') || error.message?.includes('ERR_BLOCKED_BY_CLIENT')) {
                const { loadFirebaseDiagnostics } = await import('../utils/firebase-diagnostics-loader.js');
                loadFirebaseDiagnostics();
            }
        }
    } finally {
        if (isCurrent()) hideLoading(sessionElements.saveBtn);
        savingSessions.delete(saveKey);
    }
}

/**
 * Saves a quick-log entry to Firestore.
 * @param {Object} quickLogInput - Input payload from dashboard quick-log form.
 * @param {Function} onSuccess - Optional callback after successful online save.
 * @param {Object} options - UI options.
 * @param {HTMLElement|null} options.triggerButton - Optional button to show loading state.
 * @returns {Promise<Object>} Result object with save status.
 */
export async function saveQuickLogEntry(quickLogInput = {}, onSuccess, options = {}) {
    const user = getCurrentUser();
    const scope = user ? captureAccountScope(user.uid, { mutations: false }) : null;
    const isCurrent = () => isAccountScopeCurrent(scope, getCurrentUser()?.uid);
    if (!user) {
        toast.error(t('quicklog.must_login'));
        return { ok: false, reason: 'unauthenticated' };
    }

    const saveKey = `${user.uid}:${scope.generation}`;
    if (savingQuickLogs.has(saveKey)) {
        toast.info(t('quicklog.busy'));
        return { ok: false, reason: 'busy' };
    }

    const normalizedResult = normalizeQuickLogPayload(quickLogInput, { now: calendarNow() });
    if (!normalizedResult.isValid || !normalizedResult.value) {
        toast.warning(t('quicklog.validation_notes'));
        return { ok: false, reason: 'validation' };
    }

    const sessionId = createPersistedSessionId();
    const finalQuickLogData = {
        ...buildQuickLogSessionModel(user.uid, normalizedResult.value, Timestamp),
        sessionId
    };
    const triggerButton = options.triggerButton || null;

    showLoading(triggerButton, t('common.saving'));
    savingQuickLogs.add(saveKey);

    try {
        const saveOperation = () => persistSessionDocument(user.uid, sessionId, finalQuickLogData);

        const mutation = await offlineManager.executeWithOfflineHandling(saveOperation, t('quicklog.saved_when_online'), true, {
            type: 'quicklog.save',
            payload: buildSessionQueuePayload(user.uid, finalQuickLogData, sessionId),
        });

        await notifySessionPersisted({
            userId: user.uid,
            sessionId,
            source: 'quick_log',
            replayed: false
        }, mutation);
        if (!isCurrent()) return { ok: true, queued: false, stale: true, ownerId: user.uid, generation: scope.generation };
        toast.success(t('quicklog.saved_success'));

        if (typeof onSuccess === 'function') {
            try { onSuccess(finalQuickLogData); } catch (error) { logger.warn('Quick Log accepted; success callback failed:', error); }
        }

        return {
            ok: true,
            queued: false,
            data: finalQuickLogData,
        };
    } catch (error) {
        if (!isCurrent()) return { ok: false, reason: 'owner-changed' };
        logger.error('Error saving quick log:', error);

        if (error.message?.startsWith('Offline:')) {
            toast.info(t('quicklog.saved_queued'));
            return {
                ok: true,
                queued: true,
                data: finalQuickLogData,
            };
        }

        toast.error(t('quicklog.save_error'));

        if (error.message?.includes('Failed to fetch') || error.message?.includes('ERR_BLOCKED_BY_CLIENT')) {
            const { loadFirebaseDiagnostics } = await import('../utils/firebase-diagnostics-loader.js');
            loadFirebaseDiagnostics();
        }

        return {
            ok: false,
            reason: 'error',
            error,
        };
    } finally {
        if (isCurrent()) hideLoading(triggerButton);
        savingQuickLogs.delete(saveKey);
    }
}

/**
 * Checks for a session in progress and offers to resume it
 * @param {Array} userRoutines - Array of user's routines
 */
function submittedCaptureRoutine(snapshot, fallback = null) {
    if (!snapshot?.submission) return fallback;
    const session = buildSessionFromQueuePayload(snapshot.submission.payload);
    if (!session) throw new Error('Original capture context is unavailable');
    return { id: session.routineId, name: session.nombreEntrenamiento,
        exercises: session.ejercicios.map(exercise => ({ name: exercise.nombreEjercicio, type: exercise.tipoEjercicio,
            sets: exercise.objetivoSets ?? exercise.sets?.length ?? 0, reps: exercise.objetivoReps,
            duration: exercise.objetivoDuracion, notes: exercise.notasEjercicio,
            executionMode: exercise.modoEjecucion, loadType: exercise.tipoCarga })) };
}

async function openCaptureDraft(routine, snapshot, userId, scope) {
    const captureRoutine = submittedCaptureRoutine(snapshot, routine);
    const adopted = { ...snapshot, ownerId: userId, routineId: captureRoutine.id, data: snapshot?.data || {},
        timestamp: snapshot?.timestamp ?? Date.now(), captureId: snapshot?.captureId || createPersistedSessionId() };
    persistCaptureDraft(adopted, userId);
    if (!isAccountScopeCurrent(scope, getCurrentUser()?.uid)) return;
    setCurrentRoutineForSession(captureRoutine, adopted);
    const generation = sessionCaptureGeneration;
    await renderSessionView(captureRoutine, snapshot?.data || null);
    if (generation !== sessionCaptureGeneration || !isAccountScopeCurrent(scope, getCurrentUser()?.uid)) return;
    if (adopted.submission) activeCapture.lockedForm = submittedCaptureFormValues();
    lockSubmittedCapture(!!adopted.submission);
    if (adopted.submission) toast.info(t('session.retry_original'));
    dashboardElements.resumeSessionBtn.classList.add('hidden');
    dashboardElements.resumeSessionInfo.textContent = '';
    dashboardElements.resumeSessionArea.classList.remove('visible');
}

export async function checkAndOfferResumeSession(userRoutines) {
    const user = getCurrentUser();
    const scope = user ? captureAccountScope(user.uid, { mutations: false }) : null;
    const request = ++resumeRequestId;
    const generation = sessionCaptureGeneration;
    const isCurrent = () => request === resumeRequestId && generation === sessionCaptureGeneration && isAccountScopeCurrent(scope, getCurrentUser()?.uid);
    const resumeArea = dashboardElements.resumeSessionArea;
    dashboardElements.resumeSessionBtn.classList.add('hidden');
    dashboardElements.resumeSessionBtn.onclick = null;
    dashboardElements.resumeSessionInfo.textContent = '';
    resumeArea.classList.remove('visible');
    if (!user) return;
    try {
        const inProgress = await reconcileInProgressSession({ verifiedRoutines: userRoutines });
        if (!isCurrent() || !inProgress) return;
        const routine = submittedCaptureRoutine(inProgress, userRoutines.find(r => r.id === inProgress.routineId));
        if (routine) {
            dashboardElements.resumeSessionInfo.textContent = t('session.resume_available', { name: routine.name });
            dashboardElements.resumeSessionBtn.classList.remove('hidden');
            resumeArea.classList.add('visible');

            dashboardElements.resumeSessionBtn.onclick = async () => {
                try {
                    const current = await reconcileInProgressSession({ verifiedRoutines: userRoutines });
                    if (!isCurrent() || !current || stableOutboxJson(current) !== stableOutboxJson(inProgress)) return;
                    await openCaptureDraft(routine, current, user.uid, scope);
                } catch (error) {
                    if (isCurrent()) { logger.warn('Capture could not resume safely:', error); toast.error(t('session.save_error')); }
                }
            };
        }
        // An unavailable routine cache is not proof that the draft was
        // consumed or deleted. Keep its identity/write-ahead for later recovery.
    } catch (error) {
        if (isCurrent()) logger.warn('Capture recovery could not verify the owned journal:', error);
    }
}

/**
 * Starts a new session with the selected routine
 * @param {string} routineId - The ID of the routine to start
 * @param {Array} userRoutines - Array of available routines
 */
export async function startSession(routineId, userRoutines) {
    if (!routineId) return;
    const userId = getCurrentUser()?.uid;
    if (!userId) return;
    const scope = captureAccountScope(userId, { mutations: false });
    const generation = sessionCaptureGeneration;
    const request = ++captureStartRequestId;

    const selectedRoutine = userRoutines.find(r => r.id === routineId);
    if (!selectedRoutine) {
        toast.error(t('session.start_routine_not_found'));
        return;
    }

    try {
        const inProgress = await reconcileInProgressSession({ verifiedRoutines: userRoutines });
        if (request !== captureStartRequestId || generation !== sessionCaptureGeneration || !isAccountScopeCurrent(scope, getCurrentUser()?.uid)) return;
        if (inProgress && inProgress.routineId !== routineId) {
            if (!confirm(t('session.discard_other_confirm'))) return;
            clearInProgressSession(userId, { captureId: inProgress.captureId || null });
        }
        await openCaptureDraft(selectedRoutine, inProgress?.routineId === routineId ? inProgress : null, userId, scope);
    } catch (error) {
        if (isAccountScopeCurrent(scope, getCurrentUser()?.uid)) { logger.warn('Capture identity could not be stored:', error); toast.error(t('session.save_error')); }
    }
}

/**
 * Cancels the current session
 */
export function cancelSession() {
    if (confirm(t('session.cancel_confirm'))) {
        sessionElements.form.reset();
        clearInProgressSession();
        clearTimerData();
        setCurrentRoutineForSession(null);
        showView('dashboard');
    }
}

/**
 * Sets up auto-save for the session form
 * Saves form data on input changes
 */
export function setupSessionAutoSave() {
    if (!sessionElements.exerciseList) {
        logger.error('Session exercise list not found');
        return;
    }

    const persistCurrentSnapshot = () => {
        if (!currentRoutineForSession) return;
        const formData = getSessionFormData({ includeEmptyExercises: true });
        try { saveInProgressSession({ routineId: currentRoutineForSession.id, data: formData, timestamp: activeCapture?.timestamp }); }
        catch (error) { logger.warn('Capture autosave deferred:', error); }
    };

    // Listen for input/change events to save form data.
    sessionElements.exerciseList.addEventListener('input', persistCurrentSnapshot);
    sessionElements.exerciseList.addEventListener('change', persistCurrentSnapshot);

    // Listen for timer events to save timer data
    sessionElements.exerciseList.addEventListener('click', e => {
        if (e.target.classList.contains('timer-button') && currentRoutineForSession) {
            const scope = captureAccountScope(getCurrentUser()?.uid, { mutations: false });
            const routineId = currentRoutineForSession.id;
            // Add a small delay to let the timer update
            setTimeout(() => {
                if (!isAccountScopeCurrent(scope, getCurrentUser()?.uid) || currentRoutineForSession?.id !== routineId) return;
                const formData = getSessionFormData({ includeEmptyExercises: true });
                saveInProgressSession(routineId, formData);
            }, 100);
        }
    });
}

export default {
    saveInProgressSession,
    loadInProgressSession,
    clearInProgressSession,
    getCurrentRoutineForSession,
    setCurrentRoutineForSession,
    getSessionFormData,
    saveSessionData,
    saveQuickLogEntry,
    checkAndOfferResumeSession,
    startSession,
    cancelSession,
    setupSessionAutoSave,
};
