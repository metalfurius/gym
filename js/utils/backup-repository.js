import { encodeBackupDocument } from './backup-codec.js';

export const BACKUP_COLLECTIONS = Object.freeze(['sesiones_entrenamiento', 'routines']);

// Dedicated raw server reads: no normalizer, date filter, UI limit, SDK cache or
// auth storage is an export source. Firebase ID tokens still enforce user rules.
export function createBackupRepository({ projectId, fetchImpl = globalThis.fetch, pageSize = 100, trackRead = () => {} }) {
    if (typeof projectId !== 'string' || !/^[a-z0-9][a-z0-9-]{0,62}$/.test(projectId)) {
        throw new Error('Invalid backup project');
    }
    if (!Number.isInteger(pageSize) || pageSize < 1 || pageSize > 1000) throw new Error('Invalid backup page size');
    const root = `projects/${projectId}/databases/(default)/documents`;

    function ownerPath(scope) {
        if (!scope || typeof scope.uid !== 'string' || !scope.uid || /[/]/.test(scope.uid)
            || ['.', '..'].includes(scope.uid)) throw new Error('Invalid backup owner');
        return `${root}/users/${scope.uid}`;
    }

    async function request(scope, relativePath, { signal, pageToken } = {}) {
        scope.assertCurrent();
        const owner = ownerPath(scope);
        const url = new URL(`https://firestore.googleapis.com/v1/${root}/users/${encodeURIComponent(scope.uid)}/${relativePath}`);
        if (pageToken !== undefined) {
            url.searchParams.set('pageSize', String(pageSize));
            url.searchParams.set('orderBy', '__name__ asc');
            if (pageToken) url.searchParams.set('pageToken', pageToken);
        }
        signal?.throwIfAborted();
        const token = await scope.getIdToken();
        scope.assertCurrent();
        signal?.throwIfAborted();
        const response = await fetchImpl(url.toString(), {
            headers: { Authorization: `Bearer ${token}` }, signal, cache: 'no-store',
            credentials: 'omit', redirect: 'error',
        });
        scope.assertCurrent();
        signal?.throwIfAborted();
        if (response.status === 404 && relativePath === 'app_data/user_preferences') return { missing: true, owner };
        if (!response.ok) throw new Error(`Backup server request failed (HTTP ${response.status})`);
        const payload = await response.json();
        scope.assertCurrent();
        signal?.throwIfAborted();
        if (!payload || typeof payload !== 'object' || Array.isArray(payload) || payload.error) {
            throw new Error('Invalid backup server response');
        }
        return { payload, owner };
    }

    return {
        pageSize,
        async listPage(scope, collection, { pageToken = '', signal } = {}) {
            if (!BACKUP_COLLECTIONS.includes(collection)) throw new Error('Unsupported backup collection');
            const { payload, owner } = await request(scope, collection, { pageToken, signal });
            if (payload.documents !== undefined && !Array.isArray(payload.documents)) throw new Error('Invalid backup documents');
            if (payload.nextPageToken !== undefined && typeof payload.nextPageToken !== 'string') throw new Error('Invalid backup cursor');
            const records = (payload.documents || []).map(document => encodeBackupDocument(document, `${owner}/${collection}`));
            trackRead(records.length || 1, `backup.${collection}.page`);
            // A short (or even empty) page is not EOF if the server supplies a token.
            return { records, nextPageToken: payload.nextPageToken || null, eof: !payload.nextPageToken };
        },
        async readPreferences(scope, { signal } = {}) {
            const { payload, owner, missing } = await request(scope, 'app_data/user_preferences', { signal });
            trackRead(1, 'backup.preferences');
            if (missing) return { exists: false, record: null };
            const record = encodeBackupDocument(payload, `${owner}/app_data`);
            if (record.id !== 'user_preferences') throw new Error('Invalid backup preference document');
            return { exists: true, record };
        },
    };
}
