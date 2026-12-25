/** @jest-environment node */
import crypto from 'node:crypto';
import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import { afterEach, expect, it, jest } from '@jest/globals';
import { readTaskifyTarget, validateTaskifyMetadata, taskifyUrls } from '../../scripts/taskify-release.mjs';
import { runSmoke } from '../../scripts/production-release-smoke.mjs';
import { deliverProductionCache } from '../../scripts/production-cache-delivery.mjs';

const hash = value => crypto.createHash('sha256').update(value).digest('hex');
const directories = [];
const TARGET = 'a'.repeat(40);
const CONTROL = 'b'.repeat(40);
afterEach(async () => {
    for (const root of directories.splice(0)) await fs.rm(root, { recursive: true, force: true });
});

async function fixture() {
    const root = await fs.mkdtemp(path.join(os.tmpdir(), 'taskify-delivery-test-'));
    directories.push(root);
    const files = {
        'index.html': '<meta name="taskify-release" content="__TASKIFY_REVISION__"><script type="module" src="src/index.js?v=fixture"></script><link rel="manifest" href="manifest.json"><link href="styles.css">',
        'styles.css': 'body { color: red; }',
        'manifest.json': JSON.stringify({ id: '/Tasks/', scope: './', start_url: './', display: 'standalone', icons: [{ src: 'icons/icon.png' }] }),
        'src/index.js': "import './app.js?v=fixture';",
        'src/app.js': 'export const version = 1;',
        'src/components/ui/installPrompt.js': 'export const install = true;',
        'icons/icon.png': 'synthetic-icon',
    };
    const names = Object.keys(files).sort();
    const hashes = Object.fromEntries(names.map(name => [name, hash(files[name])]));
    const revision = 'taskify-' + hash(JSON.stringify(hashes));
    files['index.html'] = files['index.html'].replace('__TASKIFY_REVISION__', revision);
    const metadata = {
        schemaVersion: 1, application: 'taskify', basePath: '/Tasks/', entrypoint: 'index.html', revision,
        assets: Object.fromEntries(names.map(name => [name, hash(files[name])])),
        requests: ['icons/icon.png', 'manifest.json', 'src/app.js?v=fixture', 'src/index.js?v=fixture', 'styles.css'],
        externalDependencies: [],
    };
    files['site-revision.json'] = JSON.stringify(metadata);
    for (const [name, body] of Object.entries(files)) {
        await fs.mkdir(path.dirname(path.join(root, name)), { recursive: true });
        await fs.writeFile(path.join(root, name), body);
    }
    const mutations = [];
    let attempt = 0;
    const readSweep = jest.fn(async (base, names) => {
        const assets = Object.fromEntries(names.map(name => {
            const clean = name.split('?')[0] || 'index.html';
            const mime = clean.endsWith('.html') ? 'text/html' : clean.endsWith('.json') ? 'application/json' :
                clean.endsWith('.js') ? 'application/javascript' : clean.endsWith('.css') ? 'text/css' : 'image/png';
            return [name, {
                url: new URL(name, base).toString(), status: 200, fetchedAt: new Date().toISOString(),
                headers: { 'content-type': mime, 'cf-cache-status': 'BYPASS' }, buffer: Buffer.from(files[clean]),
            }];
        }));
        mutations[attempt++]?.(assets);
        return { assets, transport: 'synthetic-node', challengeBrowser: null };
    });
    const smokeOptions = { target: 'tasks', targetRoot: root, expectedRevision: revision, readSweep,
        retryCount: 2, intervalMs: 1, sleepFn: async () => {}, evidencePath: null };
    const snapshot = { targetSha: TARGET, deploymentId: 10, state: 'success' };
    const guard = { waitUntilReady: jest.fn(async () => snapshot), assertCurrent: jest.fn(async () => snapshot) };
    const purge = jest.fn(async options => {
        await options.beforePolicy(); await options.beforePurge();
        return { purgeIds: ['fixture'] };
    });
    const options = { target: 'tasks', targetRoot: root, controlRoot: '/synthetic-control',
        targetSha: TARGET, controlSha: CONTROL, guard, purge,
        getHead: async directory => directory === root ? TARGET : CONTROL,
        smoke: options => runSmoke({ ...smokeOptions, ...options, sleepFn: async () => {}, intervalMs: 1 }),
        reconcileIfNeeded: true, evidencePath: path.join(root, 'evidence.json') };
    return { root, files, metadata, readSweep, mutations, smokeOptions, options, guard, purge };
}

