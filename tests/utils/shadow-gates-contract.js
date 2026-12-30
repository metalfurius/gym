// Exact independent shadow route projection to reviewed e473. The existing
// fixture, Doze, physical and legacy source hashes remain authoritative.
import crypto from 'node:crypto';
import { hasColdBrowserRoute, hasColdLocalTimerRoute, projectPreColdBrowserWorkflow, projectPreColdLocalTimerWorkflow } from './cold-gates-contract.js';
import { restRef,repository,callerRef,liveFlags,liveJobs,legacyLive,localFlag } from './browser-gates-contract.js';
export const shadowFlag='local_shadow_normal';
export const shadowJob='android-local-shadow-normal';
export const shadowRejectJob='reject-invalid-local-shadow-normal';
export const priorShadowBrowserBlob='d7e6e6e367977ffe8d61fac03ed51cbdf45850be';
export const priorShadowCalleeBlob='789cd5ccdb7a15fe225a6c65d8f3f0f88a5c9a28';
const fixtureFlag='local_fixture_qa';
const priorFlags=[localFlag,'local_doze_venue','local_doze_alarm','local_doze_start_probe',fixtureFlag];
const priorJobs=['android-local-physical','android-local-doze-venue','android-local-doze-alarm','android-local-doze-start-probe','android-local-fixture'];
const physicalReject='reject-invalid-local-physical',dozeReject='reject-invalid-local-doze',fixtureReject='reject-invalid-local-fixture';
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
function blocks(withShadow) {
    const flags=withShadow?[...priorFlags,shadowFlag]:priorFlags;
    const validByFlag=Object.fromEntries(flags.map(flag => [flag,valid(flag,flags)]));
    const neutralAll=flags.map(neutral).join(' &&\n');
    const prefix=manual+' &&\n'+(withShadow?'!'+requested(shadowFlag)+' &&\n':'');
    const oldRejectPrefix=prefix+'!'+requested(fixtureFlag)+' &&\n';
    const result={
        [physicalReject]:folded(oldRejectPrefix+requested(localFlag)+' && !('+validByFlag[localFlag]+')'),
        [dozeReject]:folded(oldRejectPrefix+'!'+requested(localFlag)+' &&\n('+priorFlags.slice(1,4).map(requested).join(' || ')+') && '+priorFlags.slice(1,4).map(flag => '!('+validByFlag[flag]+')').join(' && ')),
        [fixtureReject]:folded(prefix+requested(fixtureFlag)+' && !('+validByFlag[fixtureFlag]+')'),
        ...Object.fromEntries(priorJobs.map((job,i) => [job,folded(validByFlag[priorFlags[i]])])),
        ...Object.fromEntries(liveJobs.map(job => [job,folded(legacyLive[job]+' &&\n'+neutralAll)])),
        browser:folded('$'+'{{ '+(withShadow?'!('+manual+' && '+requested(shadowFlag)+') && ':'')+
            '!('+manual+' && '+requested(fixtureFlag)+') && !('+legacyNativeOnly+' &&\n'+neutralAll+') && '+
            priorFlags.slice(0,4).map(flag => '!('+validByFlag[flag]+')').join(' && ')+' }}'),
    };
    if(withShadow) {
        result[shadowRejectJob]=folded(manual+' &&\n'+requested(shadowFlag)+' && !('+validByFlag[shadowFlag]+')');
        result[shadowJob]=folded(validByFlag[shadowFlag]);
    }
    return result;
}
const oldBlocks=blocks(false);
export const reviewedShadowGuardBlocks=blocks(true);
const inputAnchor='            qa_run_id:\n';
const newInput=[
    '            local_shadow_normal:',
    '                description: Run only independent local installed normal-screen shadow (no live service or release acceptance)',
    '                type: boolean',
    '                required: false',
    '                default: false',
    inputAnchor,
].join('\n');
const oldCall=(physical,fixture) => '        uses: ./.github/workflows/android-local-timer-qa.yml\n        with:\n'+
    '            physical_timer_qa: '+physical+'\n            fixture_only_qa: '+fixture+'\n        permissions:\n            contents: read\n';
const newCall=(physical,fixture) => oldCall(physical,fixture).replace('            fixture_only_qa: '+fixture+'\n',
    '            fixture_only_qa: '+fixture+'\n            shadow_normal_qa: false\n');
const liveAnchor='    android-native-live:\n';
const newJobs='    '+shadowRejectJob+':\n'+reviewedShadowGuardBlocks[shadowRejectJob]+[
    '        runs-on: ubuntu-24.04',
    '        timeout-minutes: 2',
    '        permissions: {}',
    '        steps:',
    '            - name: Reject invalid or combined normal shadow QA selection',
    '              run: |',
    "                  echo 'Local normal shadow QA requires the exact repository and branch and every other QA flag explicitly false.'",
    '                  exit 1',
    '',
].join('\n')+'    '+shadowJob+':\n'+reviewedShadowGuardBlocks[shadowJob]+
    '        uses: ./.github/workflows/android-local-timer-qa.yml\n        with:\n            physical_timer_qa: false\n            fixture_only_qa: false\n            shadow_normal_qa: true\n        permissions:\n            contents: read\n';
