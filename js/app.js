/**
 * My Workout Tracker - Main Application
 * This is the main orchestrator that imports and initializes all modules
 */

import { db, firebaseProjectId } from './firebase-config.js';
import { collection, addDoc, Timestamp, query, orderBy, getDocs, doc, setDoc, deleteDoc, writeBatch } from 'https://www.gstatic.com/firebasejs/11.6.1/firebase-firestore.js';
import { getCurrentUser, handleLogout } from './auth.js';
import {
    showView, formatDate, populateDaySelector,
    renderManageRoutinesView, renderRoutineEditor, renderSessionView, addExerciseToEditorForm,
    views, navButtons, dashboardElements, sessionElements, historyElements, sessionDetailModal,
    manageRoutinesElements, routineEditorElements, progressElements, showLoading, hideLoading,
    hideSessionDetail, registerViewInitializer
} from './ui.js';
import { storageManager } from './storage-manager.js';
import {
    initVersionControl,
    checkForBackupSession,
    forceAppUpdate,
    getCurrentVersion,
    registerServiceWorkerUpdates
} from './version-manager.js';
import ThemeManager from './theme-manager.js';
import { initializeProgressView, loadExerciseList, updateChart, resetProgressView, handleExerciseChange, invalidateProgressCache, refreshProgressCompleteness } from './progress.js';
import {
    initI18n,
    setLanguage,
    getLanguage,
    getLocale,
    onLanguageChange,
    t
} from './i18n.js';

// Import new modules
import { exerciseCache } from './exercise-cache.js';
import { logger } from './utils/logger.js';
import { beginAccountSession, captureAccountScope, isAccountScopeCurrent, getAccountOwnerId } from './utils/account-scope.js';
import { calendarNow } from './utils/calendar-clock.js';
import { recoverSessionInvalidations } from './utils/session-store.js';
import { registerSessionMutationInvalidator } from './utils/session-mutations.js';
import { toast } from './utils/notifications.js';
import { offlineManager } from './utils/offline-manager.js';
import { addViewListener, cleanupViewListeners } from './utils/event-manager.js';
import { localFirstCache } from './utils/local-first-cache.js';
import { firebaseUsageTracker } from './utils/firebase-usage-tracker.js';
import { normalizeExecutionMode } from './utils/execution-mode.js';
import { normalizeLoadType } from './utils/load-type.js';
import { serializeRoutinesForCache, deserializeRoutinesFromCache } from './utils/firestore-serialization.js';
import {
    RoutineImportError,
    parseRoutineImport,
    prepareRoutineImport,
    commitNextRoutineImportBatch,
    pendingRoutineImportJson,
} from './utils/routine-import.js';
import {
    normalizeWeeklyTargetDays,
    WEEKLY_TARGET_DEFAULT,
    toDatetimeLocalValue
} from './utils/quick-log.js';
import { initScrollToTop } from './modules/scroll-to-top.js';
import { initSettings } from './modules/settings.js';
import { createWeeklyPreferencesManager } from './modules/weekly-preferences-manager.js';
import { createDailyHubManager } from './modules/daily-hub-manager.js';
import { initBackupApplication } from './modules/backup-application.js';
import { initSavedWorkoutApplication } from './modules/saved-workout-application.js';
import { applySavedWorkoutOverlays, hasSavedWorkoutEdits } from './utils/saved-workout-overlays.js';
import { initCalendar, updateCalendarView, hideCalendar, invalidateCalendar } from './modules/calendar.js';
import {
    setCurrentRoutineForSession,
    saveSessionData,
    saveQuickLogEntry,
    registerSessionPersistenceListener,
    checkAndOfferResumeSession,
    startSession,
    cancelSession,
    setupSessionAutoSave,
    getCurrentRoutineForSession,
    getSessionFormData
} from './modules/session-manager.js';
import {
    initHistoryManager,
    fetchAndRenderHistory,
    getSessionsCache,
    invalidateHistoryCache
} from './modules/history-manager.js';

import { loadFirebaseDiagnostics } from './utils/firebase-diagnostics-loader.js';
export { loadFirebaseDiagnostics };

// Initialize theme manager
let themeManager = null;
let backupApplication = null;
let savedWorkoutApplication = null;

// State
let currentUserRoutines = [];
const routineImportUi = {
    open: false,
    busy: false,
    awaitingWrite: false,
    userId: null,
    operation: null,
    statusKey: null,
    statusParams: {},
    statusKind: '',
};
const ROUTINES_CACHE_TTL_MS = 10 * 60 * 1000;
function withRoutineBackupMutation(userId, operation) {
    const scope = captureAccountScope(userId, { mutations: false });
    return localFirstCache.withBackupMutation(userId, () => {
        if (!isAccountScopeCurrent(scope, getCurrentUser()?.uid)) throw new Error('Account changed before saving routines');
        return operation();
    });
}
const weeklyPreferencesManager = createWeeklyPreferencesManager({
    db, getUser: getCurrentUser, captureScope: captureAccountScope, isScopeCurrent: isAccountScopeCurrent,
    cache: localFirstCache, queue: offlineManager, calendarNow, elapsedNow: () => Date.now(),
    trackRead: (count, label) => firebaseUsageTracker.trackRead(count, label), logger, toast, t,
    renderControl: applyWeeklyTargetControlValue, renderConflicts: renderWeeklyConflictNotice,
    showSaving: showLoading, hideSaving: hideLoading, hasPendingEdits: hasSavedWorkoutEdits,
    refreshDailyHub: (...args) => dailyHubManager.refresh(...args),
    invalidateDailyHub: () => dailyHubManager.invalidateRequest(),
});
const dailyHubManager = createDailyHubManager({
    db, getUser: getCurrentUser, getOwnerId: getAccountOwnerId,
    captureScope: captureAccountScope, isScopeCurrent: isAccountScopeCurrent,
    calendarNow, elapsedNow: () => Date.now(), cache: localFirstCache, queue: offlineManager, logger,
    trackRead: (count, label) => firebaseUsageTracker.trackRead(count, label),
    getHistorySessions: getSessionsCache, getRoutines: () => currentUserRoutines,
    getSelectedRoutineId: () => dashboardElements.daySelect?.value || '',
    weeklyPreferences: weeklyPreferencesManager, applySavedWorkoutOverlays,
    canRender: () => !!dashboardElements.dailyHubMonthCount,
    render: renderDailyHubResult, renderState: applyDailyHubState, renderSyncState: applyDailyHubSyncState,
    renderCompleteness: applyDailyHubCompleteness,
});

registerSessionMutationInvalidator(({ userId }) => dailyHubManager.invalidateSession(userId));

function getWeeklyTargetSelectElement() {
    return document.getElementById('weekly-target-days-select');
}

function getWeeklyTargetSaveButtonElement() {
    return document.getElementById('weekly-target-save-btn');
}

function renderWeeklyConflictNotice(count) {
    const status = document.getElementById('weekly-target-conflict-status');
    if (!status) return;
    status.textContent = count ? t('settings.weekly_goal_conflict') : '';
    status.classList.toggle('hidden', count === 0);
}

function applyWeeklyTargetControlValue(value) {
    const element = getWeeklyTargetSelectElement();
    if (element) element.value = `${normalizeWeeklyTargetDays(value, WEEKLY_TARGET_DEFAULT)}`;
}

function setupWeeklyTargetSettingsControls() {
    const weeklyTargetSelectElement = getWeeklyTargetSelectElement();
    const weeklyTargetSaveButtonElement = getWeeklyTargetSaveButtonElement();

    if (!weeklyTargetSelectElement || !weeklyTargetSaveButtonElement) {
        return;
    }

    applyWeeklyTargetControlValue(weeklyPreferencesManager.getTarget());

    weeklyTargetSaveButtonElement.addEventListener('click', async () => {
        await weeklyPreferencesManager.save(weeklyTargetSelectElement.value, {
            triggerButton: weeklyTargetSaveButtonElement
        });
    });
}

