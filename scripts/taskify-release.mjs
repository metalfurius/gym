import crypto from 'node:crypto';
import fs from 'node:fs/promises';
import path from 'node:path';

const ASSET = /^(?:index\.html|styles\.css|manifest\.json|src\/(?:[A-Za-z0-9_-]+\/)*[A-Za-z0-9_-]+\.(?:js|css)|icons\/[A-Za-z0-9_-]+\.(?:png|ico))$/;
export const TASKIFY_REVISION = /^taskify-[a-f0-9]{64}$/;
const hash = value => crypto.createHash('sha256').update(value).digest('hex');

export function validateTaskifyMetadata(metadata, expectedRevision = '') {
    if (!metadata || metadata.schemaVersion !== 1 || metadata.application !== 'taskify' ||
        metadata.basePath !== '/Tasks/' || metadata.entrypoint !== 'index.html' ||
        !TASKIFY_REVISION.test(metadata.revision || '') ||
        (expectedRevision && metadata.revision !== expectedRevision)) {
        throw new Error('Invalid Taskify release identity, scope or revision');
    }
    if (!metadata.assets || Array.isArray(metadata.assets) || typeof metadata.assets !== 'object') {
        throw new Error('Taskify release has no asset map');
    }
    const names = Object.keys(metadata.assets);
    if (names.length < 5 || names.length > 500) throw new Error('Taskify asset count is outside its bounded contract');
    for (const name of names) {
        if (!ASSET.test(name) || !/^[a-f0-9]{64}$/.test(metadata.assets[name])) {
            throw new Error('Invalid Taskify asset path or hash: ' + name);
        }
    }
    for (const required of ['index.html', 'manifest.json', 'styles.css', 'src/index.js', 'src/components/ui/installPrompt.js']) {
        if (!Object.hasOwn(metadata.assets, required)) throw new Error('Missing Taskify runtime entry: ' + required);
    }
    if (!Array.isArray(metadata.requests) || metadata.requests.length > 1000 ||
        new Set(metadata.requests).size !== metadata.requests.length) throw new Error('Invalid Taskify exact request graph');
    for (const request of metadata.requests) {
        if (typeof request !== 'string') throw new Error('Invalid Taskify request path');
        const pieces = request.split('?');
        if (pieces.length > 2 || !ASSET.test(pieces[0]) ||
            !Object.hasOwn(metadata.assets, pieces[0]) ||
            (pieces.length === 2 && !/^v=[A-Za-z0-9_-]+$/.test(pieces[1]))) {
            throw new Error('Taskify request escapes its fixed asset/query scope: ' + request);
        }
    }
    return metadata;
}

export function taskifyUrls(metadata) {
    validateTaskifyMetadata(metadata);
    return [...new Set(['', 'index.html', 'site-revision.json', ...Object.keys(metadata.assets), ...metadata.requests])].sort();
}

async function walk(root, directory) {
    const names = [];
    for (const entry of await fs.readdir(path.join(root, directory), { withFileTypes: true })) {
        const name = directory + '/' + entry.name;
        if (entry.isSymbolicLink()) throw new Error('Taskify symlink is not a release asset: ' + name);
        if (entry.isDirectory()) names.push(...await walk(root, name));
        else if (entry.isFile() && ASSET.test(name)) names.push(name);
        else throw new Error('Unexpected Taskify runtime path: ' + name);
    }
    return names;
}