it('verifies full local tree, content-derived identity and exact query graph without executing target code', async () => {
    const { root, metadata } = await fixture();
    const local = await readTaskifyTarget(root);
    expect(local.metadata).toEqual(metadata);
    expect(taskifyUrls(metadata)).toContain('src/index.js?v=fixture');
    expect(taskifyUrls(metadata)).toContain('src/index.js');
    await fs.writeFile(path.join(root, 'src/app.js'), 'tampered');
    await expect(readTaskifyTarget(root)).rejects.toThrow('checkout hash mismatch');
});

it('rejects missing asset coverage, omitted query variants, symlinks and malformed scope before mutation', async () => {
    const { root, metadata } = await fixture();
    metadata.requests = metadata.requests.filter(name => !name.includes('?'));
    await fs.writeFile(path.join(root, 'site-revision.json'), JSON.stringify(metadata));
    await expect(readTaskifyTarget(root)).rejects.toThrow('exact runtime query');
    metadata.assets['src/extra.js'] = 'a'.repeat(64);
    await fs.writeFile(path.join(root, 'site-revision.json'), JSON.stringify(metadata));
    await expect(readTaskifyTarget(root)).rejects.toThrow('omits or adds runtime assets');
    delete metadata.assets['src/extra.js'];
    await fs.writeFile(path.join(root, 'site-revision.json'), JSON.stringify(metadata));
    await fs.symlink(path.join(root, 'src/app.js'), path.join(root, 'src/link.js'));
    await expect(readTaskifyTarget(root)).rejects.toThrow('symlink');
    for (const request of ['../gym/index.html', '/Tasks/index.html', 'src/index.js?v=x&other=y', 'src/index.js#x', 'src/%2e%2e/app.js']) {
        expect(() => validateTaskifyMetadata({ ...metadata, requests: [request] })).toThrow();
    }
    expect(() => validateTaskifyMetadata({ ...metadata, basePath: '/gym/' })).toThrow();
});

it('requires two complete coherent Taskify sweeps including actual query URLs, correct MIME and source hashes', async () => {
    const { metadata, readSweep, smokeOptions } = await fixture();
    const evidence = await runSmoke(smokeOptions);
    expect(readSweep).toHaveBeenCalledTimes(2);
    expect(evidence.revision).toBe(metadata.revision);
    for (const sweep of evidence.sweeps) {
        expect(sweep.responses['src/app.js?v=fixture'].status).toBe(200);
        expect(sweep.responses['src/app.js'].sha256).toBe(metadata.assets['src/app.js']);
        expect(sweep.responses[''].url).toBe('https://codeoverdose.es/Tasks/');
    }
});

it.each(['query', 'shell', 'mime', 'metadata', 'redirect'])('rejects stale or altered %s responses', async kind => {
    const { mutations, smokeOptions } = await fixture();
    const alter = assets => {
        if (kind === 'query') assets['src/app.js?v=fixture'].buffer = Buffer.from('old query response');
        if (kind === 'shell') assets[''].buffer = Buffer.from('<title>old HTML</title>');
        if (kind === 'mime') assets['styles.css'].headers['content-type'] = 'text/html';
        if (kind === 'metadata') assets['site-revision.json'].buffer = Buffer.from('{}');
        if (kind === 'redirect') assets['src/app.js'].url = 'https://example.invalid/app.js';
    };
    mutations.push(alter, alter);
    await expect(runSmoke(smokeOptions)).rejects.toThrow();
});

it('scheduled reconciliation is read-only when two sweeps already match, without touching any token or rule', async () => {
    const { options, purge, guard } = await fixture();
    const result = await deliverProductionCache(options);
    expect(result).toMatchObject({ status: 'passed', mutation: 'skipped-already-current' });
    expect(purge).not.toHaveBeenCalled();
    expect(guard.assertCurrent).toHaveBeenCalledTimes(3);
});