function getLanguageSelectElement() {
    return document.getElementById('language-select');
}

function setupLanguageSelector() {
    const languageSelectElement = getLanguageSelectElement();
    if (!languageSelectElement) return;

    languageSelectElement.value = getLanguage();
    languageSelectElement.addEventListener('change', (event) => {
        const selectedLanguage = event.target?.value || 'es';
        setLanguage(selectedLanguage);
    });
}

function getRoutineEditorDraftSnapshot() {
    const routineId = routineEditorElements.routineIdInput?.value || '';
    const routineName = routineEditorElements.routineNameInput?.value || '';
    const exerciseEditors = routineEditorElements.exercisesContainer?.querySelectorAll('.routine-exercise-editor') || [];

    const exercises = Array.from(exerciseEditors).map((editor) => {
        const type = editor.querySelector('select[name="ex-type"]')?.value || 'strength';
        const draft = {
            name: editor.querySelector('input[name="ex-name"]')?.value || '',
            type,
            notes: editor.querySelector('textarea[name="ex-notes"]')?.value || ''
        };

        if (type === 'strength') {
            draft.sets = editor.querySelector('input[name="ex-sets"]')?.value || '';
            draft.reps = editor.querySelector('input[name="ex-reps"]')?.value || '';
            draft.executionMode = normalizeExecutionMode(
                editor.querySelector('select[name="ex-execution-mode"]')?.value
            );
            draft.loadType = normalizeLoadType(
                editor.querySelector('select[name="ex-load-type"]')?.value
            );
        } else {
            draft.duration = editor.querySelector('input[name="ex-duration"]')?.value || '';
        }

        return draft;
    });

    return {
        routineId,
        routineName,
        exercises
    };
}

function refreshRoutineEditorForLanguage() {
    const draftSnapshot = getRoutineEditorDraftSnapshot();
    const isEditingExistingRoutine = Boolean(draftSnapshot.routineId);

    renderRoutineEditor({
        id: isEditingExistingRoutine ? draftSnapshot.routineId : '__draft__',
        name: draftSnapshot.routineName,
        exercises: draftSnapshot.exercises
    });

    if (!isEditingExistingRoutine) {
        routineEditorElements.title.textContent = t('routines.editor_create_title');
        routineEditorElements.routineIdInput.value = '';
        routineEditorElements.deleteRoutineBtn.classList.add('hidden');
        delete routineEditorElements.deleteRoutineBtn.dataset.routineId;
    }

    routineEditorElements.routineNameInput.value = draftSnapshot.routineName;
}

async function refreshVisibleViewForLanguage(user) {
    if (!views.dashboard.classList.contains('hidden')) {
        const selectedRoutineId = dashboardElements.daySelect?.value || '';
        populateDaySelector(currentUserRoutines);

        const hasSelectedRoutine = Boolean(selectedRoutineId)
            && Array.from(dashboardElements.daySelect?.options || [])
                .some((option) => option.value === selectedRoutineId);

        if (hasSelectedRoutine && dashboardElements.daySelect) {
            dashboardElements.daySelect.value = selectedRoutineId;
            if (dashboardElements.startSessionBtn) {
                dashboardElements.startSessionBtn.disabled = false;
            }
        }

        await checkAndOfferResumeSession(currentUserRoutines);

        await refreshDailyHub(user).catch((error) => {
            logger.warn('Could not refresh daily hub after language change:', error);
        });
    }

    if (!views.manageRoutines.classList.contains('hidden')) {
        renderManageRoutinesView(currentUserRoutines);
    }

    if (!views.history.classList.contains('hidden')) {
        await fetchAndRenderHistory();
    }

    if (!views.progress.classList.contains('hidden')) {
        await loadExerciseList();
        await updateChart();
    }

    if (!views.session.classList.contains('hidden')) {
        const routine = getCurrentRoutineForSession();
        if (routine) {
            const snapshot = getSessionFormData({ includeEmptyExercises: true });
            await renderSessionView(routine, snapshot);
        }
    }

    if (!views.routineEditor.classList.contains('hidden')) {
        refreshRoutineEditorForLanguage();
    }
}

function setQuickLogDateTimeToNow() {
    if (dashboardElements.quickLogDateTimeInput) {
        dashboardElements.quickLogDateTimeInput.value = toDatetimeLocalValue(calendarNow());
    }
}

function getQuickLogFormPayload() {
    return {
        label: dashboardElements.quickLogLabelInput?.value || '',
        dateTime: dashboardElements.quickLogDateTimeInput?.value || '',
        notesText: dashboardElements.quickLogNotesInput?.value || ''
    };
}

function applyDailyHubSyncState(state) {
    if (!dashboardElements.dailyHubSyncStatus) return;
    dashboardElements.dailyHubSyncStatus.textContent = state.syncStatus;
    dashboardElements.dailyHubSyncStatus.classList.remove('sync-online', 'sync-offline', 'sync-queued');
    dashboardElements.dailyHubSyncStatus.classList.add(state.syncClass || 'sync-online');
}

function applyDailyHubState(state) {
    if (dashboardElements.dailyHubMonthCount) {
        const monthCount = Number.isFinite(state.logsMonthCount)
            ? state.logsMonthCount
            : (state.logsTodayCount || 0);
        dashboardElements.dailyHubMonthCount.textContent = `${monthCount}`;
    }

    if (dashboardElements.dailyHubLastWorkout) {
        dashboardElements.dailyHubLastWorkout.textContent = state.lastWorkoutLabel;
    }

    if (dashboardElements.dailyHubRoutineShortcut) {
        dashboardElements.dailyHubRoutineShortcut.textContent = state.routineShortcut;
    }

    applyDailyHubSyncState(state);

    if (dashboardElements.dailyHubWeeklyProgress) {
        dashboardElements.dailyHubWeeklyProgress.textContent = t('dashboard.weekly_progress_value', {
            sessions: state.weeklyProgressSessions ?? state.weeklyProgressDays ?? 0,
            target: state.weeklyTargetSessions ?? state.weeklyTargetDays ?? WEEKLY_TARGET_DEFAULT
        });
        dashboardElements.dailyHubWeeklyProgress.classList.toggle('progress-met', state.weeklyProgressMet === true);
    }

    if (dashboardElements.dailyHubCurrentStreak) {
        dashboardElements.dailyHubCurrentStreak.textContent = `${state.currentWeeklyStreak ?? 0}`;
    }

    if (dashboardElements.dailyHubBestStreak) {
        dashboardElements.dailyHubBestStreak.textContent = `${state.bestWeeklyStreak ?? 0}`;
    }

    if (dashboardElements.dailyHubEmptyState) {
        dashboardElements.dailyHubEmptyState.classList.toggle('hidden', !state.isEmpty);
    }
}

function applyDailyHubCompleteness(complete, user = getCurrentUser()) {
    const verifiedComplete = !user || (offlineManager.checkOnline() && complete === true);
    const status = document.getElementById('daily-hub-data-status');
    if (status) {
        const pending = hasSavedWorkoutEdits(user?.uid);
        status.textContent = pending ? t('edit.marker_pending') : verifiedComplete ? '' : t('dashboard.limited_data');
        status.classList.toggle('hidden', verifiedComplete && !pending);
    }
}

export async function refreshDailyHub(user, options = {}) {
    return dailyHubManager.refresh(user, options);
}