const delta=(before,after,label) => ({before,after,label});
const browserDeltas=[
    ...Object.entries(oldBlocks).map(([job,before]) => delta(before,reviewedShadowGuardBlocks[job],job)),
    delta(inputAnchor,newInput,'shadow input'),
    delta(oldCall('true','false'),newCall('true','false'),'old physical call'),
    delta(oldCall('false','true'),newCall('false','true'),'old fixture call'),
    delta(liveAnchor,newJobs+liveAnchor,'shadow jobs'),
];
const calleeDeltas=[
    delta('                required: true\npermissions:\n',
        '                required: true\n            shadow_normal_qa:\n                description: Explicit same-commit call for independent local native normal-screen shadow only\n                type: boolean\n                required: true\npermissions:\n', 'shadow call schema'),
    delta("            ((inputs.physical_timer_qa == true && inputs.fixture_only_qa == false &&\n            github.event.inputs.local_physical_timer_qa == 'true' && github.event.inputs.local_fixture_qa == 'false') ||\n            (inputs.fixture_only_qa == true && inputs.physical_timer_qa == false &&\n            github.event.inputs.local_fixture_qa == 'true' && github.event.inputs.local_physical_timer_qa == 'false')) &&",
        "            ((inputs.physical_timer_qa == true && inputs.fixture_only_qa == false && inputs.shadow_normal_qa == false &&\n            github.event.inputs.local_physical_timer_qa == 'true' && github.event.inputs.local_fixture_qa == 'false' && github.event.inputs.local_shadow_normal == 'false') ||\n            (inputs.fixture_only_qa == true && inputs.physical_timer_qa == false && inputs.shadow_normal_qa == false &&\n            github.event.inputs.local_fixture_qa == 'true' && github.event.inputs.local_physical_timer_qa == 'false' && github.event.inputs.local_shadow_normal == 'false') ||\n            (inputs.shadow_normal_qa == true && inputs.physical_timer_qa == false && inputs.fixture_only_qa == false &&\n            github.event.inputs.local_shadow_normal == 'true' && github.event.inputs.local_physical_timer_qa == 'false' && github.event.inputs.local_fixture_qa == 'false')) &&", 'shadow callee guard'),
    delta("                  GYM_LOCAL_TIMER_SCENARIO: ${{ inputs.fixture_only_qa == true && 'fixture-only' || 'integrated' }}\n                  GYM_LOCAL_FIXTURE_ONLY: ${{ inputs.fixture_only_qa == true && 'disposable-api36-fixture-only' || '' }}\n",
        "                  GYM_LOCAL_TIMER_SCENARIO: ${{ inputs.shadow_normal_qa == true && 'normal-shadow' || (inputs.fixture_only_qa == true && 'fixture-only' || 'integrated') }}\n                  GYM_LOCAL_FIXTURE_ONLY: ${{ inputs.fixture_only_qa == true && 'disposable-api36-fixture-only' || '' }}\n                  GYM_LOCAL_SHADOW_NORMAL: ${{ inputs.shadow_normal_qa == true && 'disposable-api36-shadow-normal' || '' }}\n", 'shadow scenario environment'),
    delta("                  name: native-timer-local-${{ inputs.fixture_only_qa == true && 'fixture-only' || (github.event_name == 'pull_request' && 'accessibility-page' || 'physical') }}-${{ github.sha }}-${{ github.run_attempt }}\n",
        "                  name: native-timer-local-${{ inputs.shadow_normal_qa == true && 'normal-shadow' || (inputs.fixture_only_qa == true && 'fixture-only' || (github.event_name == 'pull_request' && 'accessibility-page' || 'physical')) }}-${{ github.sha }}-${{ github.run_attempt }}\n", 'shadow artifact scenario'),
];
function project(source,deltas,priorBlob) {
    let projected=source;
    for(const {before,after,label} of [...deltas].reverse()) {
        if(projected.split(after).length!==2)throw new Error('Unreviewed shadow workflow change: '+label);
        projected=projected.replace(after,() => before);
    }
    const sha=crypto.createHash('sha1').update('blob '+Buffer.byteLength(projected)+'\0'+projected).digest('hex');
    if(sha!==priorBlob)throw new Error('Unreviewed prior shadow workflow bytes');
    return projected;
}
export const hasShadowBrowserRoute=source => source.includes('            local_shadow_normal:\n');
export const hasShadowCalleeRoute=source => source.includes('            shadow_normal_qa:\n');
export const projectPreShadowBrowserWorkflow=source => project(hasColdBrowserRoute(source) ? projectPreColdBrowserWorkflow(source) : source,browserDeltas,priorShadowBrowserBlob);
export const projectPreShadowLocalTimerWorkflow=source => project(hasColdLocalTimerRoute(source) ? projectPreColdLocalTimerWorkflow(source) : source,calleeDeltas,priorShadowCalleeBlob);
export function actualShadowExpressions(source) {
    if(hasColdBrowserRoute(source))source=projectPreColdBrowserWorkflow(source);
    projectPreShadowBrowserWorkflow(source);
    return Object.fromEntries(Object.entries(reviewedShadowGuardBlocks).map(([job,expected]) => {
        const start=source.indexOf('    '+job+':\n');
        if(start===-1)throw new Error('Missing shadow workflow job: '+job);
        const block=source.slice(start+job.length+6).split(/^ {4}[a-z][a-z-]+:\n/m)[0];
        const gate=block.match(/^ {8}if: >-\n(?: {12}[^\n]*\n)+/m)?.[0];
        if(gate!==expected || (block.match(/^ {8}if: .+$/gm)||[]).length!==1)throw new Error('Unreviewed shadow guard: '+job);
        const expr=gate.slice('        if: >-\n'.length).trim().split('\n').map(line => line.trim()).join(' ');
        return [job,expr.startsWith('$'+'{{ ')&&expr.endsWith(' }}')?expr.slice(4,-3):expr];
    }));
}