export async function readTaskifyTarget(root) {
    // Never execute a target checkout's build scripts in this credentialed control plane.
    const metadata = validateTaskifyMetadata(JSON.parse(await fs.readFile(path.join(root, 'site-revision.json'), 'utf8')));
    const names = ['index.html', 'styles.css', 'manifest.json', ...await walk(root, 'src'), ...await walk(root, 'icons')].sort();
    if (JSON.stringify(names) !== JSON.stringify(Object.keys(metadata.assets).sort())) {
        throw new Error('Taskify metadata omits or adds runtime assets');
    }
    const files = {};
    for (const name of names) {
        if (!(await fs.lstat(path.join(root, name))).isFile()) throw new Error('Taskify asset is not regular: ' + name);
        files[name] = await fs.readFile(path.join(root, name));
        if (hash(files[name]) !== metadata.assets[name]) throw new Error('Taskify checkout hash mismatch: ' + name);
    }
    const index = files['index.html'].toString('utf8');
    const marker = '<meta name="taskify-release" content="' + metadata.revision + '">';
    if (index.split(marker).length !== 2) throw new Error('Taskify checkout HTML revision disagrees');
    const normalized = index.replace(marker, '<meta name="taskify-release" content="__TASKIFY_REVISION__">');
    const inputs = Object.fromEntries(names.map(name => [name, name === 'index.html' ? hash(normalized) : metadata.assets[name]]));
    if ('taskify-' + hash(JSON.stringify(inputs)) !== metadata.revision) throw new Error('Taskify content-derived revision disagrees');
    const manifest = JSON.parse(files['manifest.json'].toString('utf8'));
    if (manifest.id !== '/Tasks/' || manifest.scope !== './' || manifest.start_url !== './' || manifest.display !== 'standalone') {
        throw new Error('Taskify web manifest identity or navigation scope changed');
    }
    const requests = new Set();
    function check(from, ref) {
        if (!ref || ref.startsWith('#') || /^(?:https:|data:)/.test(ref)) return;
        if (/^(?:[a-z][a-z0-9+.-]*:|\/)/i.test(ref) || /[%\\]/.test(ref)) throw new Error('Invalid Taskify local reference');
        const url = new URL(ref, 'https://codeoverdose.es/Tasks/' + from);
        const name = url.pathname.slice('/Tasks/'.length);
        if (!url.pathname.startsWith('/Tasks/') || !ASSET.test(name) || !Object.hasOwn(files, name)) {
            throw new Error('Taskify reference escapes the runtime graph: ' + ref);
        }
        if (url.search && !/^\?v=[A-Za-z0-9_-]+$/.test(url.search)) throw new Error('Invalid Taskify reference query');
        requests.add(name + url.search);
    }
    for (const match of index.matchAll(/\b(?:src|href)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=\x60<>]+))/gi)) check('index.html', match[1] ?? match[2] ?? match[3]);
    for (const name of names) {
        const source = files[name].toString('utf8');
        if (name.endsWith('.js')) {
            for (const match of source.matchAll(/(?:\bfrom\s*|\bimport\s*(?:\(\s*)?)(['"])([^'"]+)\1/g)) check(name, match[2]);
        } else if (name.endsWith('.css')) {
            for (const match of source.matchAll(/url\(\s*['"]?([^'")\s]+)['"]?\s*\)/g)) check(name, match[1]);
            for (const match of source.matchAll(/@import\s+(['"])([^'"]+)\1/gi)) check(name, match[2]);
        }
    }
    for (const icon of manifest.icons || []) check('manifest.json', icon.src);
    if (JSON.stringify([...requests].sort()) !== JSON.stringify([...metadata.requests].sort())) {
        throw new Error('Taskify metadata omits or adds exact runtime query references');
    }
    return { metadata, index };
}

export function validateTaskifyResponses(local, responses, normalizeHtml) {
    const { metadata, index } = local;
    const remote = JSON.parse(responses['site-revision.json'].buffer.toString('utf8'));
    if (JSON.stringify(remote) !== JSON.stringify(metadata)) throw new Error('Taskify canonical metadata is stale or mixed');
    for (const request of taskifyUrls(metadata)) {
        const response = responses[request];
        if (!response) throw new Error('Taskify response missing: ' + request);
        const name = request.split('?')[0] || 'index.html';
        const mime = (response.headers['content-type'] || '').split(';')[0].trim().toLowerCase();
        const expected = name.endsWith('.html') ? ['text/html'] :
            name.endsWith('.json') ? ['application/json', 'application/manifest+json'] :
                name.endsWith('.css') ? ['text/css'] :
                    name.endsWith('.js') ? ['application/javascript', 'text/javascript'] :
                        name.endsWith('.png') ? ['image/png'] : ['image/x-icon', 'image/vnd.microsoft.icon'];
        if (!expected.includes(mime)) throw new Error('Taskify MIME mismatch: ' + request);
        if (name === 'site-revision.json') continue;
        if (name === 'index.html') {
            const text = response.buffer.toString('utf8');
            if (!text.includes('<meta name="taskify-release" content="' + metadata.revision + '">') ||
                normalizeHtml(text) !== normalizeHtml(index)) throw new Error('Taskify canonical HTML is stale or altered');
        } else if (hash(response.buffer) !== metadata.assets[name]) throw new Error('Taskify canonical asset hash mismatch: ' + request);
    }
    return { revision: metadata.revision, assetCount: Object.keys(metadata.assets).length, exactRequestCount: taskifyUrls(metadata).length };
}
