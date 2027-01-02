/** @jest-environment node */
import crypto from 'node:crypto';
import fs from 'node:fs';
import vm from 'node:vm';
import { describe, expect, it } from '@jest/globals';
import {
    actualBrowserExpressions, projectLegacyBrowserWorkflow, reviewedExpressions, reviewedGuardBlocks,
    legacyBrowserGuard, restRef, repository, callerRef, liveFlags, liveJobs, liveRefs, localFlag,
} from '../utils/browser-gates-contract.js';
import { projectPreDozeBrowserWorkflow } from '../utils/doze-gates-contract.js';
import { projectPreFixtureLocalTimerWorkflow } from '../utils/fixture-gates-contract.js';

const actualWorkflow = fs.readFileSync(new URL('../../.github/workflows/browser-gates.yml', import.meta.url), 'utf8').replace(/\r\n/g, '\n');
const workflow = projectPreDozeBrowserWorkflow(actualWorkflow);
const actual = actualBrowserExpressions(workflow);
const legacy = projectLegacyBrowserWorkflow(workflow);
const browserStart = legacy.indexOf('    browser:\n');
const liveStart = legacy.indexOf('\n    real-sync-qa:');
const browser = legacy.slice(browserStart, liveStart).trimEnd();
const sha256 = source => crypto.createHash('sha256').update(source).digest('hex');
const localJob = 'android-local-physical';
const rejectJob = 'reject-invalid-local-physical';
const rawFlags = typed => Object.fromEntries(Object.entries(typed).map(([key, value]) => [key, String(value)]));
const context = (eventName, ref, typed, raw, repo = repository, caller = repo + '/.github/workflows/browser-gates.yml@' + ref) => ({
    github: { event_name: eventName, ref, repository: repo, workflow_ref: caller, event: { inputs: raw } },
    inputs: typed,
});
const typedFlags = (native, sync, editor) => ({
    android_native_qa: native, real_firebase_qa: sync, real_editor_qa: editor,
});

// Only literal reviewed expressions are evaluated, over canonical boolean and
// string inputs (not an arbitrary GitHub expression interpreter). Missing
// context properties are empty strings in Actions, not JS undefined. The
// standalone Python guard matrix separately models Actions' case-insensitive
// and numeric coercion behavior and the callee's own guard.
const keys = [...liveFlags, localFlag];
const knownFields = values => Object.fromEntries(keys.map(key => [key, values?.[key] ?? '']));
const evaluate = (expression, ctx) => {
    if (!Object.values(reviewedExpressions).includes(expression)) {
        throw new Error('Unexpected workflow expression');
    }
    const normalized = {
        github: { ...ctx.github, event: { inputs: knownFields(ctx.github.event?.inputs) } },
        inputs: knownFields(ctx.inputs),
    };
    return vm.runInNewContext(expression, normalized, { timeout: 1000 });
};
const decisions = ctx => Object.fromEntries(Object.entries(actual).map(([job, expression]) => [job, evaluate(expression, ctx)]));

