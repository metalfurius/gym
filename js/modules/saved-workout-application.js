import { getCurrentUser } from '../utils/auth-state.js';
import { captureAccountScope, getAccountOwnerId, subscribeAccountSession } from '../utils/account-scope.js';
import { localFirstCache } from '../utils/local-first-cache.js';
import { offlineManager } from '../utils/offline-manager.js';
import { publishSessionMutation } from '../utils/session-mutations.js';
import { firebaseUsageTracker } from '../utils/firebase-usage-tracker.js';
import { createSavedWorkoutRepository } from '../utils/saved-workout-repository.js';
import { SavedWorkoutService } from '../utils/saved-workout-service.js';
import { clearSavedWorkoutOverlays } from '../utils/saved-workout-overlays.js';
import { initSavedWorkoutEditor } from './saved-workout-editor.js';
import { t, onLanguageChange } from '../i18n.js';
import { getSavedWorkoutOverlays } from '../utils/saved-workout-overlays.js';
import { logger } from '../utils/logger.js';

let application = null;
export function openSavedWorkoutEditor(sessionId, opener) {
    return application?.ui?.open(sessionId, opener);
}
export function initSavedWorkoutApplication({
    projectId,
    queue = offlineManager,
    cache = localFirstCache,
    fetchImpl = globalThis.fetch,
    root = document,
} = {}) {
    if (application) return application;
    const ownerKey = () => {
        const uid = getCurrentUser()?.uid;
        return uid && getAccountOwnerId() === uid
            ? JSON.stringify([uid, captureAccountScope(uid, { mutations: false }).generation])
            : null;
    };
    let signature = '';
    const pendingPanel = root.querySelector('#saved-workout-pending');
    function renderPending() {
        if (!pendingPanel) return;
        const list = pendingPanel.querySelector('ul');
        list.replaceChildren();
        const overlays = ownerKey() ? getSavedWorkoutOverlays(getCurrentUser().uid) : new Map();
        pendingPanel.hidden = overlays.size === 0;
        for (const [sessionId, overlay] of overlays) {
            const item = document.createElement('li');
            const button = document.createElement('button');
            button.type = 'button';
            button.dataset.action = 'edit-session';
            button.dataset.sessionId = sessionId;
            button.textContent = `${overlay.document.fields.nombreEntrenamiento?.stringValue || sessionId} · ${t(overlay.conflict ? 'edit.marker_conflict' : 'edit.marker_pending')}`;
            item.append(button);
            list.append(item);
        }
    }
    const keyFor = overlays =>
        JSON.stringify([...overlays].map(([id, value]) => [id, value.operationId, value.conflict]));
    const service = new SavedWorkoutService({
        getUser: getCurrentUser,
        queue,
        cache,
        repository: createSavedWorkoutRepository({
            projectId,
            fetchImpl,
            trackRead: (count, label) => firebaseUsageTracker.trackRead(count, label),
            trackWrite: (count, label) => firebaseUsageTracker.trackWrite(count, label),
        }),
        publish: async (detail, options) => {
            signature = keyFor(await service.refresh());
            renderPending();
            return publishSessionMutation(detail, options);
        },
    });
    const unsubscribe = subscribeAccountSession(() => {
        clearSavedWorkoutOverlays();
        signature = '';
        renderPending();
    });
    const ui = initSavedWorkoutEditor({ service, root, getOwnerKey: ownerKey, subscribeAuth: subscribeAccountSession });
    const restore = async ({ announce = false } = {}) => {
        if (!ownerKey()) return;
        const overlays = await service.refresh();
        const next = keyFor(overlays);
        renderPending();
        if (announce && signature !== next) {
            signature = next;
            await publishSessionMutation(
                {
                    userId: getCurrentUser().uid,
                    kind: 'edit',
                    source: 'saved_editor_queue',
                    pending: overlays.size > 0,
                },
                { invalidationVerified: true }
            );
        } else signature = next;
    };
    const unsubscribeQueue = queue.addQueueListener(() =>
        restore({ announce: true }).catch(error => {
            logger.warn('Saved edits could not refresh the owned durable drafts:', error);
        })
    );
    const openPending = event => {
        const button = event.target.closest('button[data-action="edit-session"]');
        if (button) ui?.open(button.dataset.sessionId, button);
    };
    pendingPanel?.addEventListener('click', openPending);
    const unsubscribeLanguage = onLanguageChange(renderPending);
    application = {
        service,
        ui,
        restore,
        destroy() {
            unsubscribe();
            unsubscribeQueue?.();
            unsubscribeLanguage();
            pendingPanel?.removeEventListener('click', openPending);
            ui?.destroy();
            application = null;
        },
    };
    return application;
}
