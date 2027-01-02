/** @jest-environment node */
import fs from 'node:fs';
import vm from 'node:vm';
import crypto from 'node:crypto';
import { describe, expect, it } from '@jest/globals';
import { repository, restRef, callerRef, liveFlags, liveJobs, liveRefs } from '../utils/browser-gates-contract.js';
import { localFlags, localJobs, rejectJobs, dozeFlags } from '../utils/doze-gates-contract.js';
import { fixtureFlag, fixtureJob, fixtureRejectJob, projectPreFixtureBrowserWorkflow, projectPreFixtureLocalTimerWorkflow } from '../utils/fixture-gates-contract.js';
import { shadowFlag, shadowJob, shadowRejectJob, reviewedShadowGuardBlocks, actualShadowExpressions,
    projectPreShadowBrowserWorkflow, projectPreShadowLocalTimerWorkflow, priorShadowBrowserBlob, priorShadowCalleeBlob } from '../utils/shadow-gates-contract.js';

const read = p => fs.readFileSync(new URL('../../'+p,import.meta.url),'utf8').replace(/\r\n/g,'\n');
import { projectPreColdBrowserWorkflow, projectPreColdLocalTimerWorkflow } from '../utils/cold-gates-contract.js';
const workflow=projectPreColdBrowserWorkflow(read('.github/workflows/browser-gates.yml'));
const guards=actualShadowExpressions(workflow);
const scripts=Object.fromEntries(Object.entries(guards).map(([job,expression]) => [job,new vm.Script(expression)]));
const locals=[...localFlags,fixtureFlag,shadowFlag], jobs=[...localJobs,fixtureJob,shadowJob], keys=[...liveFlags,...locals];
const flags=(mask=0) => Object.fromEntries(keys.map((key,i) => [key,Boolean(mask&(1<<i))]));
const rawFlags=typed => Object.fromEntries(Object.entries(typed).map(([key,value]) => [key,String(value)]));
const context=(event,ref,typed,raw,repo=repository,caller=repo+'/.github/workflows/browser-gates.yml@'+ref) => ({
    github:{event_name:event,ref,repository:repo,workflow_ref:caller,event:{inputs:raw}},inputs:typed,
});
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
    const shadowRequested=requested.includes(shadowFlag),fixtureRequested=requested.includes(fixtureFlag),none=requested.length===0;
    const nativeOnly=manual&&none&&ctx.github.ref===restRef&&typed[liveFlags[0]]===true&&typed[liveFlags[1]]===false&&typed[liveFlags[2]]===false;
    return {
        [shadowRejectJob]:manual&&shadowRequested&&valid!==shadowFlag,
        [fixtureRejectJob]:manual&&!shadowRequested&&fixtureRequested&&valid!==fixtureFlag,
        [rejectJobs[0]]:manual&&!shadowRequested&&!fixtureRequested&&requested.includes(localFlags[0])&&valid!==localFlags[0],
        [rejectJobs[1]]:manual&&!shadowRequested&&!fixtureRequested&&!requested.includes(localFlags[0])&&requested.some(x => dozeFlags.includes(x))&&!valid,
        ...Object.fromEntries(jobs.map((job,i) => [job,valid===locals[i]])),
        ...Object.fromEntries(liveJobs.map((job,i) => [job,manual&&none&&ctx.github.ref===liveRefs[i]&&typed[liveFlags[i]]===true])),
        browser:!valid&&!nativeOnly&&!(manual&&(fixtureRequested||shadowRequested)),
    };
}
const assertDecision=ctx => expect({ctx,decision:decide(ctx)}).toEqual({ctx,decision:expected(ctx)});
const blob=s => crypto.createHash('sha1').update('blob '+Buffer.byteLength(s)+'\0'+s).digest('hex');
describe('Independent local normal shadow admission',() => {
    it('reconstructs exact previous Browser and callee bytes before the existing fixture legacy chain',() => {
        const prior=projectPreShadowBrowserWorkflow(workflow);
        const callee=projectPreColdLocalTimerWorkflow(read('.github/workflows/android-local-timer-qa.yml')),oldCallee=projectPreShadowLocalTimerWorkflow(callee);
        expect(blob(prior)).toBe(priorShadowBrowserBlob);
        expect(blob(oldCallee)).toBe(priorShadowCalleeBlob);
        expect(projectPreFixtureBrowserWorkflow(workflow)).toBe(projectPreFixtureBrowserWorkflow(prior));
        expect(projectPreFixtureLocalTimerWorkflow(callee)).toBe(projectPreFixtureLocalTimerWorkflow(oldCallee));
        for(const [job,guard] of Object.entries(reviewedShadowGuardBlocks)) {
            expect(guards[job]).toBeDefined();
            expect(() => actualShadowExpressions(workflow.replace(guard,'        if: >-\n            true\n'))).toThrow();
        }
        for(const changed of [
            workflow.replace('            shadow_normal_qa: true','            shadow_normal_qa: false'),
            workflow.replace('            shadow_normal_qa: false','            shadow_normal_qa: true'),
            workflow.replace('                  exit 1','                  exit 0'),
            workflow.replace('        uses: ./.github/workflows/android-local-timer-qa.yml','        secrets: inherit\n        uses: ./.github/workflows/android-local-timer-qa.yml'),
            workflow.replace('timeout-minutes: 12','timeout-minutes: 13'),
        ]) {
            expect(changed).not.toBe(workflow);
            expect(() => projectPreShadowBrowserWorkflow(changed)).toThrow();
        }
        for(const changed of [
            callee.replace('            shadow_normal_qa:\n','            other_qa:\n'),
            callee.replace('inputs.shadow_normal_qa == true && inputs.physical_timer_qa == false','inputs.shadow_normal_qa == true && inputs.physical_timer_qa == true'),
            callee.replace("github.event.inputs.local_shadow_normal == 'false'","github.event.inputs.local_shadow_normal == 'true'"),
            callee.replace("github.event.inputs.local_fixture_qa == 'false'","github.event.inputs.local_fixture_qa == 'true'"),
            callee.replace('disposable-api36-shadow-normal','unknown'),
            callee.replace('timeout-minutes: 30','timeout-minutes: 31'),
            callee.replace('--project demo-gym-sync','--project other-demo'),
        ]) {
            expect(changed).not.toBe(callee);
            expect(() => projectPreShadowLocalTimerWorkflow(changed)).toThrow();
        }
    });
    it('keeps canonical local/live selections exclusive and every invalid shadow request only red',() => {
        for(let mask=0;mask<2**keys.length;mask++) {
            const typed=flags(mask);assertDecision(context('workflow_dispatch',restRef,typed,rawFlags(typed)));
        }
        for(const event of ['pull_request','push','repository_dispatch']) {
            assertDecision(context(event,restRef,{},{}));
            const typed=flags(2**keys.length-1);assertDecision(context(event,restRef,typed,rawFlags(typed)));
        }
    });
    it('rejects missing/wrong raw flags, malformed selectors and foreign callers without old gate execution',() => {
        const typed=flags();typed[shadowFlag]=true;const raw=rawFlags(typed);
        for(const key of keys) {
            for(const bad of [undefined,'','invalid','1',key===shadowFlag?'false':'true']) {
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
            for(const omitted of [undefined,false]) {
                const mixed={...flags(),...Object.fromEntries(liveFlags.map(x => [x,true])),[shadowFlag]:omitted};
                assertDecision(context('workflow_dispatch',restRef,mixed,{...rawFlags(mixed),[shadowFlag]:rawValue}));
            }
        }
        const legacy=Object.fromEntries(liveFlags.map(x => [x,false]));
        assertDecision(context('workflow_dispatch',restRef,legacy,rawFlags(legacy)));
    });
    it('uses the existing local-only venue and layout producer, never substitutes legacy normal on failure',() => {
        const callee=read('.github/workflows/android-local-timer-qa.yml');
        expect(callee).toContain('            shadow_normal_qa:\n');
        expect(callee).toContain('inputs.shadow_normal_qa == true && inputs.physical_timer_qa == false && inputs.fixture_only_qa == false');
        for(const flag of keys.filter(x => x!==shadowFlag&&x!==fixtureFlag&&x!==localFlags[0]))expect(callee).toContain('github.event.inputs.'+flag+" == 'false'");
        expect(callee).toContain('--project demo-gym-sync');
        expect(callee).not.toMatch(/secrets[.:]/);
        const shell=read('android/live-qa/run-timer-local-qa.sh');
        const layout=shell.indexOf('phase verifyTimerMultiSet NativeLiveJourneyTest'),shadow=shell.indexOf('phase verifyTimerNormalProbe NativeNormalShadowJourneyTest');
        const normal=shell.indexOf('phase verifyTimerNormalProbe NativeRealTimerJourneyTest');
        expect(shadow).toBeGreaterThan(layout);expect(normal).toBeGreaterThan(shadow);
        const gate=shell.indexOf('[[ "$shadow_exit" == 0 ]]',shadow);
        expect(gate).toBeGreaterThan(shadow);
        expect(shell.indexOf('python3 android/live-qa/validate-shadow-normal.py "$evidence" "$private/native-local-normal-shadow.json"',gate)).toBeGreaterThan(gate);
    });
});