describe('Browser Gates native-only and isolated physical dispatch boundaries', () => {
    it('adds only the reviewed job guard without changing any browser step, matrix or sandbox', () => {
        expect(browserStart).toBeGreaterThan(0);
        expect(liveStart).toBeGreaterThan(browserStart);
        expect(actual).toEqual(reviewedExpressions);
        expect(browser.match(/^ {8}if: .+$/gm)).toEqual([legacyBrowserGuard.trimEnd()]);
        expect(browser.split(legacyBrowserGuard)).toHaveLength(2);
        expect(sha256(browser.replace(legacyBrowserGuard, ''))).toBe('a62d866ea25cf5506169892c265b14141c2b4ea1d19b1c84a77df02255316d96');
        const actualBrowser = workflow.slice(workflow.indexOf('    browser:\n'), workflow.indexOf('\n    real-sync-qa:'));
        expect(actualBrowser).not.toContain('continue-on-error');
        expect(actualBrowser).not.toContain('secrets.');
    });

    it('preserves triggers, previous input defaults, native authorization, other manual jobs and permissions byte-for-byte outside the exact reviewed deltas', () => {
        expect(sha256(legacy.slice(0, browserStart))).toBe('6ad6ac682c13a9a3234f1a26f35e7d04d756a3e5fedb40d8cc3c02455ff9892e');
        expect(sha256(legacy.slice(liveStart))).toBe('763f9037aaeadee70a346c8b29fd64788c658e0ce3766c3f58e312c524d01220');
        const called = fs.readFileSync(new URL('../../.github/workflows/android-live-qa.yml', import.meta.url), 'utf8').replace(/\r\n/g, '\n');
        expect(sha256(called)).toBe('3fec5e2821337176548c00cbc49756101f37cccf1423b56cc301acbd6cfc4ac7');
        expect([...workflow.slice(workflow.indexOf('jobs:\n')).matchAll(/^ {4}([a-z][a-z-]+):$/gm)].map(match => match[1])).toEqual([
            rejectJob, localJob, 'android-native-live', 'browser', 'real-sync-qa', 'real-editor-qa',
        ]);
    });

    it('rejects unexpected expressions before VM evaluation, and never projects unreviewed route/permission changes', () => {
        for (const expression of [undefined, 'true', 'github.event_name']) {
            expect(() => evaluate(expression, {})).toThrow('Unexpected workflow expression');
        }
        for (const [job, guard] of Object.entries(reviewedGuardBlocks)) {
            const changed = workflow.replace(guard, '        if: >-\n            true\n');
            expect(() => actualBrowserExpressions(changed)).toThrow('Unreviewed workflow guard: ' + job);
            expect(() => projectLegacyBrowserWorkflow(changed)).toThrow('Unreviewed workflow change');
        }
        for (const changed of [
            workflow.replace('            physical_timer_qa: true', '            physical_timer_qa: false'),
            workflow.replace('        permissions: {}', '        permissions: write-all'),
            workflow.replace('                  exit 1', '                  exit 0'),
            workflow.replace('        uses: ./.github/workflows/android-local-timer-qa.yml', '        uses: ./other.yml'),
            workflow.replace('        uses: ./.github/workflows/android-local-timer-qa.yml', '        secrets: inherit\n        uses: ./.github/workflows/android-local-timer-qa.yml'),
            workflow.replace('            local_physical_timer_qa:', '            alternate_local_timer_qa:'),
        ]) {
            expect(() => projectLegacyBrowserWorkflow(changed)).toThrow('Unreviewed workflow change');
        }
    });

    it('keeps ordinary jobs enabled with absent dispatch inputs, including absent inputs context and false defaults', () => {
        for (const eventName of ['pull_request', 'push']) {
            for (const inputs of [undefined, {}]) {
                const ctx = { github: { event_name: eventName, ref: 'refs/heads/main' } };
                if (inputs !== undefined) ctx.inputs = inputs;
                expect(decisions(ctx)).toEqual({
                    [rejectJob]: false, [localJob]: false, browser: true,
                    'android-native-live': false, 'real-sync-qa': false, 'real-editor-qa': false,
                });
            }
        }
        const typed = { ...typedFlags(false, false, false), [localFlag]: false };
        expect(decisions(context('workflow_dispatch', restRef, typed, rawFlags(typed)))).toEqual({
            [rejectJob]: false, [localJob]: false, browser: true,
            'android-native-live': false, 'real-sync-qa': false, 'real-editor-qa': false,
        });
    });

    it('preserves the full original boolean/event/ref matrix when local is omitted or explicitly false', () => {
        const events = ['pull_request', 'push', 'workflow_dispatch', 'schedule', 'repository_dispatch'];
        const refs = [...liveRefs, 'refs/heads/main', 'refs/heads/codex/android-native-rest-flow-extra', 'refs/tags/codex/android-native-rest-flow'];
        let skipped = 0;
        for (const eventName of events) {
            for (const ref of refs) {
                for (const native of [false, true]) {
                    for (const sync of [false, true]) {
                        for (const editor of [false, true]) {
                            for (const localFalse of [false, true]) {
                                const typed = typedFlags(native, sync, editor);
                                if (localFalse) typed[localFlag] = false;
                                const ctx = context(eventName, ref, typed, rawFlags(typed));
                                const nativeOnly = eventName === 'workflow_dispatch' && ref === restRef && native && !sync && !editor;
                                const result = decisions(ctx);
                                expect({ ctx, result }).toEqual({ ctx, result: {
                                    [rejectJob]: false, [localJob]: false, browser: !nativeOnly,
                                    ...Object.fromEntries(liveJobs.map((job, i) => [job, eventName === 'workflow_dispatch' && ref === liveRefs[i] && typed[liveFlags[i]]])),
                                } });
                                if (!result.browser) {
                                    skipped++;
                                    expect(result['android-native-live']).toBe(true);
                                }
                            }
                        }
                    }
                }
            }
        }
        expect(skipped).toBe(2); // same single native-only combination, for each local absent/false case
    });

    it('allows only the exact local call and rejects every combined, foreign, malformed or missing raw opt-in without enabling live jobs', () => {
        const typed = { ...typedFlags(false, false, false), [localFlag]: true };
        const raw = rawFlags(typed);
        const valid = context('workflow_dispatch', restRef, typed, raw);
        const assertLocalDecision = (ctx, allowed) => expect({ ctx, result: decisions(ctx) }).toEqual({
            ctx, result: {
                [rejectJob]: !allowed, [localJob]: allowed, browser: !allowed,
                'android-native-live': false, 'real-sync-qa': false, 'real-editor-qa': false,
            },
        });
        expect(valid.github.workflow_ref).toBe(callerRef);
        assertLocalDecision(valid, true);
        for (const ref of [...liveRefs, 'refs/heads/main', 'refs/tags/codex/android-native-rest-flow']) {
            for (const repo of [repository, 'fork/gym']) {
                for (const caller of [repo + '/.github/workflows/browser-gates.yml@' + ref, repo + '/.github/workflows/other.yml@' + ref]) {
                    for (const native of [false, true]) {
                        for (const sync of [false, true]) {
                            for (const editor of [false, true]) {
                                const flags = { ...typedFlags(native, sync, editor), [localFlag]: true };
                                assertLocalDecision(context('workflow_dispatch', ref, flags, rawFlags(flags), repo, caller),
                                    ref === restRef && repo === repository && caller === callerRef && !native && !sync && !editor);
                            }
                        }
                    }
                }
            }
        }
        for (const key of keys) {
            for (const malformed of [undefined, '', 'invalid', key === localFlag ? 'false' : 'true']) {
                assertLocalDecision(context('workflow_dispatch', restRef, typed, { ...raw, [key]: malformed }), false);
            }
        }
        for (const ref of liveRefs) {
            const conflict = typedFlags(true, true, true);
            for (const typedLocal of [undefined, false]) {
                for (const rawLocal of ['true', 'invalid', '1']) {
                    assertLocalDecision(context('workflow_dispatch', ref,
                        { ...conflict, [localFlag]: typedLocal }, { ...rawFlags(conflict), [localFlag]: rawLocal }), false);
                }
            }
        }
        for (const event of ['pull_request', 'push', 'repository_dispatch']) {
            expect(decisions(context(event, restRef, typed, raw))).toEqual({
                [rejectJob]: false, [localJob]: false, browser: true,
                'android-native-live': false, 'real-sync-qa': false, 'real-editor-qa': false,
            });
        }
    });

    it('retains independently guarded reusable local workflow, no secret inheritance and demo-loopback-only execution', () => {
        const actualCalled = fs.readFileSync(new URL('../../.github/workflows/android-local-timer-qa.yml', import.meta.url), 'utf8').replace(/\r\n/g, '\n');
        const called = projectPreFixtureLocalTimerWorkflow(actualCalled);
        expect(called).toMatch(/^ {4}workflow_call:\n {8}inputs:\n {12}physical_timer_qa:\n {16}description: [^\n]+\n {16}type: boolean\n {16}required: true\npermissions:\n {4}contents: read\njobs:/m);
        expect(called).not.toMatch(/secrets[.:]/);
        expect(called).toContain('persist-credentials: false');
        expect(called).toContain('python3 live-qa/check-local-physical-route.py');
        expect(called).toContain("github.workflow_ref == '" + callerRef + "' &&\n            inputs.physical_timer_qa == true && github.event.inputs.local_physical_timer_qa == 'true' &&\n            github.event.inputs.android_native_qa == 'false' && github.event.inputs.real_firebase_qa == 'false' && github.event.inputs.real_editor_qa == 'false'");
        expect(called).toContain('env -u GOOGLE_APPLICATION_CREDENTIALS -u FIREBASE_TOKEN -u FIREBASE_CONFIG -u CLOUDSDK_AUTH_CREDENTIAL_FILE_OVERRIDE');
        expect(called).toContain('--only auth,firestore\n                      --project demo-gym-sync --config firebase.timer-local.json');
        expect(called).toContain('FIREBASE_AUTH_EMULATOR_HOST=127.0.0.1:9099 FIRESTORE_EMULATOR_HOST=127.0.0.1:8189 GCLOUD_PROJECT=demo-gym-sync ./android/live-qa/run-timer-local-qa.sh');
        expect(called.split("github.event_name == 'pull_request' && 'accessibility-page' || 'physical'")).toHaveLength(3);
    });
});