function renderDailyHubResult({ state, fetchResult, user }) {
    applyDailyHubState(state);
    applyDailyHubCompleteness(fetchResult.complete === true && fetchResult.limited !== true, user);
    const snapshotStatus = document.getElementById('daily-hub-snapshot-status');
    if (snapshotStatus) {
        const date = fetchResult.fetchedAtIso ? new Date(fetchResult.fetchedAtIso).toLocaleString(getLocale()) : '';
        const key = fetchResult.storageUnavailable ? 'dashboard.snapshot_memory_only'
            : fetchResult.source === 'available-history' ? 'dashboard.snapshot_history'
                : !date ? 'dashboard.snapshot_unavailable' : !offlineManager.checkOnline() ? 'dashboard.snapshot_offline'
                    : fetchResult.cacheState === 'stale' ? 'dashboard.snapshot_stale' : 'dashboard.snapshot_saved';
        snapshotStatus.textContent = user ? t(key, { date }) : '';
        snapshotStatus.classList.toggle('hidden', !user);
        snapshotStatus.dataset.fetchedAt = fetchResult.fetchedAtIso || '';
        snapshotStatus.dataset.cacheState = fetchResult.cacheState || '';
    }
}

async function refreshPersistedSessionSurfaces({ userId, pending = false, kind } = {}) {
    const user = getCurrentUser();
    if (!user || user.uid !== userId) return;
    const scope = captureAccountScope(userId);
    const isCurrent = () => isAccountScopeCurrent(scope, getCurrentUser()?.uid);
    invalidateHistoryCache(); invalidateProgressCache(userId, { durable: false }); invalidateCalendar();
    hideSessionDetail();
    // Suggestions are derived from bounded persisted history for save, replay
    // and delete alike; never append a deleted or duplicate session locally.
    if (!(pending && kind === 'edit')) await exerciseCache.buildCacheFromHistory(userId, db);
    if (!isCurrent()) return;
    if (!(pending && kind === 'edit')) exerciseCache.syncWithFirebase(userId, db).catch(error => logger.warn('Could not sync rebuilt suggestions:', error));
    updateCalendarView();
    await refreshDailyHub(user, { forceRefresh: true, skipOutcomeFinalization: true });
    if (!isCurrent()) return;
    if (!views.history.classList.contains('hidden')) await fetchAndRenderHistory();
    if (!isCurrent()) return;
    if (!views.progress.classList.contains('hidden')) { await loadExerciseList(); if (isCurrent()) await updateChart(); }
}

registerSessionPersistenceListener(refreshPersistedSessionSurfaces);

// --- App Initialization triggered by Auth ---
export async function initializeAppAfterAuth(user) {
    beginAccountSession(user?.uid);
    offlineManager.setActiveUser?.(user?.uid);
    const initializationScope = user ? captureAccountScope(user.uid, { mutations: false }) : null;
    const isCurrent = () => user ? isAccountScopeCurrent(initializationScope, getCurrentUser()?.uid) : !getCurrentUser();
    if (!savedWorkoutApplication) savedWorkoutApplication = initSavedWorkoutApplication({ projectId: firebaseProjectId });
    if (user) {
        try { await savedWorkoutApplication.restore(); }
        catch (error) { logger.warn('Saved edits remain unavailable until the owned outbox can be read:', error); }
    }
    if (!isCurrent()) return;
    weeklyPreferencesManager.resetRuntime();
    dailyHubManager.resetRuntime();
    invalidateHistoryCache(); resetProgressView(); invalidateCalendar({ resetMonth: true });
    exerciseCache.setUser(user?.uid);
    currentUserRoutines = [];
    for (const id of ['daily-hub-data-status', 'daily-hub-snapshot-status']) {
        const status = document.getElementById(id);
        if (status) { status.textContent = ''; status.classList.add('hidden'); }
    }
    setCurrentRoutineForSession(null);
    sessionElements.form.reset();
    sessionElements.exerciseList.replaceChildren();
    dashboardElements.quickLogForm?.reset();
    hideLoading(sessionElements.saveBtn); hideLoading(dashboardElements.quickLogSaveBtn); hideLoading(getWeeklyTargetSaveButtonElement());
    hideLoading(document.getElementById('daily-hub-refresh-btn'));
    populateDaySelector([]);
    hideSessionDetail(); hideCalendar();
    historyElements.list.innerHTML = `<li>${t('common.loading')}</li>`;
    manageRoutinesElements.list.innerHTML = `<li>${t('common.loading')}</li>`;
    dailyHubManager.renderEmpty();
    if (routineImportUi.userId && routineImportUi.userId !== user?.uid) {
        closeRoutineImport({ force: true, restoreFocus: false });
    }
    if (user) {
        // A new online auth session must observe another client's mutations.
        // Keep durable Daily Hub snapshots for offline/fresh-cache consumers;
        // paged analytics/calendar data are refreshed before they can render.
        if (offlineManager.checkOnline()) {
            await recoverSessionInvalidations(db, user.uid);
            if (!isCurrent()) return;
            await Promise.all([
                localFirstCache.clearByPrefix(`history:${user.uid}:`),
                localFirstCache.clearByPrefix(`calendar:${user.uid}:`),
                localFirstCache.remove?.(`progress:sessions:${user.uid}`),
            ]);
            if (!isCurrent()) return;
        }
        // ThemeManager should already be initialized by DOMContentLoaded listener.
        // This is a fallback in case auth resolves before DOM is ready (rare edge case).
        if (!themeManager) {
            try {
                themeManager = new ThemeManager();
                logger.info('Theme manager initialized (auth fallback)');
            } catch (error) {
                logger.error('Theme manager initialization failed:', error);
            }
        }

        dashboardElements.currentDate.textContent = formatDate(calendarNow());
        // Routine loading refreshes the hub and may persist completed weeks.
        // Load the saved target first so that refresh cannot overwrite it with defaults.
        await weeklyPreferencesManager.fetch(user, { forceRefresh: true });
        if (!isCurrent()) return;
        // One authoritative auth refresh observes another client's mutations.
        // Routine/presentation initialization then reuses that same snapshot.
        await refreshDailyHub(user, { forceRefresh: offlineManager.checkOnline() });
        if (!isCurrent()) return;
        await fetchUserRoutines(user);
        if (!isCurrent()) return;
        setQuickLogDateTimeToNow();
        await refreshDailyHub(user);
        if (!isCurrent()) return;

        // Initialize exercise cache
        await initializeExerciseCache(user);
        if (!isCurrent()) return;

        // Initialize progress view
        initializeProgressView();

        // Process any queued durable operations that were waiting for auth context.
        offlineManager.processPendingOperations().catch((error) => {
            logger.warn('Could not process pending offline operations after auth:', error);
        });

        checkForBackupSession();
        await checkAndOfferResumeSession(currentUserRoutines);

        // Initialize calendar with current month - with small delay to ensure DOM ready
        setTimeout(() => {
            if (isCurrent()) updateCalendarView();
        }, 100);
    } else {
        setCurrentRoutineForSession(null);
        currentUserRoutines = [];
        populateDaySelector([]);
        sessionElements.form.reset();
        historyElements.list.innerHTML = `<li id="history-loading">${t('history.loading', { default: t('common.loading') })}</li>`;
        if (historyElements.paginationControls) historyElements.paginationControls.classList.add('hidden');
        manageRoutinesElements.list.innerHTML = `<li id="routines-loading">${t('routines.loading', { default: t('common.loading') })}</li>`;
        hideCalendar();

        applyWeeklyTargetControlValue(weeklyPreferencesManager.getTarget());
        setQuickLogDateTimeToNow();
        dailyHubManager.renderEmpty();
    }
}

// Initializes exercise cache for the user
async function initializeExerciseCache(user) {
    if (!user) return;
    const scope = captureAccountScope(user.uid);
    const isCurrent = () => isAccountScopeCurrent(scope, getCurrentUser()?.uid);
    exerciseCache.cleanOldEntries();
    if (!offlineManager.checkOnline()) return;
    try {
        // A backup or an exercise-name-only integrity probe cannot establish
        // current suggestion values after another client saved/deleted a set.
        await exerciseCache.buildCacheFromHistory(user.uid, db);
        if (isCurrent()) exerciseCache.syncWithFirebase(user.uid, db).catch(error => logger.warn('Could not sync initial suggestions:', error));
    } catch (error) {
        if (isCurrent()) logger.error('Error initializing exercise cache:', error);
    }
}

