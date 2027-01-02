/** @jest-environment node */
import fs from 'node:fs';
import vm from 'node:vm';
import crypto from 'node:crypto';
import { describe, expect, it } from '@jest/globals';
import { restRef, repository, callerRef, liveFlags, liveJobs, liveRefs } from '../utils/browser-gates-contract.js';
import { actualDozeExpressions, projectPreDozeBrowserWorkflow, reviewedDozeExpressions,
    reviewedDozeGuardBlocks, localFlags, localJobs, rejectJobs, dozeFlags } from '../utils/doze-gates-contract.js';

const read = path => fs.readFileSync(new URL('../../' + path, import.meta.url), 'utf8').replace(/\r\n/g, '\n');
import { projectPreFixtureBrowserWorkflow } from '../utils/fixture-gates-contract.js';
const workflow = projectPreFixtureBrowserWorkflow(read('.github/workflows/browser-gates.yml'));
const guards = actualDozeExpressions(workflow);
const keys = [...liveFlags, ...localFlags];
const flags = (mask = 0) => Object.fromEntries(keys.map((key, i) => [key, Boolean(mask & (1 << i))]));
const rawFlags = typed => Object.fromEntries(Object.entries(typed).map(([key, value]) => [key, String(value)]));
const context = (event, ref, typed, raw, repo = repository, caller = repo + '/.github/workflows/browser-gates.yml@' + ref) => ({
    github: { event_name: event, ref, repository: repo, workflow_ref: caller, event: { inputs: raw } },
    inputs: typed,
});
const normalized = values => Object.fromEntries(keys.map(key => [key, values?.[key] ?? '']));
const decide = ctx => Object.fromEntries(Object.entries(guards).map(([job, expression]) => [
    job, vm.runInNewContext(expression, { inputs: normalized(ctx.inputs),
        github: { ...ctx.github, event: { inputs: normalized(ctx.github.event?.inputs) } } }, { timeout: 1000 }),
]));
function expected(ctx) {
    // Canonical workflow_dispatch boolean inputs; malformed noncanonical
    // raw values are separately tested. The Python matrix models Actions
    // coercion and case-insensitive comparison, not this small JS evaluator.
    const manual = ctx.github.event_name === 'workflow_dispatch';
    const raw = ctx.github.event?.inputs || {};
    const typed = ctx.inputs || {};
    const requested = localFlags.filter(key => typed[key] === true || (raw[key] !== undefined && raw[key] !== null && raw[key] !== '' && raw[key] !== 'false'));
    const exact = manual && ctx.github.repository === repository && ctx.github.ref === restRef && ctx.github.workflow_ref === callerRef;
    const valid = exact && requested.length === 1 && keys.every(key => {
        const on = key === requested[0]; return typed[key] === on && raw[key] === String(on);
    }) ? requested[0] : null;
    const none = requested.length === 0;
    const oldNativeOnly = manual && none && ctx.github.ref === restRef && typed[liveFlags[0]] === true &&
        typed[liveFlags[1]] === false && typed[liveFlags[2]] === false;
    return {
        [rejectJobs[0]]: manual && requested.includes(localFlags[0]) && valid !== localFlags[0],
        [rejectJobs[1]]: manual && !requested.includes(localFlags[0]) && requested.some(x => dozeFlags.includes(x)) && !valid,
        ...Object.fromEntries(localJobs.map((job, i) => [job, valid === localFlags[i]])),
        ...Object.fromEntries(liveJobs.map((job, i) => [job, manual && none && ctx.github.ref === liveRefs[i] && typed[liveFlags[i]] === true])),
        browser: !valid && !oldNativeOnly,
    };
}
const assertDecision = ctx => expect({ ctx, decision: decide(ctx) }).toEqual({ ctx, decision: expected(ctx) });

