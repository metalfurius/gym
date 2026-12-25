/** @jest-environment node */
import fs from 'node:fs/promises';
import vm from 'node:vm';
import { describe, expect, it, jest } from '@jest/globals';
import { resolveTaskifyDeliveryRequest, validateTaskifyDeliveryRequest } from '../../scripts/taskify-delivery-request.mjs';

const SHA = 'a'.repeat(40);
const OTHER = 'b'.repeat(40);
const REVISION = 'taskify-' + 'c'.repeat(64);
const marker = () => ({
    schemaVersion: 1, repository: 'metalfurius/Tasks', targetSha: SHA, expectedRevision: REVISION,
});

function fixture(eventName) {
    const readFile = jest.fn(async () => JSON.stringify(marker()));
    const request = jest.fn(async () => ({ object: { sha: SHA } }));
    return { eventName, readFile, request };
}

describe('fixed Taskify delivery request', () => {
    it('resolves a push only from the fixed reviewed request file and current Tasks main', async () => {
        const options = fixture('push');
        await expect(resolveTaskifyDeliveryRequest({
            ...options, requestedSha: OTHER, expectedRevision: 'ignored external input',
        })).resolves.toEqual({ sha: SHA, revision: REVISION });
        expect(options.readFile).toHaveBeenCalledWith(
            new URL('../../config/taskify-delivery.json', import.meta.url), 'utf8',
        );
        expect(options.request).toHaveBeenCalledWith('/repos/metalfurius/Tasks/git/ref/heads/main');
    });

    it('scheduled catch-up resolves live main without consulting a stale request file', async () => {
        const options = fixture('schedule');
        options.readFile.mockRejectedValue(new Error('must not read marker'));
        await expect(resolveTaskifyDeliveryRequest({
            ...options, requestedSha: OTHER, expectedRevision: 'ignored',
        })).resolves.toEqual({ sha: SHA, revision: '' });
        expect(options.readFile).not.toHaveBeenCalled();
    });

    it('manual Tasks dispatch preserves its explicit immutable SHA/revision contract', async () => {
        const options = fixture('workflow_dispatch');
        await expect(resolveTaskifyDeliveryRequest({
            ...options, requestedSha: SHA, expectedRevision: REVISION,
        })).resolves.toEqual({ sha: SHA, revision: REVISION });
        expect(options.readFile).not.toHaveBeenCalled();
    });

    it.each(['push', 'workflow_dispatch'])('rejects superseded %s requests before delivery', async eventName => {
        const options = fixture(eventName);
        options.request.mockResolvedValue({ object: { sha: OTHER } });
        await expect(resolveTaskifyDeliveryRequest({
            ...options, requestedSha: SHA, expectedRevision: REVISION,
        })).rejects.toThrow('no longer main');
    });

    it.each([
        null, [], {}, { ...marker(), schemaVersion: 2 },
        { ...marker(), repository: 'metalfurius/gym' },
        { ...marker(), targetSha: 'main' }, { ...marker(), targetSha: SHA + '\n' },
        { ...marker(), expectedRevision: 'v2.8.10' },
        { ...marker(), expectedRevision: REVISION + '\n' },
        { ...marker(), url: 'https://example.invalid/' },
    ])('rejects malformed, expanded or cross-target markers: %j', value => {
        expect(() => validateTaskifyDeliveryRequest(value)).toThrow();
    });

    it('rejects unsupported events, invalid JSON and invalid GitHub main without mutating anything', async () => {
        const options = fixture('pull_request');
        await expect(resolveTaskifyDeliveryRequest(options)).rejects.toThrow('Unsupported');
        expect(options.request).not.toHaveBeenCalled();
        options.eventName = 'push';
        options.readFile.mockResolvedValue('{');
        await expect(resolveTaskifyDeliveryRequest(options)).rejects.toThrow();
        expect(options.request).not.toHaveBeenCalled();
        options.eventName = 'schedule';
        options.request.mockResolvedValue({ object: { sha: 'main' } });
        await expect(resolveTaskifyDeliveryRequest(options)).rejects.toThrow('SHA');
        options.request.mockRejectedValue(new Error('API unavailable'));
        await expect(resolveTaskifyDeliveryRequest(options)).rejects.toThrow('API unavailable');
    });
});