function refreshRoutineSelector() {
    // Read the current choice when the result is applied, after any pending read.
    // Auth initialization clears the selector separately before loading an owner.
    const selectedRoutineId = dashboardElements.daySelect?.value || '';
    populateDaySelector(currentUserRoutines);
    if (selectedRoutineId && Array.from(dashboardElements.daySelect?.options || [])
        .some(option => option.value === selectedRoutineId)) {
        dashboardElements.daySelect.value = selectedRoutineId;
        if (dashboardElements.startSessionBtn) dashboardElements.startSessionBtn.disabled = false;
    }
}

async function refreshUserRoutinesFromFirestore(user) {
    const scope = captureAccountScope(user.uid, { mutations: false });
    const isCurrent = () => isAccountScopeCurrent(scope, getCurrentUser()?.uid);
    const cacheKey = `routines:${user.uid}`;
    const routinesCollectionRef = collection(db, 'users', user.uid, 'routines');
    const q = query(routinesCollectionRef, orderBy('createdAt', 'asc'));

    const querySnapshot = await getDocs(q);
    if (!isCurrent()) return;
    firebaseUsageTracker.trackRead(querySnapshot.docs.length || 1, 'routines.fetch');
    currentUserRoutines = querySnapshot.docs.map((docSnap) => ({ ...docSnap.data(), id: docSnap.id }));
    refreshRoutineSelector();

    await localFirstCache.set(cacheKey, serializeRoutinesForCache(currentUserRoutines), {
        metadata: { source: 'firestore' }, ifCurrent: isCurrent
    });
    if (!isCurrent()) return;

    if (!views.manageRoutines.classList.contains('hidden')) {
        renderManageRoutinesView(currentUserRoutines);
    }
}

async function fetchUserRoutines(user, options = {}) {
    const scope = user ? captureAccountScope(user.uid, { mutations: false }) : null;
    const isCurrent = () => isAccountScopeCurrent(scope, getCurrentUser()?.uid);
    if (!user) {
        currentUserRoutines = [];
        populateDaySelector([]);
        return;
    }

    const forceRefresh = options.forceRefresh === true;
    const cacheKey = `routines:${user.uid}`;
    let hasRenderedFromCache = false;

    if (!forceRefresh) {
        try {
            const cachedEntry = await localFirstCache.getEntry(cacheKey);
            if (!isCurrent()) return;
            if (cachedEntry?.value && Array.isArray(cachedEntry.value)) {
                const cachedRoutines = deserializeRoutinesFromCache(cachedEntry.value);

                currentUserRoutines = cachedRoutines;
                refreshRoutineSelector();
                hasRenderedFromCache = true;

                if (!views.manageRoutines.classList.contains('hidden')) {
                    renderManageRoutinesView(currentUserRoutines);
                }

                if (localFirstCache.isFresh(cachedEntry, ROUTINES_CACHE_TTL_MS)) {
                    await refreshDailyHub(user).catch((refreshError) => {
                        logger.warn('Could not refresh daily hub from cached routines:', refreshError);
                    });
                    return;
                }
            }
        } catch (cacheError) {
            logger.warn('Could not read routines cache:', cacheError);
        }
    }

    try {
        await offlineManager.executeWithOfflineHandling(
            async () => refreshUserRoutinesFromFirestore(user),
            t('routines.fetch_offline'),
            true,
            {
                type: 'routines.fetch',
                payload: {
                    userId: user.uid
                }
            }
        );
    } catch (error) {
        if (!isCurrent()) return;
        logger.error('Error fetching user routines:', error);

        if (!hasRenderedFromCache) {
            currentUserRoutines = [];
            populateDaySelector([]);
        }

        if (!error.message?.startsWith('Offline:')
            && (error.message?.includes('Failed to fetch') || error.message?.includes('ERR_BLOCKED_BY_CLIENT'))) {
            loadFirebaseDiagnostics();
        }
    }

    if (!isCurrent()) return;
    await refreshDailyHub(user).catch((refreshError) => {
        logger.warn('Could not refresh daily hub after routines fetch:', refreshError);
    });
}

offlineManager.registerOperationHandler('routines.fetch', async (payload) => {
    if (!payload?.userId) {
        throw new Error('Invalid queued routines.fetch payload');
    }

    const currentUser = getCurrentUser();
    if (!currentUser) {
        throw new Error('User not ready for routines fetch replay');
    }

    if (currentUser.uid !== payload.userId) {
        const error = new Error('Routine fetch owner is not signed in'); error.code = 'sync/owner-changed'; throw error;
    }

    await refreshUserRoutinesFromFirestore(currentUser);
});

// Both manager instances exist before handlers can replay after authentication.
weeklyPreferencesManager.initialize();

// --- View-specific listener setup ---

function setupDashboardViewListeners() {
    cleanupViewListeners('dashboard');

    const refreshButton = document.getElementById('daily-hub-refresh-btn');
    if (refreshButton) {
        addViewListener('dashboard', refreshButton, 'click', async () => {
            const user = getCurrentUser();
            if (!user) return;
            const scope = captureAccountScope(user.uid, { mutations: false });
            showLoading(refreshButton, t('common.loading'));
            try { await refreshDailyHub(user, { forceRefresh: true }); }
            catch (error) {
                if (isAccountScopeCurrent(scope, getCurrentUser()?.uid)) {
                    logger.warn('Could not refresh daily hub explicitly:', error);
                    toast.error(t('dashboard.refresh_error'));
                }
            }
            finally {
                if (isAccountScopeCurrent(scope, getCurrentUser()?.uid)) {
                    hideLoading(refreshButton); refreshButton.textContent = t('dashboard.refresh_summary');
                }
            }
        });
    }

    // Ensure calendar navigation handlers are attached for this view
    initCalendar();
    if (dashboardElements.quickLogDateTimeInput && !dashboardElements.quickLogDateTimeInput.value) {
        setQuickLogDateTimeToNow();
    }

    if (dashboardElements.daySelect) {
        addViewListener('dashboard', dashboardElements.daySelect, 'change', () => {
            if (dashboardElements.startSessionBtn) {
                dashboardElements.startSessionBtn.disabled = !dashboardElements.daySelect.value;
            }

            refreshDailyHub(getCurrentUser()).catch((error) => {
                logger.warn('Could not refresh daily hub after routine selection change:', error);
            });
        });
    } else {
        logger.error('Dashboard day select element not found');
    }

    if (dashboardElements.manageRoutinesLinkBtn) {
        addViewListener('dashboard', dashboardElements.manageRoutinesLinkBtn, 'click', () => {
            navButtons.manageRoutines?.click();
        });
    } else {
        logger.error('Manage routines link button not found');
    }

    if (dashboardElements.startSessionBtn) {
        addViewListener('dashboard', dashboardElements.startSessionBtn, 'click', () => {
            const selectedRoutineId = dashboardElements.daySelect?.value;
            if (selectedRoutineId) {
                startSession(selectedRoutineId, currentUserRoutines);
            }
        });
    } else {
        logger.error('Start session button not found');
    }

    if (dashboardElements.quickLogForm) {
        addViewListener('dashboard', dashboardElements.quickLogForm, 'submit', async (event) => {
            event.preventDefault();
            const ownerScope = captureAccountScope(getCurrentUser()?.uid, { mutations: false });

            const result = await saveQuickLogEntry(getQuickLogFormPayload(), undefined, {
                triggerButton: dashboardElements.quickLogSaveBtn
            });
            if (result.stale || !isAccountScopeCurrent(ownerScope, getCurrentUser()?.uid)) return;

            if (result.ok && !result.queued && dashboardElements.quickLogNotesInput) {
                dashboardElements.quickLogNotesInput.value = '';
                setQuickLogDateTimeToNow();
            }

            if (result.queued) {
                await refreshDailyHub(getCurrentUser());
            }
        });
    } else {
        logger.warn('Quick log form not found for dashboard listeners.');
    }

    refreshDailyHub(getCurrentUser()).catch((error) => {
        logger.warn('Could not refresh daily hub while entering dashboard view:', error);
    });
}

