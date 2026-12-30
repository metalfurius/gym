// Exact reviewed before/after deltas. First reconstruct the physical-route
// workflow at 46d186d, then its unchanged legacy projection; never strip
// arbitrary YAML, accept a malformed guard, or bless a new body hash.
import crypto from 'node:crypto';
import { hasFixtureRoute, projectPreFixtureBrowserWorkflow } from './fixture-gates-contract.js';
import { projectLegacyBrowserWorkflow, reviewedGuardBlocks as priorGuards,
    restRef, repository, callerRef, liveFlags, liveJobs, legacyLive, localFlag } from './browser-gates-contract.js';
export { legacyBrowserGuard } from './browser-gates-contract.js';
export const dozeFlags = ['local_doze_venue', 'local_doze_alarm', 'local_doze_start_probe'];
export const localFlags = [localFlag, ...dozeFlags];
export const localJobs = ['android-local-physical', 'android-local-doze-venue', 'android-local-doze-alarm', 'android-local-doze-start-probe'];
export const rejectJobs = ['reject-invalid-local-physical', 'reject-invalid-local-doze'];
const folded = expression => '        if: >-\n' + expression.split('\n').map(line => '            ' + line + '\n').join('');
const neutral = flag => '(inputs.' + flag + ' != true && (github.event.inputs.' + flag + " == '' || github.event.inputs." + flag + " == 'false'))";
const requested = flag => '(inputs.' + flag + ' == true || (github.event.inputs.' + flag + " != '' && github.event.inputs." + flag + " != 'false'))";
const allNeutral = localFlags.map(neutral).join(' &&\n');
const valid = flag => [
    "github.event_name == 'workflow_dispatch' &&",
    "github.repository == '" + repository + "' &&",
    "github.ref == '" + restRef + "' &&",
    "github.workflow_ref == '" + callerRef + "' &&",
    'inputs.' + flag + ' == true &&',
    'github.event.inputs.' + flag + " == 'true' &&",
    ...liveFlags.map(other => 'inputs.' + other + ' == false &&'),
    ...localFlags.filter(other => other !== flag).map(other => 'inputs.' + other + ' == false &&'),
    ...liveFlags.map(other => 'github.event.inputs.' + other + " == 'false' &&"),
    ...localFlags.filter(other => other !== flag).map((other, i, list) => 'github.event.inputs.' + other + " == 'false'" + (i < list.length - 1 ? ' &&' : '')),
].join('\n');
const [validPhysical, validVenue, validAlarm, validProbe] = localFlags.map(valid);
const legacyNativeOnly = legacyLive['android-native-live'] + ' && inputs.real_firebase_qa == false && inputs.real_editor_qa == false';
export const reviewedDozeGuardBlocks = {
    [rejectJobs[0]]: folded("github.event_name == 'workflow_dispatch' &&\n" + requested(localFlag) + ' && !(' + validPhysical + ')'),
    [localJobs[0]]: folded(validPhysical),
    [rejectJobs[1]]: folded("github.event_name == 'workflow_dispatch' &&\n!" + requested(localFlag) + ' &&\n(' + requested(dozeFlags[0]) + ' || ' + requested(dozeFlags[1]) + ' || ' + requested(dozeFlags[2]) + ') && !(' + validVenue + ') && !(' + validAlarm + ') && !(' + validProbe + ')'),
    [localJobs[1]]: folded(validVenue), [localJobs[2]]: folded(validAlarm), [localJobs[3]]: folded(validProbe),
    ...Object.fromEntries(liveJobs.map(job => [job, folded(legacyLive[job] + ' &&\n' + allNeutral)])),
    browser: folded('$' + '{{ !(' + legacyNativeOnly + ' &&\n' + allNeutral + ') && !(' + validPhysical + ') && !(' + validVenue + ') && !(' + validAlarm + ') && !(' + validProbe + ') }}'),
};
const unfold = block => {
    const expression = block.slice('        if: >-\n'.length).trim().split('\n').map(line => line.trim()).join(' ');
    return expression.startsWith('$' + '{{ ') && expression.endsWith(' }}') ? expression.slice(4, -3) : expression;
};
export const reviewedDozeExpressions = Object.fromEntries(Object.entries(reviewedDozeGuardBlocks).map(([job, block]) => [job, unfold(block)]));
const inputAnchor = '            qa_run_id:\n';
const newInputs = [
    '            local_doze_venue:',
    '                description: Run only actual deep-idle venue admission on the disposable API36 emulator (no app or account)',
    '                type: boolean',
    '                required: false',
    '                default: false',
    '            local_doze_alarm:',
    '                description: Run only the local same-generation long Doze alarm diagnostic (demo services; no cloud account)',
    '                type: boolean',
    '                required: false',
    '                default: false',
    '            local_doze_start_probe:',
    '                description: Run only actual local long-rest start marker and scoped cancellation (no Doze or alarm delivery)',
    '                type: boolean',
    '                required: false',
    '                default: false',
    inputAnchor,
].join('\n');
const newJobs = '    ' + rejectJobs[1] + ':\n' + reviewedDozeGuardBlocks[rejectJobs[1]] + [
    '        runs-on: ubuntu-24.04',
    '        timeout-minutes: 2',
    '        permissions: {}',
    '        steps:',
    '            - name: Reject invalid or combined local Doze QA selection',
    '              run: |',
    "                  echo 'Local Doze QA requires exactly one Doze flag, the exact repository and branch, and every other QA flag explicitly false.'",
    '                  exit 1',
    '',
].join('\n') + localJobs.slice(1).map((job, i) => '    ' + job + ':\n' + reviewedDozeGuardBlocks[job] +
    '        uses: ./.github/workflows/android-local-doze-' + (i === 0 ? 'venue' : 'alarm') + '.yml\n' +
    '        with:\n' + (i === 0 ? '            local_doze_venue: true\n' :
        i === 1 ? '            local_doze_alarm: true\n            local_doze_start_probe: false\n' :
            '            local_doze_alarm: false\n            local_doze_start_probe: true\n') +
    '        permissions:\n            contents: read\n').join('');
