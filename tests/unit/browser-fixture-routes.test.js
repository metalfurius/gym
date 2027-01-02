/** @jest-environment node */
import fs from 'node:fs';
import vm from 'node:vm';
import crypto from 'node:crypto';
import { describe, expect, it } from '@jest/globals';
import { repository, restRef, callerRef, liveFlags, liveJobs, liveRefs } from '../utils/browser-gates-contract.js';
import { localFlags, localJobs, rejectJobs, dozeFlags, projectPreDozeBrowserWorkflow } from '../utils/doze-gates-contract.js';
import { fixtureFlag, fixtureJob, fixtureRejectJob, actualFixtureExpressions, reviewedFixtureGuardBlocks,
    projectPreFixtureBrowserWorkflow, priorBrowserBlob, projectPreFixtureLocalTimerWorkflow,
    priorLocalTimerWorkflowBlob } from '../utils/fixture-gates-contract.js';

const read = p => fs.readFileSync(new URL('../../'+p,import.meta.url),'utf8').replace(/\r\n/g,'\n');
import { projectPreShadowBrowserWorkflow, projectPreShadowLocalTimerWorkflow } from '../utils/shadow-gates-contract.js';
const workflow=projectPreShadowBrowserWorkflow(read('.github/workflows/browser-gates.yml'));
const guards=actualFixtureExpressions(workflow);
const scripts=Object.fromEntries(Object.entries(guards).map(([job,expression]) => [job,new vm.Script(expression)]));
const locals=[...localFlags,fixtureFlag], jobs=[...localJobs,fixtureJob], keys=[...liveFlags,...locals];
const flags=(mask=0) => Object.fromEntries(keys.map((key,i) => [key,Boolean(mask&(1<<i))]));
const rawFlags=typed => Object.fromEntries(Object.entries(typed).map(([key,value]) => [key,String(value)]));
const context=(event,ref,typed,raw,repo=repository,caller=repo+'/.github/workflows/browser-gates.yml@'+ref) => ({
    github:{event_name:event,ref,repository:repo,workflow_ref:caller,event:{inputs:raw}},inputs:typed});