function setupSessionViewListeners() {
    cleanupViewListeners('session');

    if (sessionElements.saveBtn) {
        addViewListener('session', sessionElements.saveBtn, 'click', () => {
            saveSessionData();
        });
    } else {
        logger.error('Session save button not found');
    }

    if (sessionElements.cancelBtn) {
        addViewListener('session', sessionElements.cancelBtn, 'click', cancelSession);
    } else {
        logger.error('Session cancel button not found');
    }
}

function setRoutineImportStatus(key, params = {}, kind = '') {
    routineImportUi.statusKey = key;
    routineImportUi.statusParams = params;
    routineImportUi.statusKind = kind;
    renderRoutineImportStatus();
}

function renderRoutineImportStatus() {
    const { importStatus, importInput } = manageRoutinesElements;
    if (importStatus) {
        importStatus.textContent = routineImportUi.statusKey
            ? t(routineImportUi.statusKey, routineImportUi.statusParams)
            : '';
        importStatus.dataset.kind = routineImportUi.statusKind;
    }
    if (importInput) {
        importInput.setAttribute(
            'aria-invalid',
            String(routineImportUi.statusKey?.startsWith('routines.import_invalid_') || false)
        );
    }
}

function renderRoutineImportControls() {
    const { importModal, importInput, importSubmitBtn, importCancelBtn, importCloseBtn } = manageRoutinesElements;
    if (importModal) importModal.setAttribute('aria-busy', String(routineImportUi.busy));
    if (importInput) importInput.readOnly = routineImportUi.busy;
    if (importCancelBtn) importCancelBtn.disabled = routineImportUi.busy;
    if (importCloseBtn) importCloseBtn.disabled = routineImportUi.busy;
    if (importSubmitBtn) {
        importSubmitBtn.disabled = routineImportUi.busy;
        let label = 'routines.import_submit';
        if (routineImportUi.busy) {
            label = 'routines.import_loading';
        } else if (routineImportUi.operation) {
            label = 'routines.import_retry';
        }
        importSubmitBtn.textContent = t(label);
    }
}

function openRoutineImport() {
    const user = getCurrentUser();
    if (!user) {
        toast.error(t('routines.action_requires_login'));
        return;
    }
    if (!manageRoutinesElements.importModal || !manageRoutinesElements.importInput) return;

    const resumePending = routineImportUi.userId === user.uid && routineImportUi.operation;
    routineImportUi.open = true;
    routineImportUi.userId = user.uid;
    if (!resumePending) {
        routineImportUi.operation = null;
        manageRoutinesElements.importInput.value = '';
        setRoutineImportStatus(null);
    }
    renderRoutineImportControls();
    manageRoutinesElements.importModal.style.display = 'block';
    manageRoutinesElements.importInput.focus();
}

function closeRoutineImport({ force = false, restoreFocus = true, completed = false } = {}) {
    if (routineImportUi.busy && !force) return;
    const operation = routineImportUi.operation;
    const keepPending =
        !force && !completed && operation?.nextIndex > 0 && operation.nextIndex < operation.entries.length;
    if (keepPending) {
        toast.info(
            t('routines.import_partial_cancelled', {
                count: operation.nextIndex,
                remaining: operation.entries.length - operation.nextIndex,
            })
        );
    }

    routineImportUi.open = false;
    routineImportUi.busy = false;
    routineImportUi.awaitingWrite = false;
    if (!keepPending) {
        routineImportUi.userId = null;
        routineImportUi.operation = null;
    }
    if (manageRoutinesElements.importModal) manageRoutinesElements.importModal.style.display = 'none';
    if (!keepPending) {
        if (manageRoutinesElements.importInput) manageRoutinesElements.importInput.value = '';
        setRoutineImportStatus(null);
    }
    renderRoutineImportControls();
    if (restoreFocus) manageRoutinesElements.importRoutinesBtn?.focus();
}

function handleRoutineImportKeydown(event) {
    if (event.key === 'Escape') {
        event.preventDefault();
        closeRoutineImport();
        return;
    }
    if (event.key !== 'Tab') return;

    const focusable = Array.from(
        manageRoutinesElements.importModal.querySelectorAll('button:not(:disabled), textarea:not(:disabled)')
    );
    if (!focusable.length) return;
    const first = focusable[0];
    const last = focusable[focusable.length - 1];
    if (event.shiftKey && document.activeElement === first) {
        event.preventDefault();
        last.focus();
    } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault();
        first.focus();
    }
}

async function reflectImportedRoutines(operation) {
    const user = getCurrentUser();
    if (!user || user.uid !== operation.userId || operation.reflectedCount === operation.nextIndex) return;

    const added = operation.entries.slice(operation.reflectedCount, operation.nextIndex).map(entry => ({
        id: entry.ref.id,
        ...entry.data,
    }));
    operation.reflectedCount = operation.nextIndex;
    const existingIds = new Set(currentUserRoutines.map(routine => routine.id));
    currentUserRoutines = currentUserRoutines
        .concat(added.filter(routine => !existingIds.has(routine.id)))
        .sort((a, b) => (a.createdAt?.toDate?.()?.getTime() || 0) - (b.createdAt?.toDate?.()?.getTime() || 0));

    const selectedRoutineId = dashboardElements.daySelect?.value;
    populateDaySelector(currentUserRoutines);
    if (selectedRoutineId && dashboardElements.daySelect) {
        dashboardElements.daySelect.value = selectedRoutineId;
        if (dashboardElements.startSessionBtn) dashboardElements.startSessionBtn.disabled = false;
    }
    if (!views.manageRoutines.classList.contains('hidden')) renderManageRoutinesView(currentUserRoutines);

    try {
        await localFirstCache.set(`routines:${user.uid}`, serializeRoutinesForCache(currentUserRoutines), {
            metadata: { source: 'firestore' },
        });
        if (getCurrentUser()?.uid === user.uid && offlineManager.checkOnline()) {
            await refreshUserRoutinesFromFirestore(user);
            if (getCurrentUser()?.uid === user.uid && selectedRoutineId && dashboardElements.daySelect) {
                const hasSelection = Array.from(dashboardElements.daySelect.options).some(
                    option => option.value === selectedRoutineId
                );
                if (hasSelection) {
                    dashboardElements.daySelect.value = selectedRoutineId;
                    if (dashboardElements.startSessionBtn) dashboardElements.startSessionBtn.disabled = false;
                }
            }
        }
    } catch (error) {
        logger.warn('Could not refresh the routines cache after import:', error);
    }
}

