// Exact fixture-route projection to the independently reviewed Doze B Browser
// Gates blob. The pre-existing Doze/physical/legacy hash chain is unchanged.
import crypto from 'node:crypto';
import { hasShadowBrowserRoute, hasShadowCalleeRoute, projectPreShadowBrowserWorkflow, projectPreShadowLocalTimerWorkflow } from './shadow-gates-contract.js';
import { restRef,repository,callerRef,liveFlags,liveJobs,legacyLive,localFlag } from './browser-gates-contract.js';
export const fixtureFlag='local_fixture_qa';
export const fixtureJob='android-local-fixture';
export const fixtureRejectJob='reject-invalid-local-fixture';
export const priorBrowserBlob='aba435e3df8617b954438499c79f639690898bdc';
const priorFlags=[localFlag,'local_doze_venue','local_doze_alarm','local_doze_start_probe'];
const priorJobs=['android-local-physical','android-local-doze-venue','android-local-doze-alarm','android-local-doze-start-probe'];
const physicalReject='reject-invalid-local-physical',dozeReject='reject-invalid-local-doze';
const manual="github.event_name == 'workflow_dispatch'";
const folded=expression => '        if: >-\n'+expression.split('\n').map(line => '            '+line+'\n').join('');
const neutral=flag => '(inputs.'+flag+' != true && (github.event.inputs.'+flag+" == '' || github.event.inputs."+flag+" == 'false'))";
const requested=flag => '(inputs.'+flag+' == true || (github.event.inputs.'+flag+" != '' && github.event.inputs."+flag+" != 'false'))";
const legacyNativeOnly=legacyLive['android-native-live']+' && inputs.real_firebase_qa == false && inputs.real_editor_qa == false';
const valid=(flag,flags) => [
    manual+' &&',
    "github.repository == '"+repository+"' &&",
    "github.ref == '"+restRef+"' &&",
    "github.workflow_ref == '"+callerRef+"' &&",
    'inputs.'+flag+' == true &&',
    'github.event.inputs.'+flag+" == 'true' &&",
    ...liveFlags.map(other => 'inputs.'+other+' == false &&'),
    ...flags.filter(other => other!==flag).map(other => 'inputs.'+other+' == false &&'),
    ...liveFlags.map(other => 'github.event.inputs.'+other+" == 'false' &&"),
    ...flags.filter(other => other!==flag).map((other,i,list) => 'github.event.inputs.'+other+" == 'false'"+(i<list.length-1?' &&':'')),
].join('\n');
function blocks(withFixture) {
    const flags=withFixture?[...priorFlags,fixtureFlag]:priorFlags;
    const validByFlag=Object.fromEntries(flags.map(flag => [flag,valid(flag,flags)]));
    const allNeutral=flags.map(neutral).join(' &&\n');
    const rejectPrefix=manual+' &&\n'+(withFixture?'!'+requested(fixtureFlag)+' &&\n':'');
    const result={
        [physicalReject]:folded(rejectPrefix+requested(localFlag)+' && !('+validByFlag[localFlag]+')'),
        [dozeReject]:folded(rejectPrefix+'!'+requested(localFlag)+' &&\n('+priorFlags.slice(1).map(requested).join(' || ')+') && '+priorFlags.slice(1).map(flag => '!('+validByFlag[flag]+')').join(' && ')),
        ...Object.fromEntries(priorJobs.map((job,i) => [job,folded(validByFlag[priorFlags[i]])])),
        ...Object.fromEntries(liveJobs.map(job => [job,folded(legacyLive[job]+' &&\n'+allNeutral)])),
        browser:folded('$'+'{{ '+(withFixture?'!('+manual+' && '+requested(fixtureFlag)+') && ':'')+'!('+legacyNativeOnly+' &&\n'+allNeutral+') && '+priorFlags.map(flag => '!('+validByFlag[flag]+')').join(' && ')+' }}'),
    };
    if(withFixture) {
        result[fixtureRejectJob]=folded(manual+' &&\n'+requested(fixtureFlag)+' && !('+validByFlag[fixtureFlag]+')');
        result[fixtureJob]=folded(validByFlag[fixtureFlag]);
    }
    return result;
}
const priorBlocks=blocks(false);
export const reviewedFixtureGuardBlocks=blocks(true);
const inputAnchor='            qa_run_id:\n';
const newInput=[
    '            local_fixture_qa:',
    '                description: Run only isolated local demo Auth/Firestore fixture and transport checks (no UI or cloud account)',
    '                type: boolean',
    '                required: false',
    '                default: false',
    inputAnchor,
].join('\n');
const oldCall='        uses: ./.github/workflows/android-local-timer-qa.yml\n        with:\n            physical_timer_qa: true\n        permissions:\n            contents: read\n';
const newCall=oldCall.replace('            physical_timer_qa: true\n','            physical_timer_qa: true\n            fixture_only_qa: false\n');
const liveAnchor='    android-native-live:\n';
const fixtureJobs='    '+fixtureRejectJob+':\n'+reviewedFixtureGuardBlocks[fixtureRejectJob]+[
    '        runs-on: ubuntu-24.04',
    '        timeout-minutes: 2',
    '        permissions: {}',
    '        steps:',
    '            - name: Reject invalid or combined local fixture QA selection',
    '              run: |',
    "                  echo 'Local fixture QA requires the exact repository and branch and every other QA flag explicitly false.'",
    '                  exit 1',
    '',
].join('\n')+'    '+fixtureJob+':\n'+reviewedFixtureGuardBlocks[fixtureJob]+
    '        uses: ./.github/workflows/android-local-timer-qa.yml\n        with:\n            physical_timer_qa: false\n            fixture_only_qa: true\n        permissions:\n            contents: read\n';
