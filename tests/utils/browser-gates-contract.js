// Fixed reviewed deltas only. Reconstruct the legacy workflow for its existing
// immutable SHA contracts; never strip arbitrary YAML or bless new body hashes.
export const restRef = 'refs/heads/codex/android-native-rest-flow';
export const repository = 'metalfurius/gym';
export const callerRef = repository + '/.github/workflows/browser-gates.yml@' + restRef;
export const liveFlags = ['android_native_qa', 'real_firebase_qa', 'real_editor_qa'];
export const liveJobs = ['android-native-live', 'real-sync-qa', 'real-editor-qa'];
export const liveRefs = [restRef, 'refs/heads/codex/roadmap-02-history-sync', 'refs/heads/codex/roadmap-06-current'];
export const localFlag = 'local_physical_timer_qa';

export const legacyLive = Object.fromEntries(liveJobs.map((job, i) => [
    job, "github.event_name == 'workflow_dispatch' && inputs." + liveFlags[i] + " == true && github.ref == '" + liveRefs[i] + "'",
]));
const legacyNativeOnly = legacyLive['android-native-live'] + ' && inputs.real_firebase_qa == false && inputs.real_editor_qa == false';
export const legacyBrowserGuard = '        if: ${{ !(' + legacyNativeOnly + ') }}\n';

const localSuppressed = "(inputs.local_physical_timer_qa != true && (github.event.inputs.local_physical_timer_qa == '' || github.event.inputs.local_physical_timer_qa == 'false'))";
const localRequested = "github.event_name == 'workflow_dispatch' &&\n" +
    "(inputs.local_physical_timer_qa == true || (github.event.inputs.local_physical_timer_qa != '' && github.event.inputs.local_physical_timer_qa != 'false'))";
const validLocal = [
    "github.event_name == 'workflow_dispatch' &&",
    "github.repository == 'metalfurius/gym' &&",
    "github.ref == 'refs/heads/codex/android-native-rest-flow' &&",
    "github.workflow_ref == 'metalfurius/gym/.github/workflows/browser-gates.yml@refs/heads/codex/android-native-rest-flow' &&",
    'inputs.local_physical_timer_qa == true &&',
    "github.event.inputs.local_physical_timer_qa == 'true' &&",
    'inputs.android_native_qa == false &&',
    'inputs.real_firebase_qa == false &&',
    'inputs.real_editor_qa == false &&',
    "github.event.inputs.android_native_qa == 'false' &&",
    "github.event.inputs.real_firebase_qa == 'false' &&",
    "github.event.inputs.real_editor_qa == 'false'",
].join('\n');
const folded = expression => '        if: >-\n' + expression.split('\n').map(line => '            ' + line + '\n').join('');
export const reviewedGuardBlocks = {
    'reject-invalid-local-physical': folded(localRequested + ' && !(' + validLocal + ')'),
    'android-local-physical': folded(validLocal),
    ...Object.fromEntries(liveJobs.map(job => [job, folded(legacyLive[job] + ' &&\n' + localSuppressed)])),
    browser: folded('${{ !(' + legacyNativeOnly + ' &&\n' + localSuppressed + ') && !(' + validLocal + ') }}'),
};

const newInput = [
    '            local_physical_timer_qa:',
    '                description: Run only the isolated physical Android timer diagnostic (local demo Firebase emulators; no cloud account)',
    '                type: boolean',
    '                required: false',
    '                default: false',
    '',
].join('\n');
const rejectJob = '    reject-invalid-local-physical:\n' + reviewedGuardBlocks['reject-invalid-local-physical'] + [
    '        runs-on: ubuntu-24.04',
    '        timeout-minutes: 2',
    '        permissions: {}',
    '        steps:',
    '            - name: Reject invalid or combined local physical QA selection',
    '              run: |',
    "                  echo 'Local physical timer QA requires the exact repository and branch and all three live flags explicitly false.'",
    '                  exit 1',
    '',
].join('\n');
const localJob = '    android-local-physical:\n' + reviewedGuardBlocks['android-local-physical'] + [
    '        uses: ./.github/workflows/android-local-timer-qa.yml',
    '        with:',
    '            physical_timer_qa: true',
    '        permissions:',
    '            contents: read',
    '',
].join('\n');

function replaceExactlyOnce(source, from, to, label) {
    if (source.split(from).length !== 2) throw new Error('Unreviewed workflow change: ' + label);
    return source.replace(from, to);
}

export function projectLegacyBrowserWorkflow(source) {
    let projected = replaceExactlyOnce(source, newInput, '', 'local input');
    projected = replaceExactlyOnce(projected, rejectJob, '', 'reject job');
    projected = replaceExactlyOnce(projected, localJob, '', 'local call job');
    for (const job of liveJobs) {
        projected = replaceExactlyOnce(projected, reviewedGuardBlocks[job], '        if: ' + legacyLive[job] + '\n', job);
    }
    return replaceExactlyOnce(projected, reviewedGuardBlocks.browser, legacyBrowserGuard, 'browser guard');
}

function unfold(block) {
    const expression = block.slice('        if: >-\n'.length).trim().split('\n').map(line => line.trim()).join(' ');
    return expression.startsWith('${{ ') && expression.endsWith(' }}') ? expression.slice(4, -3) : expression;
}
export const reviewedExpressions = Object.fromEntries(Object.entries(reviewedGuardBlocks).map(([job, block]) => [job, unfold(block)]));

export function actualBrowserExpressions(source) {
    const result = {};
    for (const [job, expected] of Object.entries(reviewedGuardBlocks)) {
        const start = source.indexOf('    ' + job + ':\n');
        if (start === -1) throw new Error('Missing workflow job: ' + job);
        const block = source.slice(start + job.length + 6).split(/^ {4}[a-z][a-z-]+:\n/m)[0];
        const gate = block.match(/^ {8}if: >-\n(?: {12}[^\n]*\n)+/m)?.[0];
        if (gate !== expected || (block.match(/^ {8}if: .+$/gm) || []).length !== 1) {
            throw new Error('Unreviewed workflow guard: ' + job);
        }
        result[job] = unfold(gate);
    }
    return result;
}