async function submitRoutineImport(event) {
    event.preventDefault();
    if (routineImportUi.busy) return;
    const user = getCurrentUser();
    if (!user || user.uid !== routineImportUi.userId) {
        setRoutineImportStatus('routines.action_requires_login', {}, 'error');
        return;
    }
    if (!offlineManager.checkOnline()) {
        setRoutineImportStatus('routines.import_offline', {}, 'error');
        return;
    }

    let operation = routineImportUi.operation;
    if (!operation) {
        try {
            const payload = parseRoutineImport(manageRoutinesElements.importInput.value);
            operation = prepareRoutineImport(db, user.uid, payload);
            routineImportUi.operation = operation;
        } catch (error) {
            if (error instanceof RoutineImportError) {
                setRoutineImportStatus(`routines.import_invalid_${error.code}`, error.details, 'error');
            } else {
                logger.error('Could not prepare routine import:', error);
                setRoutineImportStatus('routines.import_error', {}, 'error');
            }
            return;
        }
    }

    routineImportUi.busy = true;
    renderRoutineImportControls();
    setRoutineImportStatus('routines.import_progress', { count: operation.nextIndex, total: operation.entries.length });
    let failure = null;
    let interruptedOffline = false;
    try {
        while (operation.nextIndex < operation.entries.length) {
            if (!offlineManager.checkOnline()) {
                interruptedOffline = true;
                break;
            }
            routineImportUi.awaitingWrite = true;
            let count;
            try {
                count = await withRoutineBackupMutation(operation.userId, () => commitNextRoutineImportBatch(db, operation));
            } finally {
                if (routineImportUi.operation === operation) routineImportUi.awaitingWrite = false;
            }
            firebaseUsageTracker.trackWrite(count, 'routines.import');
            if (routineImportUi.operation !== operation || getCurrentUser()?.uid !== operation.userId) return;
            setRoutineImportStatus('routines.import_progress', {
                count: operation.nextIndex,
                total: operation.entries.length,
            });
        }
    } catch (error) {
        failure = error;
        logger.error('Error importing routines:', error);
    } finally {
        try {
            await reflectImportedRoutines(operation);
        } catch (error) {
            logger.warn('Could not update the routines view after import:', error);
        }
        if (routineImportUi.operation === operation) {
            routineImportUi.busy = false;
            renderRoutineImportControls();
        }
    }

    if (routineImportUi.operation !== operation || getCurrentUser()?.uid !== operation.userId) return;
    if (failure || interruptedOffline) {
        if (operation.nextIndex > 0) {
            manageRoutinesElements.importInput.value = pendingRoutineImportJson(operation);
        }
        const remaining = operation.entries.length - operation.nextIndex;
        let key = 'routines.import_error';
        if (interruptedOffline) {
            key = operation.nextIndex > 0 ? 'routines.import_offline_partial' : 'routines.import_offline';
        } else if (operation.nextIndex > 0) {
            key = 'routines.import_error_partial';
        }
        setRoutineImportStatus(key, { count: operation.nextIndex, remaining }, 'error');
        return;
    }

    const count = operation.entries.length;
    closeRoutineImport({ completed: true });
    toast.success(t('routines.import_success', { count }));
}

function setupManageRoutinesViewListeners() {
    cleanupViewListeners('manageRoutines');

    if (manageRoutinesElements.addNewBtn) {
        addViewListener('manageRoutines', manageRoutinesElements.addNewBtn, 'click', () => {
            renderRoutineEditor(null);
        });
    } else {
        logger.error('Add new routine button not found');
    }

    if (manageRoutinesElements.importRoutinesBtn && manageRoutinesElements.importForm) {
        addViewListener('manageRoutines', manageRoutinesElements.importRoutinesBtn, 'click', openRoutineImport);
        addViewListener('manageRoutines', manageRoutinesElements.importForm, 'submit', submitRoutineImport);
        addViewListener('manageRoutines', manageRoutinesElements.importCancelBtn, 'click', () => closeRoutineImport());
        addViewListener('manageRoutines', manageRoutinesElements.importCloseBtn, 'click', () => closeRoutineImport());
        addViewListener('manageRoutines', manageRoutinesElements.importModal, 'keydown', handleRoutineImportKeydown);
        addViewListener('manageRoutines', manageRoutinesElements.importInput, 'input', () => {
            if (!routineImportUi.busy) {
                routineImportUi.operation = null;
                setRoutineImportStatus(null);
                renderRoutineImportControls();
            }
        });
    }

    if (manageRoutinesElements.exportRoutinesBtn) {
        addViewListener('manageRoutines', manageRoutinesElements.exportRoutinesBtn, 'click', async () => {
            const user = getCurrentUser();
            if (!user) {
                toast.error(t('routines.action_requires_login'));
                return;
            }

            if (!confirm(t('routines.export_confirm'))) {
                return;
            }

            showLoading(manageRoutinesElements.exportRoutinesBtn, t('routines.export_loading'));
            try {
                if (currentUserRoutines.length === 0) {
                    toast.warning(t('routines.export_empty'));
                    return;
                }

                const exportData = {
                    exportDate: new Date().toISOString(),
                    totalRoutines: currentUserRoutines.length,
                    routines: currentUserRoutines.map(routine => ({
                        id: routine.id,
                        name: routine.name,
                        exercises: routine.exercises,
                        createdAt: routine.createdAt?.toDate?.()?.toISOString() || null,
                        updatedAt: routine.updatedAt?.toDate?.()?.toISOString() || null
                    }))
                };

                const jsonString = JSON.stringify(exportData, null, 2);
                await navigator.clipboard.writeText(jsonString);
                toast.success(t('routines.export_success', { count: currentUserRoutines.length }));

            } catch (error) {
                logger.error('Error exporting routines:', error);
                if (error.name === 'NotAllowedError') {
                    toast.error(t('routines.export_error_clipboard'));
                } else {
                    toast.error(t('routines.export_error'));
                }
            } finally {
                hideLoading(manageRoutinesElements.exportRoutinesBtn);
            }
        });
    } else {
        logger.error('Export routines button not found for attaching event listener.');
    }

    if (manageRoutinesElements.deleteAllRoutinesBtn) {
        addViewListener('manageRoutines', manageRoutinesElements.deleteAllRoutinesBtn, 'click', async () => {
            const user = getCurrentUser();
            if (!user) {
                toast.error(t('routines.action_requires_login'));
                return;
            }

            if (currentUserRoutines.length === 0) {
                toast.warning(t('routines.delete_all_empty'));
                return;
            }

            const confirmMessage = t('routines.delete_all_confirm', { count: currentUserRoutines.length });

            if (!confirm(confirmMessage)) {
                return;
            }

            const expectedKeyword = t('routines.delete_all_prompt_keyword');
            const finalConfirm = prompt(t('routines.delete_all_prompt'));
            if (finalConfirm !== expectedKeyword) {
                toast.info(t('routines.delete_all_cancelled'));
                return;
            }

            showLoading(manageRoutinesElements.deleteAllRoutinesBtn, t('routines.delete_all_loading'));
            try {
                const batch = writeBatch(db);
                let routinesDeletedCount = 0;

                for (const routine of currentUserRoutines) {
                    const routineDocRef = doc(db, 'users', user.uid, 'routines', routine.id);
                    batch.delete(routineDocRef);
                    routinesDeletedCount++;
                }

                if (routinesDeletedCount > 0) {
                    await withRoutineBackupMutation(user.uid, () => batch.commit());
                    firebaseUsageTracker.trackWrite(routinesDeletedCount, 'routines.deleteAll');
                    toast.success(t('routines.delete_all_success', { count: routinesDeletedCount }));

                    await fetchUserRoutines(user, { forceRefresh: true });
                    if (!views.manageRoutines.classList.contains('hidden')) {
                        renderManageRoutinesView(currentUserRoutines);
                    }
                }
            } catch (error) {
                logger.error('Error deleting all routines:', error);
                toast.error(t('routines.delete_all_error'));
                if (error.message && (error.message.includes('Failed to fetch') || error.message.includes('ERR_BLOCKED_BY_CLIENT'))) {
                    loadFirebaseDiagnostics();
                }
            } finally {
                hideLoading(manageRoutinesElements.deleteAllRoutinesBtn);
            }
        });
    } else {
        logger.error('Delete all routines button not found for attaching event listener.');
    }
}