const delta=(before,after,label) => ({before,after,label});
const deltas=[
    ...Object.entries(priorBlocks).map(([job,before]) => delta(before,reviewedFixtureGuardBlocks[job],job)),
    delta(inputAnchor,newInput,'fixture input'),
    delta(oldCall,newCall,'physical explicit call'),
    delta(liveAnchor,fixtureJobs+liveAnchor,'fixture jobs'),
];
export const hasFixtureRoute=source => source.includes('            local_fixture_qa:\n');
export function projectPreFixtureBrowserWorkflow(source) {
    let projected=hasShadowBrowserRoute(source)?projectPreShadowBrowserWorkflow(source):source;
    for(const {before,after,label} of [...deltas].reverse()) {
        if(projected.split(after).length!==2)throw new Error('Unreviewed fixture workflow change: '+label);
        projected=projected.replace(after,() => before);
    }
    const sha=crypto.createHash('sha1').update('blob '+Buffer.byteLength(projected)+'\0'+projected).digest('hex');
    if(sha!==priorBrowserBlob)throw new Error('Unreviewed prior Doze B workflow bytes');
    return projected;
}
export function actualFixtureExpressions(source) {
    source=hasShadowBrowserRoute(source)?projectPreShadowBrowserWorkflow(source):source;
    projectPreFixtureBrowserWorkflow(source);
    return Object.fromEntries(Object.entries(reviewedFixtureGuardBlocks).map(([job,expected]) => {
        const start=source.indexOf('    '+job+':\n');
        if(start===-1)throw new Error('Missing fixture workflow job: '+job);
        const block=source.slice(start+job.length+6).split(/^ {4}[a-z][a-z-]+:\n/m)[0];
        const gate=block.match(/^ {8}if: >-\n(?: {12}[^\n]*\n)+/m)?.[0];
        if(gate!==expected || (block.match(/^ {8}if: .+$/gm)||[]).length!==1)throw new Error('Unreviewed fixture guard: '+job);
        const expr=gate.slice('        if: >-\n'.length).trim().split('\n').map(line => line.trim()).join(' ');
        return [job,expr.startsWith('$'+'{{ ')&&expr.endsWith(' }}')?expr.slice(4,-3):expr];
    }));
}

// The original reusable local timer workflow was independently reviewed at
// 6e5217d. Restore only the four exact fixture additions; every other byte,
// including the original PR/manual guard, timeouts, permissions and steps,
// must match that prior Git blob before the legacy assertions can run.
export const priorLocalTimerWorkflowBlob = '7e361cc8447a9bea6f794d32acba50cc16da33a6';
const localTimerDeltas = [
    delta('                required: true\npermissions:\n',
        '                required: true\n            fixture_only_qa:\n                description: Explicit same-commit call for only the isolated local fixture checks, never UI or live service\n                type: boolean\n                required: true\npermissions:\n', 'fixture required input'),
    delta("            inputs.physical_timer_qa == true && github.event.inputs.local_physical_timer_qa == 'true' &&\n",
        "            ((inputs.physical_timer_qa == true && inputs.fixture_only_qa == false &&\n            github.event.inputs.local_physical_timer_qa == 'true' && github.event.inputs.local_fixture_qa == 'false') ||\n            (inputs.fixture_only_qa == true && inputs.physical_timer_qa == false &&\n            github.event.inputs.local_fixture_qa == 'true' && github.event.inputs.local_physical_timer_qa == 'false')) &&\n", 'exclusive fixture callee guard'),
    delta("                  GYM_LOCAL_TIMER_NAVIGATION: ${{ github.event_name == 'pull_request' && 'accessibility-page' || 'physical' }}\n",
        "                  GYM_LOCAL_TIMER_NAVIGATION: ${{ github.event_name == 'pull_request' && 'accessibility-page' || 'physical' }}\n                  GYM_LOCAL_TIMER_SCENARIO: ${{ inputs.fixture_only_qa == true && 'fixture-only' || 'integrated' }}\n                  GYM_LOCAL_FIXTURE_ONLY: ${{ inputs.fixture_only_qa == true && 'disposable-api36-fixture-only' || '' }}\n", 'fixture scenario environment'),
    delta("                  name: native-timer-local-${{ github.event_name == 'pull_request' && 'accessibility-page' || 'physical' }}-${{ github.sha }}-${{ github.run_attempt }}\n",
        "                  name: native-timer-local-${{ inputs.fixture_only_qa == true && 'fixture-only' || (github.event_name == 'pull_request' && 'accessibility-page' || 'physical') }}-${{ github.sha }}-${{ github.run_attempt }}\n", 'fixture artifact scenario'),
];
export function projectPreFixtureLocalTimerWorkflow(source) {
    let projected = hasShadowCalleeRoute(source) ? projectPreShadowLocalTimerWorkflow(source) : source;
    for (const { before, after, label } of [...localTimerDeltas].reverse()) {
        if (projected.split(after).length !== 2) throw new Error('Unreviewed fixture local timer workflow change: ' + label);
        projected = projected.replace(after, () => before);
    }
    const sha = crypto.createHash('sha1').update('blob ' + Buffer.byteLength(projected) + '\0' + projected).digest('hex');
    if (sha !== priorLocalTimerWorkflowBlob) throw new Error('Unreviewed prior local timer workflow bytes');
    return projected;
}
