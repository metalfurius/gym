// The unchanged web peer may only reach the runner's own emulators.
const real = globalThis.fetch;
const routes = new Map([
    ['https://identitytoolkit.googleapis.com', 'http://127.0.0.1:9099/identitytoolkit.googleapis.com'],
    ['https://firestore.googleapis.com', 'http://127.0.0.1:8189'],
]);
globalThis.fetch = (input, options) => {
    const url = new URL(String(input));
    const target = routes.get(url.origin);
    if (!target) throw new Error('Rehearsal fetch denied');
    return real(`${target}${url.pathname}${url.search}`, { ...options, redirect: 'error' });
};
