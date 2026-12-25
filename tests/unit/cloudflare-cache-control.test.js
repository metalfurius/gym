/** @jest-environment node */
import { afterEach, beforeEach, describe, expect, it, jest } from '@jest/globals';
import { cloudflareRequest, execute } from '../../scripts/cloudflare-cache-control.mjs';

const ACCOUNT_ID = 'a'.repeat(32);
const ZONE_ID = 'b'.repeat(32);
const RULESET_ID = 'c'.repeat(32);
const RULE_ID = 'd'.repeat(32);
const release = {
    schemaVersion: 1,
    version: '2.7.5',
    revision: 'v2.7.5',
    cacheName: 'gym-tracker-v2.7.5',
    assets: {
        'js/progress.js': 'progress-hash',
    },
};

const portfolioRevision = {
    schema: 1,
    revision: '8a6775e69351-8d644fa8d579',
    entrypoint: 'index.html',
    assets: {
        css: {
            path: 'styles.8a6775e69351.css',
            sha256: '8a6775e69351' + 'a'.repeat(52),
        },
        js: {
            path: 'script.8d644fa8d579.js',
            sha256: '8d644fa8d579' + 'b'.repeat(52),
        },
    },
};

function success(result) {
    return {
        ok: true,
        status: 200,
        json: async () => ({ success: true, result }),
    };
}

function failure(status, code = 1000) {
    return {
        ok: false,
        status,
        json: async () => ({ success: false, errors: [{ code, message: 'test failure' }] }),
    };
}

function targetRule(overrides = {}) {
    return {
        id: RULE_ID,
        ref: 'gym-pwa-fixed-cache-policy-v1',
        description: 'Bypass Cloudflare caching for Gym release delivery',
        expression: '(http.host eq "codeoverdose.es" and starts_with(http.request.uri.path, "/gym/"))',
        action: 'set_cache_settings',
        action_parameters: { cache: false },
        enabled: true,
        ...overrides,
    };
}

function portfolioRule() {
    return targetRule({
        ref: 'portfolio-canonical-cache-policy-v1',
        description: 'Bypass Cloudflare caching for CodeOverdose portfolio delivery',
        expression:
            '(http.host eq "codeoverdose.es" and (http.request.uri.path eq "/" or http.request.uri.path eq "/index.html" or http.request.uri.path eq "/site-revision.json" or starts_with(http.request.uri.path, "/styles.") or starts_with(http.request.uri.path, "/script.") or starts_with(http.request.uri.path, "/assets/")))',
    });
}

function makeFetch({ entrypoint, rule = targetRule(), rules = [rule], ignoreWrites = false }) {
    const requests = [];
    let state = entrypoint === 'missing' ? null : structuredClone(rules);
    const fetchMock = jest.fn(async (url, options = {}) => {
        const parsedUrl = new URL(url);
        const method = options.method || 'GET';
        requests.push({ url: parsedUrl, method, options });

        if (parsedUrl.pathname === '/client/v4/zones') {
            return success([{ name: 'codeoverdose.es', id: ZONE_ID, account: { id: ACCOUNT_ID } }]);
        }
        if (parsedUrl.pathname === `/client/v4/accounts/${ACCOUNT_ID}/tokens/verify`) {
            return success({ id: 'e'.repeat(32), status: 'active' });
        }
        if (
            parsedUrl.pathname === `/client/v4/zones/${ZONE_ID}/rulesets/phases/http_request_cache_settings/entrypoint`
        ) {
            if (!state) return failure(404);
            return success({ id: RULESET_ID, rules: structuredClone(state) });
        }
        if (parsedUrl.pathname === `/client/v4/zones/${ZONE_ID}/rulesets` && method === 'POST') {
            if (!ignoreWrites) state = [{ ...JSON.parse(options.body).rules[0], id: RULE_ID }];
            return success({ id: RULESET_ID, rules: state });
        }
        if (parsedUrl.pathname === `/client/v4/zones/${ZONE_ID}/rulesets/${RULESET_ID}/rules` && method === 'POST') {
            const createdRule = { ...JSON.parse(options.body), id: RULE_ID };
            delete createdRule.position;
            if (!ignoreWrites) state.push(createdRule);
            return success({ id: RULESET_ID, rules: state });
        }
        if (parsedUrl.pathname.endsWith(`/rules/${RULE_ID}`) && method === 'PATCH') {
            const updated = { ...JSON.parse(options.body), id: RULE_ID };
            delete updated.position;
            if (!ignoreWrites) state = [...state.filter(item => item.id !== RULE_ID), updated];
            return success({ id: RULESET_ID, rules: state });
        }
        if (parsedUrl.pathname === `/client/v4/zones/${ZONE_ID}/purge_cache` && method === 'POST') {
            return success({ id: 'purge-operation' });
        }
        throw new Error(`unexpected request ${method} ${parsedUrl.pathname}`);
    });
    return { fetchMock, requests, getRules: () => state };
}

