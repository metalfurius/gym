(() => {
    if (globalThis.__gymPwaStorageObserved) return;
    globalThis.__gymPwaStorageObserved = true;
    const emit = value => {
        try { globalThis.__gymPwaObserve(JSON.stringify(value)); } catch {}
    };
    emit({ kind: 'observer-installed', at: Date.now(), readyState: document.readyState,
        url: location.origin + location.pathname });
    for (const method of ['setItem', 'removeItem', 'clear']) {
        const original = Storage.prototype[method];
        Storage.prototype[method] = function (...args) {
            try {
                const key = String(args[0] ?? '');
                if (this === globalThis.localStorage && (method === 'clear'
                    || key.startsWith('gymTracker_inProgressSession') || key === 'gym-tracker-backup-session')) {
                    emit({ kind: 'draft-storage-mutation', method, key: method === 'clear' ? '' : key,
                        at: Date.now(), revision: document.querySelector('meta[name="gym-release-revision"]')?.content || null,
                        valueLength: method === 'setItem' ? String(args[1]).length : null,
                        frames: String(new Error().stack || '').split('\n')
                            .filter(line => line.includes('https://codeoverdose.es/gym/'))
                            .map(line => line.replace(/\?[^)\s]*/g, '')).slice(0, 10) });
                }
            } catch {}
            return Reflect.apply(original, this, args);
        };
    }
})();