function setupRoutineEditorViewListeners() {
    cleanupViewListeners('routineEditor');

    if (routineEditorElements.addExerciseBtn) {
        addViewListener('routineEditor', routineEditorElements.addExerciseBtn, 'click', () => {
            addExerciseToEditorForm(null);
        });
    }

    if (routineEditorElements.form) {
        addViewListener('routineEditor', routineEditorElements.form, 'submit', async (event) => {
            event.preventDefault();
            const user = getCurrentUser();
            if (!user) {
                toast.error(t('routines.save_requires_login'));
                return;
            }

            const routineId = routineEditorElements.routineIdInput.value;
            const routineName = routineEditorElements.routineNameInput.value.trim();
            if (!routineName) {
                toast.warning(t('routines.name_required'));
                return;
            }

            const exercises = [];
            const exerciseEditors = routineEditorElements.exercisesContainer.querySelectorAll('.routine-exercise-editor');
            exerciseEditors.forEach(editor => {
                const name = editor.querySelector('input[name="ex-name"]').value.trim();
                const type = editor.querySelector('select[name="ex-type"]').value;
                const executionModeInput = editor.querySelector('select[name="ex-execution-mode"]');
                const loadTypeInput = editor.querySelector('select[name="ex-load-type"]');
                const notes = editor.querySelector('textarea[name="ex-notes"]').value.trim();
                let sets = '', reps = '', duration = '';
                let executionMode = null;
                let loadType = null;

                if (type === 'strength') {
                    sets = parseInt(editor.querySelector('input[name="ex-sets"]').value) || 0;
                    reps = editor.querySelector('input[name="ex-reps"]').value.trim();
                    executionMode = normalizeExecutionMode(executionModeInput?.value);
                    loadType = normalizeLoadType(loadTypeInput?.value);
                } else if (type === 'cardio') {
                    duration = editor.querySelector('input[name="ex-duration"]').value.trim();
                }
                if (name) {
                    const exerciseData = { name, type, sets, reps, duration, notes };
                    if (type === 'strength') {
                        exerciseData.executionMode = executionMode;
                        exerciseData.loadType = loadType;
                    }
                    exercises.push(exerciseData);
                }
            });

            if (exercises.length === 0) {
                toast.warning(t('routines.exercises_required'));
                return;
            }

            const routineData = {
                name: routineName,
                exercises: exercises,
                updatedAt: Timestamp.now()
            };

            showLoading(routineEditorElements.saveRoutineBtn, t('routines.save_loading'));
            try {
                if (routineId) {
                    await withRoutineBackupMutation(user.uid, () => setDoc(doc(db, 'users', user.uid, 'routines', routineId), routineData, { merge: true }));
                    firebaseUsageTracker.trackWrite(1, 'routines.update');
                } else {
                    routineData.createdAt = Timestamp.now();
                    await withRoutineBackupMutation(user.uid, () => addDoc(collection(db, 'users', user.uid, 'routines'), routineData));
                    firebaseUsageTracker.trackWrite(1, 'routines.create');
                }
                toast.success(t('routines.save_success'));
                await fetchUserRoutines(user, { forceRefresh: true });
                showView('manageRoutines');
                renderManageRoutinesView(currentUserRoutines);
            } catch (error) {
                logger.error('Error saving routine:', error);
                toast.error(t('routines.save_error'));
                if (error.message && (error.message.includes('Failed to fetch') || error.message.includes('ERR_BLOCKED_BY_CLIENT'))) {
                    loadFirebaseDiagnostics();
                }
            } finally {
                hideLoading(routineEditorElements.saveRoutineBtn);
            }
        });
    }

    if (routineEditorElements.cancelEditRoutineBtn) {
        addViewListener('routineEditor', routineEditorElements.cancelEditRoutineBtn, 'click', () => {
            if (confirm(t('routines.cancel_edit_confirm'))) {
                showView('manageRoutines');
            }
        });
    }

    if (routineEditorElements.deleteRoutineBtn) {
        addViewListener('routineEditor', routineEditorElements.deleteRoutineBtn, 'click', async () => {
            const routineId = routineEditorElements.deleteRoutineBtn.dataset.routineId;
            const user = getCurrentUser();
            if (!routineId || !user) return;

            const routineToDelete = currentUserRoutines.find(r => r.id === routineId);
            if (!routineToDelete) {
                toast.error(t('routines.not_found'));
                return;
            }

            if (confirm(t('routines.delete_confirm', { name: routineToDelete.name }))) {
                showLoading(routineEditorElements.deleteRoutineBtn, t('routines.delete_loading'));
                try {
                    await withRoutineBackupMutation(user.uid, () => deleteDoc(doc(db, 'users', user.uid, 'routines', routineId)));
                    firebaseUsageTracker.trackWrite(1, 'routines.deleteOne');
                    toast.success(t('routines.delete_success'));
                    await fetchUserRoutines(user, { forceRefresh: true });
                    showView('manageRoutines');
                    renderManageRoutinesView(currentUserRoutines);
                } catch (error) {
                    logger.error('Error deleting routine:', error);
                    toast.error(t('routines.delete_error'));
                    if (error.message && (error.message.includes('Failed to fetch') || error.message.includes('ERR_BLOCKED_BY_CLIENT'))) {
                        loadFirebaseDiagnostics();
                    }
                } finally {
                    hideLoading(routineEditorElements.deleteRoutineBtn);
                }
            }
        });
    }
}

function setupHistoryViewListeners() {
    // Ensure clean slate for history listeners
    cleanupViewListeners('history');
    initHistoryManager();
}

function setupProgressViewListeners() {
    cleanupViewListeners('progress');

    // Add event listeners using the event manager
    if (progressElements.exerciseSelect) {
        addViewListener('progress', progressElements.exerciseSelect, 'change', handleExerciseChange);
    }

    if (progressElements.metricSelect) {
        addViewListener('progress', progressElements.metricSelect, 'change', updateChart);
    }

    if (progressElements.periodSelect) {
        addViewListener('progress', progressElements.periodSelect, 'change', updateChart);
    }
}

// Register view initializers so they run whenever a view is shown
registerViewInitializer('dashboard', setupDashboardViewListeners);
registerViewInitializer('session', setupSessionViewListeners);
registerViewInitializer('manageRoutines', setupManageRoutinesViewListeners);
registerViewInitializer('routineEditor', setupRoutineEditorViewListeners);
registerViewInitializer('history', setupHistoryViewListeners);
registerViewInitializer('progress', setupProgressViewListeners);

// --- Event Listeners ---

// Navigation
navButtons.dashboard.addEventListener('click', () => {
    showView('dashboard');
    const currentUser = getCurrentUser();
    fetchUserRoutines(currentUser);
    checkAndOfferResumeSession(currentUserRoutines);
    updateCalendarView();
    refreshDailyHub(currentUser).catch((error) => {
        logger.warn('Could not refresh daily hub on dashboard navigation:', error);
    });
});
navButtons.manageRoutines.addEventListener('click', () => {
    showView('manageRoutines');
    renderManageRoutinesView(currentUserRoutines);
});
navButtons.history.addEventListener('click', () => {
    showView('history');
    fetchAndRenderHistory();
});
navButtons.progress.addEventListener('click', () => {
    showView('progress');
    loadProgressData();
});
navButtons.logout.addEventListener('click', handleLogout);

offlineManager.addListener(async isOnline => {
    refreshProgressCompleteness(isOnline);
    if (!isOnline) applyDailyHubCompleteness(false);
    if (routineImportUi.open && routineImportUi.busy && routineImportUi.awaitingWrite) {
        const operation = routineImportUi.operation;
        setRoutineImportStatus(isOnline ? 'routines.import_progress' : 'routines.import_pending_connection', {
            count: operation?.nextIndex || 0,
            total: operation?.entries.length || 0,
        });
    }
    const user = getCurrentUser();
    const scope = user ? captureAccountScope(user.uid) : null;
    if (isOnline && user) {
        await recoverSessionInvalidations(db, user.uid);
        if (!isAccountScopeCurrent(scope, getCurrentUser()?.uid)) return;
        await weeklyPreferencesManager.fetch(user, { forceRefresh: true });
        if (!isAccountScopeCurrent(scope, getCurrentUser()?.uid)) return;
        invalidateHistoryCache(); invalidateCalendar();
        await Promise.all([invalidateProgressCache(user.uid), localFirstCache.clearByPrefix(`calendar:${user.uid}:`)]);
        if (!isAccountScopeCurrent(scope, getCurrentUser()?.uid)) return;
        await initializeExerciseCache(user);
        if (!isAccountScopeCurrent(scope, getCurrentUser()?.uid)) return;
        updateCalendarView();
        if (!views.history.classList.contains('hidden')) await fetchAndRenderHistory();
        if (!isAccountScopeCurrent(scope, getCurrentUser()?.uid)) return;
        if (!views.progress.classList.contains('hidden')) { await loadExerciseList(); await updateChart(); }
    }
    if (user && !isAccountScopeCurrent(scope, getCurrentUser()?.uid)) return;
    weeklyPreferencesManager.updateConflictNotice();
    await refreshDailyHub(user, { forceRefresh: true }).catch((error) => {
        logger.warn('Could not refresh daily hub after connectivity change:', error);
    });
});