describe('Cloudflare cache control', () => {
    const originalFetch = globalThis.fetch;
    const originalAccountId = process.env.CLOUDFLARE_ACCOUNT_ID;

    beforeEach(() => {
        delete process.env.CLOUDFLARE_ACCOUNT_ID;
    });

    afterEach(() => {
        globalThis.fetch = originalFetch;
        if (originalAccountId === undefined) delete process.env.CLOUDFLARE_ACCOUNT_ID;
        else process.env.CLOUDFLARE_ACCOUNT_ID = originalAccountId;
    });

    it('verifies the account-token endpoint, reconciles the fixed policy, and purges only canonical URLs', async () => {
        const { fetchMock, requests } = makeFetch({ entrypoint: 'missing' });
        globalThis.fetch = fetchMock;

        const result = await execute({
            token: 'test-account-token',
            release,
            request: (token, requestPath, options) => cloudflareRequest(token, requestPath, options),
        });

        expect(result.accountId).toBe(ACCOUNT_ID);
        expect(result.policy.operation).toBe('created');
        expect(result.urlCount).toBe(6);
        expect(requests.map(request => request.url.pathname)).toContain(
            `/client/v4/accounts/${ACCOUNT_ID}/tokens/verify`
        );
        expect(requests.map(request => request.url.pathname)).not.toContain('/client/v4/user/tokens/verify');

        const purgeRequest = requests.find(request => request.url.pathname.endsWith('/purge_cache'));
        const purgeBody = JSON.parse(purgeRequest.options.body);
        expect(purgeBody.files).toHaveLength(6);
        expect(purgeBody.files.every(url => url.startsWith('https://codeoverdose.es/gym/'))).toBe(true);
        expect(purgeBody.files.some(url => url.includes('?'))).toBe(false);
        expect(
            requests.find(request => request.url.pathname.includes('/tokens/verify')).options.headers.Authorization
        ).toBe('Bearer test-account-token');
    });

    it('does not rewrite an already-correct policy before purging', async () => {
        const { fetchMock, requests } = makeFetch({ entrypoint: 'present' });
        globalThis.fetch = fetchMock;

        const result = await execute({
            token: 'test-account-token',
            release,
            request: (token, requestPath, options) => cloudflareRequest(token, requestPath, options),
        });

        expect(result.policy.operation).toBe('verified');
        expect(
            requests.some(
                request => request.method === 'POST' && request.url.pathname === `/client/v4/zones/${ZONE_ID}/rulesets`
            )
        ).toBe(false);
        expect(
            requests.some(
                request => request.method === 'POST' && request.url.pathname.endsWith(`/rulesets/${RULESET_ID}/rules`)
            )
        ).toBe(false);
    });

    it('supports only the fixed portfolio target and purges its closed canonical path set', async () => {
        const { fetchMock, requests } = makeFetch({ entrypoint: 'missing', rule: portfolioRule() });
        globalThis.fetch = fetchMock;

        const result = await execute({
            target: 'portfolio',
            expectedRevision: portfolioRevision.revision,
            metadata: portfolioRevision,
            token: 'test-account-token',
            request: (token, requestPath, options) => cloudflareRequest(token, requestPath, options),
        });

        expect(result.target).toBe('portfolio');
        expect(result.release).toBe(portfolioRevision.revision);
        expect(result.urlCount).toBe(14);

        const purgeRequest = requests.find(request => request.url.pathname.endsWith('/purge_cache'));
        const purgeBody = JSON.parse(purgeRequest.options.body);
        const purgedPaths = purgeBody.files.map(url => new URL(url).pathname).sort();
        expect(purgedPaths).toEqual([
            '/',
            '/assets/1.png',
            '/assets/2.png',
            '/assets/2048.webp',
            '/assets/cc.webp',
            '/assets/gym-icon.png',
            '/assets/logo.png',
            '/assets/luckbound_concept.jpg',
            '/index.html',
            '/script.8d644fa8d579.js',
            '/script.js',
            '/site-revision.json',
            '/styles.8a6775e69351.css',
            '/styles.css',
        ]);
        expect(purgeBody.files.every(url => new URL(url).origin === 'https://codeoverdose.es')).toBe(true);
        expect(purgeBody.files.some(url => url.includes('?'))).toBe(false);
        expect(requests.some(request => request.url.pathname.endsWith('/purge_everything'))).toBe(false);
        const policyRequest = requests.find(request => request.url.pathname.endsWith('/rulesets'));
        expect(JSON.parse(policyRequest.options.body).rules[0].ref).toBe('portfolio-canonical-cache-policy-v1');
    });

    const broadRule = {
        id: 'f'.repeat(32), ref: 'cache-everything', expression: 'true', action: 'set_cache_settings',
        action_parameters: { cache: true, edge_ttl: { mode: 'override_origin', default: 3600 } }, enabled: true,
    };

    it.each(['gym', 'portfolio'])('reorders an otherwise correct %s bypass after the observed Cache Everything rule', async target => {
        const unrelated = { ...broadRule, description: 'Unrelated rule must retain every field' };
        const fixed = target === 'gym' ? targetRule() : portfolioRule();
        const { fetchMock, requests, getRules } = makeFetch({ entrypoint: 'present', rules: [fixed, unrelated] });
        globalThis.fetch = fetchMock;
        const result = await execute({ target, metadata: target === 'gym' ? release : portfolioRevision,
            token: 'test', request: (token, requestPath, options) => cloudflareRequest(token, requestPath, options) });
        expect(result.policy.operation).toBe('reordered');
        expect(getRules()).toEqual([unrelated, fixed]);
        expect(JSON.parse(requests.find(item => item.method === 'PATCH').options.body).position).toEqual({ after: '' });
    });

    it('adds a missing bypass last without replacing other rules', async () => {
        const { fetchMock, requests, getRules } = makeFetch({ entrypoint: 'present', rules: [broadRule] });
        globalThis.fetch = fetchMock;
        const result = await execute({ release, token: 'test', request: (token, requestPath, options) => cloudflareRequest(token, requestPath, options) });
        expect(result.policy.operation).toBe('added');
        expect(getRules()).toEqual([broadRule, targetRule()]);
        expect(JSON.parse(requests.find(item => item.method === 'POST' && item.url.pathname.endsWith('/rules')).options.body).position).toEqual({ after: '' });
    });

    it('updates incorrect fields and order together', async () => {
        const { fetchMock, getRules } = makeFetch({ entrypoint: 'present', rules: [targetRule({ enabled: false, action_parameters: { cache: true } }), broadRule] });
        globalThis.fetch = fetchMock;
        const result = await execute({ release, token: 'test', request: (token, requestPath, options) => cloudflareRequest(token, requestPath, options) });
        expect(result.policy.operation).toBe('updated');
        expect(getRules()).toEqual([broadRule, targetRule()]);
    });

    it('rejects a successful rule write whose readback remains shadowed before any purge', async () => {
        const { fetchMock, requests } = makeFetch({ entrypoint: 'present', rules: [targetRule(), broadRule], ignoreWrites: true });
        globalThis.fetch = fetchMock;
        await expect(execute({ release, token: 'test', request: (token, requestPath, options) => cloudflareRequest(token, requestPath, options) })).rejects.toThrow('shadowed');
        expect(requests.some(item => item.url.pathname.endsWith('/purge_cache'))).toBe(false);
    });

    it('checks deployment freshness for every purge batch and stops as soon as it is superseded', async () => {
        const { fetchMock, requests } = makeFetch({ entrypoint: 'present' });
        globalThis.fetch = fetchMock;
        const beforePurge = jest.fn().mockResolvedValueOnce({}).mockRejectedValueOnce(new Error('superseded'));
        const manyAssets = Object.fromEntries(Array.from({ length: 30 }, (_, index) => [`js/asset-${index}.js`, 'hash']));
        await expect(execute({ release: { ...release, assets: manyAssets }, token: 'test', beforePurge,
            request: (token, requestPath, options) => cloudflareRequest(token, requestPath, options) })).rejects.toThrow('superseded');
        expect(beforePurge).toHaveBeenCalledTimes(2);
        expect(requests.filter(item => item.url.pathname.endsWith('/purge_cache'))).toHaveLength(1);
    });

    it('fails closed before the first purge when the deployment is stale', async () => {
        const { fetchMock, requests } = makeFetch({ entrypoint: 'present' });
        globalThis.fetch = fetchMock;
        await expect(execute({ release, token: 'test', beforePurge: async () => { throw new Error('superseded'); },
            request: (token, requestPath, options) => cloudflareRequest(token, requestPath, options) })).rejects.toThrow('superseded');
        expect(requests.some(item => item.url.pathname.endsWith('/purge_cache'))).toBe(false);
    });

    it('preserves the real HTTP 403/9109 token failure and performs no policy mutation or purge', async () => {
        const { fetchMock, requests } = makeFetch({ entrypoint: 'present' });
        globalThis.fetch = jest.fn(async (url, options) => url.endsWith('/tokens/verify') ? failure(403, 9109) : fetchMock(url, options));
        await expect(execute({ release, token: 'test', request: (token, requestPath, options) => cloudflareRequest(token, requestPath, options) })).rejects.toThrow('HTTP 403 (Cloudflare error codes: 9109)');
        expect(requests.some(item => item.method !== 'GET')).toBe(false);
        expect(requests.some(item => item.url.pathname.includes('/rulesets'))).toBe(false);
    });

    it('rejects a configured account mismatch before checking capabilities or purging', async () => {
        const { fetchMock, requests } = makeFetch({ entrypoint: 'present' });
        globalThis.fetch = fetchMock;
        process.env.CLOUDFLARE_ACCOUNT_ID = 'f'.repeat(32);
        await expect(execute({ release, token: 'test', request: (token, requestPath, options) => cloudflareRequest(token, requestPath, options) })).rejects.toThrow('does not match the account');
        expect(requests).toHaveLength(1);
    });

    it('rejects an asset escaping the fixed URL scope before contacting Cloudflare', async () => {
        const { fetchMock } = makeFetch({ entrypoint: 'present' });
        globalThis.fetch = fetchMock;
        await expect(execute({ release: { ...release, assets: { '../other.js': 'hash' } }, token: 'test',
            request: (token, requestPath, options) => cloudflareRequest(token, requestPath, options) })).rejects.toThrow('escapes the fixed purge scope');
        expect(fetchMock).not.toHaveBeenCalled();
    });
});

