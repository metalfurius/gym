import './backup-translations.js';
import { t, getLocale } from '../i18n.js';

const collectionLabels = {
    sesiones_entrenamiento: 'backup.sessions', routines: 'backup.routines', user_preferences: 'backup.preferences',
};

export function downloadBackupJson(backup) {
    const blob = new Blob([`${JSON.stringify(backup, null, 2)}\n`], { type: 'application/json' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `gym-backup-${backup.source}-${backup.exportedAt.slice(0, 10)}.json`;
    document.body.appendChild(link);
    link.click();
    link.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1_000);
}

export function initBackupExport({ service, getOwnerContext, subscribeAuth = () => () => {},
    subscribeData = () => () => {},
    root = document, downloadFile = downloadBackupJson }) {
    const section = root.querySelector('#backup-export-section');
    if (!section) return null;
    if (typeof service?.exportCloud !== 'function' || typeof service?.exportLocal !== 'function'
        || typeof getOwnerContext !== 'function') throw new Error('Backup UI requires injected export and owner adapters');
    section.hidden = false;
    const source = section.querySelector('#backup-source');
    const start = section.querySelector('#backup-prepare');
    const cancelButton = section.querySelector('#backup-cancel');
    const download = section.querySelector('#backup-download');
    const status = section.querySelector('#backup-status');
    const summary = section.querySelector('#backup-summary');
    const listeners = [];
    let sequence = 0;
    let controller = null;
    let prepared = null;
    let preparedOwner = null;
    let statusKey = 'backup.idle';
    let statusParameters = {};
    let destroyed = false;
    const ownerKey = () => {
        const context = getOwnerContext();
        return typeof context?.uid === 'string' && context.uid && Number.isSafeInteger(context.generation) && context.generation >= 0
            ? JSON.stringify([context.uid, context.generation]) : null;
    };
    let previousOwner = ownerKey();
    const cloudOption = source.querySelector('option[value="cloud"]');
    cloudOption.disabled = !navigator.onLine;
    if (!navigator.onLine) source.value = 'local-only';

    function listen(node, type, handler) {
        node.addEventListener(type, handler);
        listeners.push(() => node.removeEventListener(type, handler));
    }

    function setStatus(key, parameters = {}) {
        statusKey = key;
        statusParameters = parameters;
        status.textContent = t(key, key === 'backup.preparing'
            ? { ...parameters, collection: t(collectionLabels[parameters.collection]) } : parameters);
    }

    function busy(value) {
        section.setAttribute('aria-busy', String(value));
        start.disabled = value || !ownerKey();
        source.disabled = value;
        cancelButton.hidden = !value;
    }

    function reset(key) {
        sequence++;
        controller?.abort();
        controller = null;
        prepared = null;
        preparedOwner = null;
        summary.replaceChildren();
        summary.hidden = true;
        download.hidden = true;
        busy(false);
        setStatus(key);
    }

    function renderSummary() {
        summary.replaceChildren();
        for (const [name, collection] of Object.entries(prepared.collections)) {
            const line = document.createElement('li');
            line.textContent = name === 'user_preferences' && collection.exists === null
                ? t('backup.preferences_unknown')
                : name === 'user_preferences' && !collection.exists ? t('backup.preferences_missing')
                    : t('backup.count', { collection: t(collectionLabels[name]), count: collection.count });
            const date = document.createElement('span');
            const asOf = collection.dataAsOf;
            date.textContent = ` — ${asOf ? t('backup.as_of', { date: new Date(asOf).toLocaleString(getLocale()) }) : t('backup.unknown_date')}`;
            line.appendChild(date);
            summary.appendChild(line);
        }
        const pending = document.createElement('li');
        pending.textContent = t(prepared.excludedPendingMutations.count === 1 ? 'backup.pending_one' : 'backup.pending',
            { count: prepared.excludedPendingMutations.count });
        summary.appendChild(pending);
        if (prepared.localCopySaved === false) {
            const warning = document.createElement('li');
            warning.textContent = t('backup.local_unsaved');
            summary.appendChild(warning);
        }
        summary.hidden = false;
    }

    async function prepare() {
        if (destroyed) return;
        const owner = ownerKey();
        if (!owner) { reset('backup.login'); return; }
        reset('backup.idle');
        const currentSequence = sequence;
        controller = new AbortController();
        const signal = controller.signal;
        const requestedSource = source.value;
        let focusStart = false;
        busy(true);
        // Disabling the focused Prepare button drops native browser focus to
        // the body. Keep focus inside the section so Escape reaches Cancel.
        cancelButton.focus();
        setStatus('backup.starting');
        try {
            if (!['cloud', 'local-only'].includes(requestedSource)) throw new Error(t('backup.invalid_data'));
            const result = requestedSource === 'cloud'
                ? await service.exportCloud({ signal, onProgress: progress => {
                    if (sequence === currentSequence && ownerKey() === owner) {
                        setStatus('backup.preparing', progress);
                    }
                } })
                : await service.exportLocal({ signal });
            if (sequence !== currentSequence || ownerKey() !== owner) return;
            if (result?.owner?.uid !== getOwnerContext()?.uid || result.source !== requestedSource
                || typeof result.complete !== 'boolean' || (result.source === 'local-only' && result.complete)
                || Object.keys(result.collections || {}).sort().join(',') !== 'routines,sesiones_entrenamiento,user_preferences'
                || Object.values(result.collections).some(collection => !Array.isArray(collection.records)
                    || !Number.isSafeInteger(collection.count) || collection.count !== collection.records.length)
                || !Number.isSafeInteger(result.excludedPendingMutations?.count) || result.excludedPendingMutations.count < 0) {
                throw new Error(t('backup.invalid_data'));
            }
            prepared = result;
            preparedOwner = owner;
            renderSummary();
            setStatus(result.source === 'local-only'
                ? Object.values(result.collections).every(collection => collection.dataAsOf === null) ? 'backup.no_local' : 'backup.local_warning'
                : result.complete ? 'backup.complete' : 'backup.changed');
            download.hidden = false;
            status.focus();
        } catch (error) {
            if (sequence === currentSequence && ownerKey() === owner) {
                setStatus(signal.aborted ? 'backup.cancelled' : error.code === 'backup/data-changed' ? 'backup.data_changed' : 'backup.error', { message: error.message });
                focusStart = true;
            }
        } finally {
            if (sequence === currentSequence) {
                controller = null;
                busy(false);
                if (focusStart) start.focus();
            }
        }
    }

    listen(start, 'click', prepare);
    listen(cancelButton, 'click', () => { reset('backup.cancelled'); start.focus(); });
    listen(source, 'change', () => reset(ownerKey() ? 'backup.idle' : 'backup.login'));
    listen(download, 'click', () => {
        if (!prepared || preparedOwner !== ownerKey()) {
            reset('backup.account_changed');
            (ownerKey() ? start : status).focus();
            return;
        }
        try { downloadFile(prepared); }
        catch (error) { setStatus('backup.download_error', { message: error.message }); status.focus(); }
    });
    listen(section, 'keydown', event => {
        if (event.key === 'Escape' && controller) {
            event.preventDefault();
            event.stopPropagation();
            reset('backup.cancelled');
            start.focus();
        }
    });
    listen(window, 'pagehide', () => reset('backup.idle'));
    listen(window, 'offline', () => {
        cloudOption.disabled = true;
        if (source.value === 'cloud') {
            source.value = 'local-only';
            reset(ownerKey() ? 'backup.offline_local' : 'backup.login');
            if (section.contains(document.activeElement)) (ownerKey() ? start : status).focus();
        }
    });
    listen(window, 'online', () => { cloudOption.disabled = false; });
    listen(window, 'languageChanged', () => {
        setStatus(statusKey, statusParameters);
        if (prepared) renderSummary();
    });
    const unsubscribe = subscribeAuth(() => {
        if (destroyed) return;
        const owner = ownerKey();
        if (owner !== previousOwner) {
            const hadFocus = section.contains(document.activeElement);
            reset(owner ? 'backup.account_changed' : 'backup.login');
            if (hadFocus) (owner ? start : status).focus();
        }
        previousOwner = owner;
        busy(!!controller);
    });
    const unsubscribeData = subscribeData(reason => {
        if (destroyed || (reason === 'queue' && !prepared)) return;
        const hadFocus = section.contains(document.activeElement);
        reset(ownerKey() ? 'backup.data_changed' : 'backup.login');
        if (hadFocus) (ownerKey() ? start : status).focus();
    });
    busy(false);
    setStatus(ownerKey() ? 'backup.idle' : 'backup.login');
    return { prepare, destroy() {
        if (destroyed) return;
        destroyed = true;
        reset('backup.idle'); listeners.forEach(remove => remove()); unsubscribe?.(); unsubscribeData?.();
        section.hidden = true;
    } };
}