const normalized=x => Object.fromEntries(keys.map(key => [key,x?.[key]??'']));
function decide(ctx) {
    const sandbox=vm.createContext({inputs:normalized(ctx.inputs),github:{...ctx.github,event:{inputs:normalized(ctx.github.event.inputs)}}});
    return Object.fromEntries(Object.entries(scripts).map(([job,script]) => [job,script.runInContext(sandbox,{timeout:1000})]));
}
function expected(ctx) {
    const manual=ctx.github.event_name==='workflow_dispatch',raw=ctx.github.event.inputs,typed=ctx.inputs;
    const requested=locals.filter(key => typed[key]===true||(raw[key]!==undefined&&raw[key]!==null&&raw[key]!==''&&raw[key]!=='false'));
    const exact=manual&&ctx.github.repository===repository&&ctx.github.ref===restRef&&ctx.github.workflow_ref===callerRef;
    const valid=exact&&requested.length===1&&keys.every(key => typed[key]===(key===requested[0])&&raw[key]===String(key===requested[0]))?requested[0]:null;
    const fixtureRequested=requested.includes(fixtureFlag), none=requested.length===0;
    const nativeOnly=manual&&none&&ctx.github.ref===restRef&&typed[liveFlags[0]]===true&&typed[liveFlags[1]]===false&&typed[liveFlags[2]]===false;
    return {
        [fixtureRejectJob]:manual&&fixtureRequested&&valid!==fixtureFlag,
        [rejectJobs[0]]:manual&&!fixtureRequested&&requested.includes(localFlags[0])&&valid!==localFlags[0],
        [rejectJobs[1]]:manual&&!fixtureRequested&&!requested.includes(localFlags[0])&&requested.some(x => dozeFlags.includes(x))&&!valid,
        ...Object.fromEntries(jobs.map((job,i) => [job,valid===locals[i]])),
        ...Object.fromEntries(liveJobs.map((job,i) => [job,manual&&none&&ctx.github.ref===liveRefs[i]&&typed[liveFlags[i]]===true])),
        browser:!valid&&!nativeOnly&&!(manual&&fixtureRequested),
    };
}
const assertDecision=ctx => expect({ctx,decision:decide(ctx)}).toEqual({ctx,decision:expected(ctx)});
describe('Exclusive isolated fixture-only admission',() => {
    it('reconstructs the exact Doze B workflow and its preceding legacy projection',() => {
        const prior=projectPreFixtureBrowserWorkflow(workflow);
        expect(crypto.createHash('sha1').update('blob '+Buffer.byteLength(prior)+'\0'+prior).digest('hex')).toBe(priorBrowserBlob);
        expect(projectPreDozeBrowserWorkflow(workflow)).toBe(projectPreDozeBrowserWorkflow(prior));
        for(const [job,guard] of Object.entries(reviewedFixtureGuardBlocks)) {
            expect(guards[job]).toBeDefined();
            expect(() => actualFixtureExpressions(workflow.replace(guard,'        if: >-\n            true\n'))).toThrow();
        }
        for(const altered of [
            workflow.replace('            fixture_only_qa: true','            fixture_only_qa: false'),
            workflow.replace('            fixture_only_qa: false','            fixture_only_qa: true'),
            workflow.replace('                  exit 1','                  exit 0'),
            workflow.replace('        uses: ./.github/workflows/android-local-timer-qa.yml','        secrets: inherit\n        uses: ./.github/workflows/android-local-timer-qa.yml'),
            workflow.replace('timeout-minutes: 12','timeout-minutes: 13'),
        ]) {
            expect(() => projectPreFixtureBrowserWorkflow(altered)).toThrow();
        }
    });
    it('all canonical flags retain exact exclusivity, invalid fixture never launches anything except reject',() => {
        for(let mask=0;mask<2**keys.length;mask++){
            const typed=flags(mask);assertDecision(context('workflow_dispatch',restRef,typed,rawFlags(typed)));
        }
        for(const event of ['pull_request','push','repository_dispatch']){
            assertDecision(context(event,restRef,{},{}));
            const typed=flags(2**keys.length-1);assertDecision(context(event,restRef,typed,rawFlags(typed)));
        }
    });
    it('rejects malformed, missing, combined and foreign fixture selections without any old gate',() => {
        const typed=flags();typed[fixtureFlag]=true;const raw=rawFlags(typed);
        for(const key of keys) {
            for(const bad of [undefined,'','invalid','1',key===fixtureFlag?'false':'true']) {
                assertDecision(context('workflow_dispatch',restRef,typed,{...raw,[key]:bad}));
            }
        }
        for(const ref of [...liveRefs,'refs/heads/main']) {
            for(const repo of [repository,'fork/gym']) {
                for(const caller of [repo+'/.github/workflows/browser-gates.yml@'+ref,repo+'/.github/workflows/other.yml@'+ref]) {
                    assertDecision(context('workflow_dispatch',ref,typed,raw,repo,caller));
                }
            }
        }
        for(const rawValue of ['true','invalid','1']) {
            for(const omitted of [undefined,false]){
                const mixed={...flags(),...Object.fromEntries(liveFlags.map(x => [x,true])),[fixtureFlag]:omitted};
                assertDecision(context('workflow_dispatch',restRef,mixed,{...rawFlags(mixed),[fixtureFlag]:rawValue}));
            }
        }
        const legacy=Object.fromEntries(liveFlags.map(x => [x,false]));
        assertDecision(context('workflow_dispatch',restRef,legacy,rawFlags(legacy)));
    });
    it('rejects every unreviewed local timer callee schema, selector, scenario, privilege or runtime mutation', () => {
        const local = projectPreShadowLocalTimerWorkflow(read('.github/workflows/android-local-timer-qa.yml'));
        for (const altered of [
            local.replace('            fixture_only_qa:\n', '            other_qa:\n'),
            local.replace('                required: true\npermissions:\n', '                required: false\npermissions:\n'),
            local.replace('inputs.physical_timer_qa == true && inputs.fixture_only_qa == false', 'inputs.physical_timer_qa == true && inputs.fixture_only_qa == true'),
            local.replace('inputs.fixture_only_qa == true && inputs.physical_timer_qa == false', 'inputs.fixture_only_qa == true && inputs.physical_timer_qa == true'),
            local.replace("github.event.inputs.local_fixture_qa == 'false'", "github.event.inputs.local_fixture_qa == 'true'"),
            local.replace("github.event.inputs.local_physical_timer_qa == 'false'", "github.event.inputs.local_physical_timer_qa == 'true'"),
            local.replace("github.event.inputs.local_doze_start_probe == 'false'", "github.event.inputs.local_doze_start_probe == 'true'"),
            local.replace('                  persist-credentials: false', '                  secrets: inherit\n                  persist-credentials: false'),
            local.replace('timeout-minutes: 30', 'timeout-minutes: 31'),
            local.replace('disposable-api36-fixture-only', 'other-mode'),
            local.replace("'fixture-only' || (github.event_name", "'physical' || (github.event_name"),
            local.replace('--project demo-gym-sync', '--project other-demo'),
        ]) {
            expect(altered).not.toBe(local);
            expect(() => projectPreFixtureLocalTimerWorkflow(altered)).toThrow();
        }
    });
    it('uses the same local-only APK/emulator workflow with explicit opposite call flags and no secrets',() => {
        const local=projectPreShadowLocalTimerWorkflow(read('.github/workflows/android-local-timer-qa.yml'));
        const prior = projectPreFixtureLocalTimerWorkflow(local);
        expect(crypto.createHash('sha1').update('blob ' + Buffer.byteLength(prior) + '\0' + prior).digest('hex')).toBe(priorLocalTimerWorkflowBlob);
        expect(local).toMatch(/^ {4}workflow_call:\n {8}inputs:\n {12}physical_timer_qa:\n {16}description: [^\n]+\n {16}type: boolean\n {16}required: true\n {12}fixture_only_qa:\n {16}description: [^\n]+\n {16}type: boolean\n {16}required: true\npermissions:\n {4}contents: read\njobs:/m);
        expect(local).toContain("github.event.inputs.local_physical_timer_qa == 'true' && github.event.inputs.local_fixture_qa == 'false'");
        expect(local).toContain("github.event.inputs.local_fixture_qa == 'true' && github.event.inputs.local_physical_timer_qa == 'false'");
        expect(workflow).toContain('    ' + fixtureJob + ':\n' + reviewedFixtureGuardBlocks[fixtureJob] +
            '        uses: ./.github/workflows/android-local-timer-qa.yml\n        with:\n            physical_timer_qa: false\n            fixture_only_qa: true\n        permissions:\n            contents: read\n');
        expect(workflow).toContain('        uses: ./.github/workflows/android-local-timer-qa.yml\n        with:\n            physical_timer_qa: true\n            fixture_only_qa: false\n        permissions:\n            contents: read\n');
        expect(local).toContain('inputs.fixture_only_qa == true && inputs.physical_timer_qa == false');
        expect(local).toContain('inputs.physical_timer_qa == true && inputs.fixture_only_qa == false');
        for(const flag of keys.filter(x => x!==fixtureFlag&&x!==localFlags[0]))expect(local).toContain('github.event.inputs.'+flag+" == 'false'");
        expect(local).toContain('--project demo-gym-sync');
        expect(local).not.toMatch(/secrets[.:]/);
        expect(local).toContain('GYM_LOCAL_TIMER_SCENARIO: '+'$'+"{{ inputs.fixture_only_qa == true && 'fixture-only' || 'integrated' }}");
        const shell=read('android/live-qa/run-timer-local-qa.sh');
        const branch=shell.indexOf('if [ "$scenario" = fixture-only ]; then\n    fixture_only_proved=1\n    exit 0\nfi');
        expect(branch).toBeGreaterThan(shell.indexOf("assert b['actualLocalAuth'] is True and a['fieldsHash']==b['fieldsHash']"));
        expect(shell.indexOf('phase verifyTimerMultiSet NativeLiveJourneyTest')).toBeGreaterThan(branch);
    });
});