describe('Exclusive local physical / venue / long alarm / start probe dispatch', () => {
    it('reconstructs the exact prior approved Browser Gates object, preserving all legacy hash contracts', () => {
        const prior = projectPreDozeBrowserWorkflow(workflow);
        expect(crypto.createHash('sha1').update('blob ' + Buffer.byteLength(prior) + '\0' + prior).digest('hex'))
            .toBe('6d4b21ba74d21882ac581f1af28f51450553b252');
        expect(guards).toEqual(reviewedDozeExpressions);
        expect([...workflow.slice(workflow.indexOf('jobs:\n')).matchAll(/^ {4}([a-z][a-z-]+):$/gm)].map(x => x[1]))
            .toEqual([rejectJobs[0],localJobs[0],rejectJobs[1],localJobs[1],localJobs[2],localJobs[3],liveJobs[0],'browser',liveJobs[1],liveJobs[2]]);
    });
    it('never projects an altered guard, privilege, reusable call, or unchanged legacy body', () => {
        for (const guard of Object.values(reviewedDozeGuardBlocks)) {
            const changed = workflow.replace(guard, '        if: >-\n            true\n');
            expect(() => actualDozeExpressions(changed)).toThrow();
        }
        for (const changed of [
            workflow.replace('            local_doze_venue: true', '            local_doze_venue: false'),
            workflow.replace('            local_doze_alarm: true', '            local_doze_alarm: false'),
            workflow.replace('            local_doze_start_probe: true', '            local_doze_start_probe: false'),
            workflow.replace('        uses: ./.github/workflows/android-local-doze-alarm.yml',
                '        secrets: inherit\n        uses: ./.github/workflows/android-local-doze-alarm.yml'),
            workflow.replace('                  exit 1', '                  exit 0'),
            workflow.replace('timeout-minutes: 12', 'timeout-minutes: 13'),
        ]) expect(() => projectPreDozeBrowserWorkflow(changed)).toThrow();
    });
    it('preserves ordinary and all legacy boolean gates, with exactly one local route for a valid selection', () => {
        for (let mask = 0; mask < 2 ** keys.length; mask++) {
            const typed = flags(mask), raw = rawFlags(typed);
            for (const ref of [...liveRefs, 'refs/heads/main']) assertDecision(context('workflow_dispatch', ref, typed, raw));
        }
        for (const event of ['pull_request','push','repository_dispatch']) {
            assertDecision(context(event, restRef, {}, {}));
            assertDecision(context(event, restRef, flags(2 ** keys.length - 1), rawFlags(flags(2 ** keys.length - 1))));
        }
        const typed = Object.fromEntries(liveFlags.map(x => [x, false]));
        assertDecision(context('workflow_dispatch', restRef, typed, rawFlags(typed)));
    });
    it('all local requests reject missing/wrong raw flags, malformed selectors, foreign callers/repositories and combined live', () => {
        for (const selected of localFlags) {
            const typed = flags(); typed[selected] = true; const raw = rawFlags(typed);
            assertDecision(context('workflow_dispatch',restRef,typed,raw));
            for (const key of keys) {
                for (const bad of [undefined, '', 'invalid', key === selected ? 'false' : 'true']) {
                    assertDecision(context('workflow_dispatch', restRef, typed, { ...raw, [key]: bad }));
                }
            }
            for (const [repo, caller] of [['fork/gym',undefined],[repository,repository + '/.github/workflows/other.yml@' + restRef]]) {
                assertDecision(context('workflow_dispatch',restRef,typed,raw,repo,caller));
            }
            for (const ref of liveRefs) {
                const mixed = Object.fromEntries(liveFlags.map(x => [x,true]));
                for (const untyped of [undefined,false]) {for (const rawValue of ['true','invalid','1']) {
                    const localTyped={...flags(),...mixed,[selected]:untyped};
                    assertDecision(context('workflow_dispatch',ref,localTyped,{...rawFlags(flags()),...rawFlags(mixed),[selected]:rawValue}));
                }}
            }
        }
    });
    it('calls exact reusable workflows on same commit and keeps independent local-only admissions', () => {
        for (let i = 0; i < dozeFlags.length; i++) {
            const name = i === 0 ? 'venue' : 'alarm', flag = dozeFlags[i];
            const called = read('.github/workflows/android-local-doze-' + name + '.yml');
            expect(called).toContain('workflow_call:\n        inputs:\n            ' + (i === 0 ? 'local_doze_venue' : 'local_doze_alarm') + ':\n                type: boolean\n                required: true');
            if (i !== 0) expect(called).toContain('            local_doze_start_probe:\n                type: boolean\n                required: true');
            expect(called).not.toContain('workflow_dispatch:\n');
            expect(called).not.toMatch(/secrets[.:]/);
            expect(called).toContain('persist-credentials: false');
            expect(called).toContain("github.workflow_ref == '" + callerRef + "'");
            expect(called).toContain('inputs.' + flag + ' == true && github.event.inputs.' + flag + " == 'true'");
            for (const other of keys.filter(x => x !== flag)) expect(called).toContain('github.event.inputs.' + other + " == 'false'");
            if (i === 0) {
                expect(called).not.toMatch(/firebase emulators:exec|adb install|gradlew|npm ci/);
                expect(called).toContain('GYM_LOCAL_DOZE_VENUE: disposable-api36-only');
            } else {
                expect(called).toContain('timeout-minutes: 100');
                expect(called).toContain('--project demo-gym-sync');
                expect(called).toContain('env -u GOOGLE_APPLICATION_CREDENTIALS -u FIREBASE_TOKEN -u FIREBASE_CONFIG -u CLOUDSDK_AUTH_CREDENTIAL_FILE_OVERRIDE');
                expect(called).toContain('GYM_LOCAL_TIMER_SCENARIO: ' + '$' + "{{ inputs.local_doze_start_probe && 'long-doze-start-probe' || 'long-doze' }}");
                expect(called).toContain('GYM_LOCAL_DOZE_START_PROBE: ' + '$' + "{{ inputs.local_doze_start_probe && 'disposable-api36-start-only' || '' }}");
            }
        }
        const physical = read('.github/workflows/android-local-timer-qa.yml');
        for (const flag of dozeFlags) expect(physical).toContain('github.event.inputs.' + flag + " == 'false'");
    });
});