it('explicit reviewed release handoff invalidates bounded Tasks cache even if its sampled edge would be fresh', async () => {
    const { options, metadata, readSweep, purge } = await fixture();
    const calls = [];
    purge.mockImplementation(async request => {
        // A fresh local POP must not skip this release's invalidation before post-purge sweeps.
        expect(readSweep).not.toHaveBeenCalled();
        expect(request).toMatchObject({ target: 'tasks', expectedRevision: metadata.revision, metadata });
        await request.beforePolicy();
        calls.push('policy');
        await request.beforePurge();
        calls.push('purge');
        return { purgeIds: ['fixture'] };
    });
    const result = await deliverProductionCache({
        ...options, expectedRevision: metadata.revision, reconcileIfNeeded: false,
    });
    expect(calls).toEqual(['policy', 'purge']);
    expect(purge).toHaveBeenCalledTimes(1);
    expect(result.status).toBe('passed');
    expect(result.mutation).not.toBe('skipped-already-current');
    expect(result.purge.purgeIds).toEqual(['fixture']);
    expect(readSweep).toHaveBeenCalledTimes(2);
    expect(result.canonical.sweeps).toHaveLength(2);
    expect(result.checks.map(check => check.stage)).toEqual([
        'ready', 'before-cache-policy', 'before-purge-batch',
        'before-canonical-sweep', 'before-canonical-sweep', 'before-success',
    ]);
});

it('explicit release handoff fails closed on wrong revision or non-current deployment before cache writes', async () => {
    const { options, metadata, purge, guard, readSweep } = await fixture();
    await expect(deliverProductionCache({
        ...options, expectedRevision: 'taskify-' + '0'.repeat(64), reconcileIfNeeded: false,
    })).rejects.toThrow('expected revision');
    expect(purge).not.toHaveBeenCalled();
    expect(guard.waitUntilReady).not.toHaveBeenCalled();

    guard.waitUntilReady.mockRejectedValueOnce(new Error('matching Pages deployment unavailable'));
    const explicit = { ...options, expectedRevision: metadata.revision, reconcileIfNeeded: false };
    await expect(deliverProductionCache(explicit)).rejects.toThrow('matching Pages deployment unavailable');
    expect(purge).not.toHaveBeenCalled();
    expect(readSweep).not.toHaveBeenCalled();

    const mutations = [];
    purge.mockImplementationOnce(async request => {
        await request.beforePolicy();
        mutations.push('policy');
        await request.beforePurge();
        mutations.push('purge');
    });
    guard.assertCurrent.mockRejectedValueOnce(new Error('superseded before policy'));
    await expect(deliverProductionCache(explicit)).rejects.toThrow('superseded before policy');
    expect(mutations).toEqual([]);
    expect(readSweep).not.toHaveBeenCalled();
});

it('reconciles a confirmed stale response once, guarding policy, purge batches and final sweeps', async () => {
    const { options, mutations, purge } = await fixture();
    const old = assets => { assets[''].buffer = Buffer.from('old entry'); };
    mutations.push(old, old);
    const result = await deliverProductionCache(options);
    expect(result.status).toBe('passed');
    expect(purge).toHaveBeenCalledTimes(1);
    expect(result.checks.map(check => check.stage)).toContain('before-cache-policy');
    expect(result.canonical.sweeps).toHaveLength(2);
});

it('never changes cache policy on transport failures or a superseded deployment', async () => {
    const { options, purge, guard } = await fixture();
    await expect(deliverProductionCache({ ...options, smoke: async () => { throw new Error('transport unavailable'); } })).rejects.toThrow('transport');
    expect(purge).not.toHaveBeenCalled();
    guard.assertCurrent.mockRejectedValue(new Error('superseded'));
    await expect(deliverProductionCache(options)).rejects.toThrow('superseded');
    expect(purge).not.toHaveBeenCalled();
});

it('workflow serializes all zone-policy writers and polls only public Tasks with existing read permissions', async () => {
    const workflow = await fs.readFile(new URL('../../.github/workflows/cloudflare-cache.yml', import.meta.url), 'utf8');
    expect(workflow).toContain("cron: '17,47 * * * *'");
    expect(workflow).toContain('group: canonical-cache-production\n');
    expect(workflow).toContain('CLOUDFLARE_RECONCILE_IF_NEEDED:');
    const resolver = await fs.readFile(new URL('../../scripts/taskify-delivery-request.mjs', import.meta.url), 'utf8');
    expect(resolver).toContain('/repos/metalfurius/Tasks/git/ref/heads/main');
    expect(workflow).toContain('persist-credentials: false');
    expect(workflow).not.toContain('contents: write');
    expect(workflow).not.toContain('purge_everything');
});