describe('actual cache-workflow event routing', () => {
    const workflowUrl = new URL('../../.github/workflows/cloudflare-cache.yml', import.meta.url);
    const expression = (source, key) => {
        const line = source.split('\n').find(line => line.trimStart().startsWith(key + ':'));
        const match = line?.match(/\$\{\{ (.*) \}\}/);
        if (!match) throw new Error('Missing workflow expression: ' + key);
        return match[1];
    };
    const step = (source, name) => {
        const section = source.split('- name: ' + name + '\n')[1];
        if (!section) throw new Error('Missing workflow step: ' + name);
        return section.split('\n            - name: ')[0];
    };
    const evaluate = (source, context) => vm.runInNewContext(source, context, { timeout: 1000 });
    const context = (eventName, inputs = {}, ref = 'refs/heads/main') => ({
        github: {
            event_name: eventName, ref, sha: OTHER,
            event: { workflow_run: { head_branch: 'main', conclusion: 'success', head_sha: SHA } },
        },
        inputs,
        steps: { taskify: { outputs: { sha: SHA, revision: REVISION } } },
    });

    it('limits push bootstrap to main and the two reviewed request/control files, retaining cron and serialization', async () => {
        const source = await fs.readFile(workflowUrl, 'utf8');
        const push = source.split('    push:\n')[1].split('    schedule:\n')[0];
        expect(push).toContain('branches: [main]');
        expect([...push.matchAll(/ {12}- '([^']+)'/g)].map(match => match[1])).toEqual([
            '.github/workflows/cloudflare-cache.yml', 'config/taskify-delivery.json',
        ]);
        expect(source).toContain("cron: '17,47 * * * *'");
        expect(source).toContain('group: canonical-cache-production\n');
        expect(source).toContain('cancel-in-progress: false');
        expect(source).toContain('    contents: read\n    deployments: read\n');
        expect(source).not.toContain('contents: write');
        expect(source).not.toContain('repository_dispatch:');
        expect(source).not.toContain('pull_request_target:');
        expect(source).toContain("import { resolveTaskifyDeliveryRequest } from './scripts/taskify-delivery-request.mjs'");
        expect(source).toContain('eventName: process.env.GITHUB_EVENT_NAME');
        expect(source).toContain("revision=' + result.revision");
    });

    it.each(['push', 'schedule'])('%s uses only Tasks checkout and exact revision, with read-first mode restricted to cron', async eventName => {
        const source = await fs.readFile(workflowUrl, 'utf8');
        const env = step(source, 'Wait for exact Pages deployment, purge, and verify canonical delivery');
        const ctx = context(eventName);
        expect(evaluate(expression(source, 'if'), ctx)).toBe(true);
        expect(evaluate(expression(step(source, 'Resolve fixed Taskify main revision'), 'if'), ctx)).toBe(true);
        expect(evaluate(expression(step(source, 'Checkout exact Taskify revision as data only'), 'if'), ctx)).toBe(true);
        expect(evaluate(expression(step(source, 'Checkout deployed Gym revision'), 'if'), ctx)).toBe(false);
        expect(evaluate(expression(step(source, 'Checkout deployed portfolio revision'), 'if'), ctx)).toBe(false);
        expect(evaluate(expression(env, 'CLOUDFLARE_CACHE_TARGET'), ctx)).toBe('tasks');
        expect(evaluate(expression(env, 'CLOUDFLARE_RECONCILE_IF_NEEDED'), ctx)).toBe(eventName === 'schedule' ? '1' : '0');
        expect(evaluate(expression(env, 'DEPLOYMENT_TARGET_SHA'), ctx)).toBe(SHA);
        expect(evaluate(expression(env, 'CLOUDFLARE_EXPECTED_REVISION'), ctx)).toBe(REVISION);
        expect(evaluate(expression(step(source, 'Checkout exact Taskify revision as data only'), 'ref'), ctx)).toBe(SHA);
        expect(step(source, 'Checkout exact Taskify revision as data only')).toContain('persist-credentials: false');
    });

    it('blocks branch/PR/unknown events and failed release completions at the actual job gate', async () => {
        const source = await fs.readFile(workflowUrl, 'utf8');
        const gate = expression(source, 'if');
        for (const eventName of ['push', 'schedule', 'workflow_dispatch']) {
            expect(evaluate(gate, context(eventName, { target: 'tasks' }, 'refs/heads/not-main'))).toBe(false);
        }
        for (const eventName of ['pull_request', 'repository_dispatch', 'unknown']) {
            expect(evaluate(gate, context(eventName))).toBe(false);
        }
        const failed = context('workflow_run');
        failed.github.event.workflow_run.conclusion = 'failure';
        expect(evaluate(gate, failed)).toBe(false);
    });

    it.each(['gym', 'portfolio', 'tasks'])('preserves existing explicit %s dispatch target without automatic reconciliation', async target => {
        const source = await fs.readFile(workflowUrl, 'utf8');
        const env = step(source, 'Wait for exact Pages deployment, purge, and verify canonical delivery');
        const ctx = context('workflow_dispatch', { target, revision_sha: SHA, expected_revision: REVISION });
        if (target !== 'tasks') ctx.steps.taskify.outputs = {};
        expect(evaluate(expression(source, 'if'), ctx)).toBe(true);
        expect(evaluate(expression(env, 'CLOUDFLARE_CACHE_TARGET'), ctx)).toBe(target);
        expect(evaluate(expression(env, 'CLOUDFLARE_RECONCILE_IF_NEEDED'), ctx)).toBe('0');
        expect(evaluate(expression(step(source, 'Checkout deployed Gym revision'), 'if'), ctx)).toBe(target === 'gym');
        expect(evaluate(expression(step(source, 'Checkout deployed portfolio revision'), 'if'), ctx)).toBe(target === 'portfolio');
        expect(evaluate(expression(step(source, 'Checkout exact Taskify revision as data only'), 'if'), ctx)).toBe(target === 'tasks');
    });

    it('keeps successful Create Release routing on Gym and rejects invalid dispatch targets', async () => {
        const source = await fs.readFile(workflowUrl, 'utf8');
        expect(source).toContain("workflows: ['Create Release']");
        const env = step(source, 'Wait for exact Pages deployment, purge, and verify canonical delivery');
        const ctx = context('workflow_run');
        ctx.steps.taskify.outputs = {};
        expect(evaluate(expression(source, 'if'), ctx)).toBe(true);
        expect(evaluate(expression(env, 'CLOUDFLARE_CACHE_TARGET'), ctx)).toBe('gym');
        expect(evaluate(expression(env, 'CLOUDFLARE_RECONCILE_IF_NEEDED'), ctx)).toBe('0');
        expect(evaluate(expression(step(source, 'Checkout deployed Gym revision'), 'if'), ctx)).toBe(true);
        expect(evaluate(expression(step(source, 'Checkout exact Taskify revision as data only'), 'if'), ctx)).toBe(false);
        expect(evaluate(expression(source, 'if'), context('workflow_dispatch', { target: 'anything' }))).toBe(false);
    });

    it('commits a valid fixed request without tying future request updates to a test rewrite', async () => {
        const request = JSON.parse(await fs.readFile(new URL('../../config/taskify-delivery.json', import.meta.url), 'utf8'));
        expect(validateTaskifyDeliveryRequest(request)).toEqual({
            sha: request.targetSha, revision: request.expectedRevision,
        });
    });
});