const liveAnchor = '    android-native-live:\n';
const priorMessage = "                  echo 'Local physical timer QA requires the exact repository and branch and all three live flags explicitly false.'\n";
const newMessage = "                  echo 'Local physical timer QA requires the exact repository and branch and every other QA flag explicitly false.'\n";
const delta = (before, after, label) => ({ before, after, label });
const deltas = [
    delta(inputAnchor, newInputs, 'new Doze inputs'),
    delta(priorGuards[rejectJobs[0]], reviewedDozeGuardBlocks[rejectJobs[0]], 'physical reject guard'),
    delta(priorMessage, newMessage, 'physical invalid message'),
    delta(priorGuards[localJobs[0]], reviewedDozeGuardBlocks[localJobs[0]], 'physical call guard'),
    delta(liveAnchor, newJobs + liveAnchor, 'new Doze jobs'),
    ...liveJobs.map(job => delta(priorGuards[job], reviewedDozeGuardBlocks[job], job + ' guard')),
    delta(priorGuards.browser, reviewedDozeGuardBlocks.browser, 'browser guard'),
];
export function projectPreDozeBrowserWorkflow(source) {
    let projected = hasFixtureRoute(source) ? projectPreFixtureBrowserWorkflow(source) : source;
    for (const { before, after, label } of [...deltas].reverse()) {
        if (projected.split(after).length !== 2) throw new Error('Unreviewed Doze workflow change: ' + label);
        projected = projected.replace(after, before);
    }
    const sha = crypto.createHash('sha1').update('blob ' + Buffer.byteLength(projected) + '\0' + projected).digest('hex');
    if (sha !== '6d4b21ba74d21882ac581f1af28f51450553b252') throw new Error('Unreviewed prior physical workflow bytes');
    return projected;
}
export function projectDozeLegacyWorkflow(source) {
    return projectLegacyBrowserWorkflow(projectPreDozeBrowserWorkflow(source));
}
export function actualDozeExpressions(source) {
    source = hasFixtureRoute(source) ? projectPreFixtureBrowserWorkflow(source) : source;
    projectPreDozeBrowserWorkflow(source);
    const result = {};
    for (const [job, expected] of Object.entries(reviewedDozeGuardBlocks)) {
        const start = source.indexOf('    ' + job + ':\n');
        if (start === -1) throw new Error('Missing workflow job: ' + job);
        const block = source.slice(start + job.length + 6).split(/^ {4}[a-z][a-z-]+:\n/m)[0];
        const gate = block.match(/^ {8}if: >-\n(?: {12}[^\n]*\n)+/m)?.[0];
        if (gate !== expected || (block.match(/^ {8}if: .+$/gm) || []).length !== 1) throw new Error('Unreviewed Doze guard: ' + job);
        result[job] = reviewedDozeExpressions[job];
    }
    return result;
}