offlineManager.addQueueListener?.(async () => {
    weeklyPreferencesManager.updateConflictNotice();
    // An ACK can precede the session publisher. It changes queue presentation,
    // not the session generation. Accepted mutations refresh through their shared
    // publisher; an idle rejected attempt may need the targeted repair below.
    // Preference producers already recompute their own state.
    dailyHubManager.refreshSyncState();
    const user = getCurrentUser();
    if (!user) return;
    const scope = captureAccountScope(user.uid);
    const canRepair = () => isAccountScopeCurrent(scope, getCurrentUser()?.uid) && offlineManager.checkOnline()
        && offlineManager.queueViewVerified && !offlineManager.isProcessing && !offlineManager.executingIds.size
        && !offlineManager.stagedIds.size && !offlineManager.unknownIds.size && !offlineManager.pendingAcknowledgements.size
        && offlineManager.pendingOperations.some(entry => entry.descriptor?.payload?.userId === user.uid
            && ['session.save', 'quicklog.save', 'session.delete', 'session.edit'].includes(entry.descriptor.type));
    if (!canRepair()) return;
    try {
        const key = `daily-hub:${user.uid}:weekly`;
        // A rejected attempt can evict a snapshot without publishing a mutation.
        // Verify its fences and repair only an absent durable snapshot after the
        // dispatcher becomes idle; an acceptance ACK must not duplicate reads.
        await localFirstCache.getEntry(key, { requireVerified: true });
        const persisted = await localFirstCache.getPersistedEntries(key);
        if (!canRepair() || persisted.some(entry => entry.key === key)) return;
        await refreshDailyHub(user, { forceRefresh: true, skipOutcomeFinalization: true });
    } catch (error) {
        logger.warn('Retained write snapshot recovery deferred:', error);
    }
});

// Set up auto-save for session form
setupSessionAutoSave();

// Session detail modal
if (sessionDetailModal.closeBtn) {
    sessionDetailModal.closeBtn.addEventListener('click', hideSessionDetail);
} else {
    logger.error('Session detail modal close button not found');
}

if (sessionDetailModal.modal) {
    window.addEventListener('click', (event) => {
        if (event.target === sessionDetailModal.modal) hideSessionDetail();
    });
} else {
    logger.error('Session detail modal not found');
}

// Event listener for edit clicks bubbled up from ui.js
document.addEventListener('editRoutineClicked', (event) => {
    const routineId = event.detail.routineId;
    const routineToEdit = currentUserRoutines.find(r => r.id === routineId);
    if (routineToEdit) {
        renderRoutineEditor(routineToEdit);
    } else {
        toast.error(t('routines.edit_not_found'));
    }
});

// Manage Routines - duplicate listener removed (already exists above)


// PWA Service Worker and Storage Manager Initialization
if ('serviceWorker' in navigator) {
    window.addEventListener('load', async () => {
        // Register before version detection so a waiting worker can be activated
        // through one coherent release transition.
        try {
            const swPath = new URL('sw.js', window.location.href).pathname;
            const existing = await navigator.serviceWorker.getRegistration?.(swPath);
            const registration = existing || await navigator.serviceWorker.register(swPath, { updateViaCache: 'none' });
            registerServiceWorkerUpdates(registration);
            logger.info('ServiceWorker registered.', registration);
        } catch (error) {
            logger.error('ServiceWorker registration failed:', error);
            if (error.name === 'TypeError' && error.message.includes('Failed to register') && error.message.includes('404')) {
                logger.warn('This may be due to a missing service worker file or an ad blocker.');
            }
        }

        // Initialize version control after registration so metadata is checked
        // against the same update lifecycle as the installed client.
        try {
            const versionResult = await initVersionControl();
            logger.info('Version control initialized:', versionResult);

            // Check for backup session that might need restoration after update
            checkForBackupSession();
        } catch (error) {
            logger.error('Version control initialization failed:', error);
        }

        // Initialize modern storage management
        try {
            await storageManager.initialize();
        } catch (error) {
            logger.error('Storage manager initialization failed:', error);
        }
    });

    // Add an error handler for Firestore connection errors
    window.addEventListener('error', function(event) {
        const errorText = event.message || '';
        if (errorText.includes('ERR_BLOCKED_BY_CLIENT') ||
            (event.filename && event.filename.includes('firestore.googleapis.com'))) {
            logger.warn('Detected possible content blocker interfering with Firebase connections. ' +
                        'This may affect app functionality.');
            loadFirebaseDiagnostics();
        }
    });
}

// --- Version Management UI ---
const versionInfoElement = document.getElementById('app-version-info');
const forceUpdateBtn = document.getElementById('force-update-btn');

if (versionInfoElement) {
    (async () => {
        try {
            const version = await getCurrentVersion();
            versionInfoElement.textContent = `v${version}`;
        } catch (error) {
            logger.error('Error getting version for UI:', error);
            versionInfoElement.textContent = 'v1.0.2';
        }
    })();
}

if (forceUpdateBtn) {
    forceUpdateBtn.addEventListener('click', async () => {
        if (confirm(t('version.force_update_confirm'))) {
            await forceAppUpdate();
        }
    });
}

// SINGLE POINT OF INITIALIZATION for ThemeManager
document.addEventListener('DOMContentLoaded', () => {
    initI18n({ persist: true, apply: true });
    setupLanguageSelector();

    onLanguageChange(() => {
        const languageSelectElement = getLanguageSelectElement();
        if (languageSelectElement) {
            languageSelectElement.value = getLanguage();
        }
        renderRoutineImportStatus();
        renderRoutineImportControls();

        const currentUser = getCurrentUser();
        if (currentUser && dashboardElements.currentDate) {
            dashboardElements.currentDate.textContent = formatDate(calendarNow());
        }

        refreshVisibleViewForLanguage(currentUser).catch((error) => {
            logger.warn('Could not refresh visible views after language change:', error);
        });
    });

    if (!themeManager) {
        try {
            themeManager = new ThemeManager();
            logger.info('Theme manager initialized');
        } catch (error) {
            logger.error('Theme manager initialization failed:', error);
        }
    }

    // Initialize offline detection
    if (!savedWorkoutApplication) savedWorkoutApplication = initSavedWorkoutApplication({ projectId: firebaseProjectId });
    offlineManager.init();

    // Initialize local-first cache store in the background
    localFirstCache.initialize().catch((error) => {
        logger.warn('Local cache initialization failed:', error);
    });

    // Initialize modules
    initScrollToTop();
    initSettings();
    if (!backupApplication) backupApplication = initBackupApplication({ projectId: firebaseProjectId });
    setupWeeklyTargetSettingsControls();
});

showView('auth');

// --- Progress Functions ---

/**
 * Loads data for the progress view
 */
async function loadProgressData() {
    try {
        await loadExerciseList();
    } catch (error) {
        logger.error('Error loading progress data:', error);
        resetProgressView();
    }
}

// Export for module compatibility
export { currentUserRoutines, fetchUserRoutines };