describe('fixed Taskify cache scope', () => {
    const metadata = { schemaVersion: 1, application: 'taskify', entrypoint: 'index.html', basePath: '/Tasks/',
        revision: 'taskify-' + 'a'.repeat(64),
        assets: Object.fromEntries(['index.html', 'manifest.json', 'styles.css', 'src/index.js', 'src/components/ui/installPrompt.js'].map(name => [name, 'b'.repeat(64)])),
        requests: ['src/index.js?v=fixture'],
    };
    it('adds only the Tasks rule, preserves existing rules, and purges bare plus actual query URLs', async () => {
        const existing = [targetRule(), portfolioRule()];
        const { fetchMock, requests, getRules } = makeFetch({ rules: existing });
        const beforePolicy = jest.fn(async () => {});
        const result = await execute({ target: 'tasks', metadata, token: 'synthetic-token', beforePolicy,
            request: (token, requestPath, options) => {
                const url = 'https://api.cloudflare.com/client/v4' + requestPath;
                return fetchMock(url, options).then(response => response.json()).then(payload => {
                    if (!payload.success) throw new Error('mock request failed');
                    return payload.result;
                });
            } });
        expect(beforePolicy).toHaveBeenCalledTimes(1);
        expect(result.urls.every(url => url.startsWith('https://codeoverdose.es/Tasks/'))).toBe(true);
        expect(result.urls).toContain('https://codeoverdose.es/Tasks/src/index.js?v=fixture');
        expect(getRules().slice(0, 2)).toEqual(existing);
        expect(getRules()[2].expression).toBe('(http.host eq "codeoverdose.es" and starts_with(http.request.uri.path, "/Tasks/"))');
        const writes = requests.filter(item => item.method !== 'GET');
        expect(writes.some(item => item.method === 'PATCH')).toBe(false);
        expect(writes.filter(item => item.url.pathname.endsWith('/purge_cache')).every(item => !Object.hasOwn(JSON.parse(item.options.body), 'purge_everything'))).toBe(true);
    });
    it('refuses paths outside Tasks and unbounded queries before contacting Cloudflare', async () => {
        const request = jest.fn();
        await expect(execute({ target: 'tasks', metadata: { ...metadata, requests: ['../gym/index.html'] }, token: 'synthetic', request })).rejects.toThrow('scope');
        await expect(execute({ target: 'tasks', metadata: { ...metadata, requests: ['src/index.js?v=x&x=y'] }, token: 'synthetic', request })).rejects.toThrow('scope');
        expect(request).not.toHaveBeenCalled();
    });
});
