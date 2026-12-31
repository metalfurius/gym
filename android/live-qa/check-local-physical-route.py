#!/usr/bin/env python3
"""Pure source guard matrix for mutually exclusive physical and Doze routes, not a workflow run.

Read the actual folded if expressions and evaluate the small supported syntax.
The dispatch event supplies string flags, while typed dispatch/call inputs are
Booleans. Missing context properties are empty strings, as in Actions. The
matrix includes malformed/inconsistent flags to prove local requests cannot
open a live-service gate; it is not an emulator or GitHub runtime test.
"""
import hashlib
from itertools import product
import json
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[2]
REF = 'refs/heads/codex/android-native-rest-flow'
REPO = 'metalfurius/gym'
BROWSER = '.github/workflows/browser-gates.yml'
CALLEE = '.github/workflows/android-local-timer-qa.yml'
LOCAL = 'local_physical_timer_qa'
FIXTURE = 'local_fixture_qa'
SHADOW = 'local_shadow_normal'
COLD = 'local_cold_alarm_qa'
COLD_FILE = '.github/workflows/android-local-cold-alarm.yml'
LIVE = ('android_native_qa', 'real_firebase_qa', 'real_editor_qa')
JOBS = ('android-native-live', 'real-sync-qa', 'real-editor-qa')
LIVE_REFS = (REF, 'refs/heads/codex/roadmap-02-history-sync', 'refs/heads/codex/roadmap-06-current')


def job_block(text, name):
    start = re.search(r'^    '+re.escape(name)+r':\n', text, flags=re.M)
    assert start, name
    match = re.search(r'^    [a-zA-Z0-9_-]+:\n', text[start.end():], flags=re.M)
    return text[start.end():start.end()+match.start() if match else len(text)]


def job_if(text, name):
    block = job_block(text, name)
    match = re.search(r'^        if: >-\n((?: {12}[^\n]*\n)+)', block, flags=re.M)
    assert match, name
    expr = ' '.join(x.strip() for x in match.group(1).splitlines())
    if expr.startswith('${{'):
        assert expr.endswith('}}')
        expr = expr[3:-2].strip()
    return expr


# Actions comparisons coerce types when unlike; strings compare without case.
# Only this closed subset is used by the source conditions (no arbitrary eval).
def number(x):
    if x is None or x == '':
        return 0
    if type(x) in (bool, int, float):
        return x
    if isinstance(x, str):
        try:
            y = json.loads(x)
            if type(y) in (int, float):
                return y
        except ValueError:
            pass
    return float('nan')


def equal(a, b):
    if type(a) is type(b):
        return a.casefold() == b.casefold() if isinstance(a, str) else a == b
    return number(a) == number(b)


TOKEN = re.compile(r"\s*('(?:[^']|'')*'|&&|\|\||==|!=|[!(),]|[A-Za-z_][A-Za-z0-9_.-]*|[0-9]+)")


def condition(text, ctx):
    tokens = []
    while text.strip():
        match = TOKEN.match(text)
        assert match, text
        tokens.append(match.group(1))
        text = text[match.end():]
    pos = 0

    def take(*values):
        nonlocal pos
        if pos < len(tokens) and tokens[pos] in values:
            pos += 1
            return tokens[pos-1]
        return None

    def atom():
        nonlocal pos
        if take('('):
            v = disjunction()
            assert take(')')
            return v
        if take('!'):
            return not atom()
        token = tokens[pos]; pos += 1
        if token.startswith("'"):
            return token[1:-1].replace("''", "'")
        if token in ('true', 'false'):
            return token == 'true'
        if token.isdigit():
            return int(token)
        if token == 'startsWith':
            assert take('(')
            a = atom(); assert take(',')
            b = atom(); assert take(')')
            return str(a).casefold().startswith(str(b).casefold())
        assert '.' in token, token
        v = ctx
        for key in token.split('.'):
            v = v.get(key, '') if isinstance(v, dict) else ''
        return v

    def comparison():
        a = atom()
        op = take('==', '!=')
        if op:
            b = atom()
            return equal(a, b) if op == '==' else not equal(a, b)
        assert type(a) is bool, 'Unconstrained truthiness in guard'
        return a

    def conjunction():
        a = comparison()
        while take('&&'):
            b = comparison(); a = a and b
        return a

    def disjunction():
        a = conjunction()
        while take('||'):
            b = conjunction(); a = a or b
        return a

    answer = disjunction()
    assert pos == len(tokens), tokens[pos:]
    assert type(answer) is bool
    return answer


def context(event='workflow_dispatch', ref=REF, repo=REPO, workflow=BROWSER, typed=None, raw=None,
            pr_number=135, pr_repo=REPO, pr_head='codex/android-native-rest-flow', pr_base='main'):
    return {'github': {'event_name': event, 'ref': ref, 'repository': repo,
                       'workflow_ref': repo+'/'+workflow+'@'+ref,
                       'event': {'inputs': raw or {}, 'pull_request': {'number': pr_number,
                                   'head': {'repo': {'full_name': pr_repo}, 'ref': pr_head},
                                   'base': {'ref': pr_base}}}}, 'inputs': typed or {}}


caller_text = (ROOT/BROWSER).read_text()
callee_text = (ROOT/CALLEE).read_text()
LOCAL_FLAGS=(LOCAL,'local_doze_venue','local_doze_alarm','local_doze_start_probe',FIXTURE,SHADOW,COLD)
LOCAL_JOBS=('android-local-physical','android-local-doze-venue','android-local-doze-alarm','android-local-doze-start-probe','android-local-fixture','android-local-shadow-normal','android-local-cold-alarm')
REJECT_JOBS=('reject-invalid-local-physical','reject-invalid-local-doze','reject-invalid-local-fixture','reject-invalid-local-shadow-normal','reject-invalid-local-cold-alarm')
ALL_FLAGS=LIVE+LOCAL_FLAGS
DOZE_FILES=('.github/workflows/android-local-doze-venue.yml','.github/workflows/android-local-doze-alarm.yml','.github/workflows/android-local-doze-alarm.yml')
CALLEE_FILES=(CALLEE,)+DOZE_FILES+(CALLEE,CALLEE,COLD_FILE)
CALLEE_JOBS=('timer-local','doze-venue-local','long-doze-local','long-doze-local','timer-local','timer-local','cold-alarm-local')
CALL_INPUTS=('physical_timer_qa','local_doze_venue','local_doze_alarm','local_doze_start_probe','fixture_only_qa','shadow_normal_qa','local_cold_alarm_qa')
callee_texts=(callee_text,)+tuple((ROOT/p).read_text() for p in DOZE_FILES)+(callee_text,callee_text,(ROOT/COLD_FILE).read_text())
expr = {name: job_if(caller_text, name) for name in (*LOCAL_JOBS,*REJECT_JOBS,'browser',*JOBS)}
callees=tuple(job_if(text,job) for text,job in zip(callee_texts,CALLEE_JOBS))
callee=callees[0]


def decision(ctx):
    return {name: condition(test,ctx) for name,test in expr.items()}


def local_call(ctx, index=0, opt=True):
    # Reusable workflows read their call inputs, not the caller's typed inputs.
    if index in (0,4,5):
        inputs={'physical_timer_qa':index==0 and opt,'fixture_only_qa':index==4 and opt,'shadow_normal_qa':index==5 and opt}
    elif index in (1,6):
        inputs={CALL_INPUTS[index]:opt}
    else:
        inputs={'local_doze_alarm':index==2 and opt,'local_doze_start_probe':index==3 and opt}
    return condition(callees[index], {'github':ctx['github'],'inputs':inputs})


def raw_flags(typed):
    return {k:'true' if v else 'false' for k,v in typed.items()}


def expected(ctx):
    """Independent model over platform-normalized boolean inputs. Malformed
    noncanonical values are tested separately. Actions equality is case-
    insensitive; dispatch itself supplies canonical raw 'true'/'false'."""
    g=ctx['github'];typed=ctx['inputs'];raw=g['event']['inputs']
    manual=g['event_name']=='workflow_dispatch'
    requested=[key for key in LOCAL_FLAGS if typed.get(key) is True or raw.get(key,'') not in ('','false')]
    exact=manual and g['repository']==REPO and g['ref']==REF and g['workflow_ref']==REPO+'/'+BROWSER+'@'+REF
    valid=None
    if exact and len(requested)==1 and all(type(typed.get(key)) is bool and
             typed[key]==(key==requested[0]) and raw.get(key)==('true' if key==requested[0] else 'false') for key in ALL_FLAGS):
        valid=requested[0]
    no_local=not requested
    native_only=manual and no_local and g['ref']==REF and typed.get(LIVE[0]) is True and not any(typed.get(k) is True for k in LIVE[1:])
    d={job:valid==flag for job,flag in zip(LOCAL_JOBS,LOCAL_FLAGS)}
    d.update({REJECT_JOBS[0]:manual and COLD not in requested and SHADOW not in requested and FIXTURE not in requested and LOCAL in requested and valid!=LOCAL,
              REJECT_JOBS[1]:manual and COLD not in requested and SHADOW not in requested and FIXTURE not in requested and LOCAL not in requested and any(x in LOCAL_FLAGS[1:4] for x in requested) and valid is None,
              REJECT_JOBS[2]:manual and COLD not in requested and SHADOW not in requested and FIXTURE in requested and valid!=FIXTURE,
              REJECT_JOBS[3]:manual and COLD not in requested and SHADOW in requested and valid!=SHADOW,
              REJECT_JOBS[4]:manual and COLD in requested and valid!=COLD,
              'browser':valid is None and not native_only and not (manual and (FIXTURE in requested or SHADOW in requested or COLD in requested))})
    d.update({job:manual and no_local and g['ref']==ref and typed.get(flag) is True for job,ref,flag in zip(JOBS,LIVE_REFS,LIVE)})
    return d


def verify(ctx,check_callee=True):
    d=decision(ctx)
    assert d==expected(ctx),(ctx,d,expected(ctx))
    assert sum(d[j] for j in LOCAL_JOBS)<=1 and sum(d[j] for j in REJECT_JOBS)<=1
    if any(d[j] for j in LOCAL_JOBS+REJECT_JOBS):assert not any(d[j] for j in JOBS)
    if check_callee:
        g=ctx['github'];raw=g['event']['inputs']
        exact=g['event_name']=='workflow_dispatch' and g['repository']==REPO and g['ref']==REF and g['workflow_ref']==REPO+'/'+BROWSER+'@'+REF
        for i,flag in enumerate(LOCAL_FLAGS):
            allowed=exact and all(raw.get(key)==('true' if key==flag else 'false') for key in ALL_FLAGS)
            assert local_call(ctx,i)==allowed and not local_call(ctx,i,False),(i,ctx,allowed)


# Verify exact dispatch schema and privilege shape without another dependency.
for index,(flag,job,path,call_input,text) in enumerate(zip(LOCAL_FLAGS,LOCAL_JOBS,CALLEE_FILES,CALL_INPUTS,callee_texts)):
    assert re.search(r'^ {12}'+flag+r':\n {16}description: [^\n]+\n {16}type: boolean\n {16}required: false\n {16}default: false\n',caller_text,re.M)
    call_block=job_block(caller_text,job)
    if index in (0,4,5):
        call_values=('            physical_timer_qa: '+('true' if index==0 else 'false')+'\n'
                     '            fixture_only_qa: '+('true' if index==4 else 'false')+'\n'
                     '            shadow_normal_qa: '+('true' if index==5 else 'false')+'\n')
    elif index in (1,6):
        call_values=f'            {call_input}: true\n'
    else:
        call_values=('            local_doze_alarm: '+('true' if index==2 else 'false')+'\n'
                     '            local_doze_start_probe: '+('true' if index==3 else 'false')+'\n')
    assert re.search(r'^        uses: \./'+re.escape(path)+r'\n        with:\n'+re.escape(call_values)+r'        permissions:\n            contents: read\n$',call_block,re.M)
    assert 'secrets:' not in call_block and 'secrets.' not in call_block and 'secrets.' not in text
    assert 'persist-credentials: false' in text
    if index in (0,4,5):
        assert re.search(r'^ {4}workflow_call:\n {8}inputs:\n {12}physical_timer_qa:\n {16}description: [^\n]+\n {16}type: boolean\n {16}required: true\n {12}fixture_only_qa:\n {16}description: [^\n]+\n {16}type: boolean\n {16}required: true\n {12}shadow_normal_qa:\n {16}description: [^\n]+\n {16}type: boolean\n {16}required: true\npermissions:\n {4}contents: read\njobs:',text,re.M)
    elif index in (1,6):
        assert re.search(r'^ {4}workflow_call:\n {8}inputs:\n {12}'+call_input+r':\n(?: {16}description: [^\n]+\n)? {16}type: boolean\n {16}required: true\npermissions:\n {4}contents: read\njobs:',text,re.M)
    else:
        assert re.search(r'^ {4}workflow_call:\n {8}inputs:\n {12}local_doze_alarm:\n {16}type: boolean\n {16}required: true\n {12}local_doze_start_probe:\n {16}type: boolean\n {16}required: true\npermissions:\n {4}contents: read\njobs:',text,re.M)
for job in REJECT_JOBS:
    assert 'permissions: {}' in job_block(caller_text,job) and 'exit 1' in job_block(caller_text,job)
for text in (callee_text,callee_texts[2],callee_texts[6]):
    assert 'env -u GOOGLE_APPLICATION_CREDENTIALS -u FIREBASE_TOKEN -u FIREBASE_CONFIG -u CLOUDSDK_AUTH_CREDENTIAL_FILE_OVERRIDE' in text
    assert '--only auth,firestore' in text and '--project demo-gym-sync --config firebase.timer-local.json' in text
    assert 'FIREBASE_AUTH_EMULATOR_HOST=127.0.0.1:9099 FIRESTORE_EMULATOR_HOST=127.0.0.1:8189 GCLOUD_PROJECT=demo-gym-sync ./android/live-qa/run-timer-local-qa.sh' in text
assert callee_text.count("github.event_name == 'pull_request' && 'accessibility-page' || 'physical'")==2
assert "GYM_LOCAL_TIMER_SCENARIO: "+'$'+"{{ inputs.shadow_normal_qa == true && 'normal-shadow' || (inputs.fixture_only_qa == true && 'fixture-only' || 'integrated') }}" in callee_text
assert "GYM_LOCAL_SHADOW_NORMAL: "+'$'+"{{ inputs.shadow_normal_qa == true && 'disposable-api36-shadow-normal' || '' }}" in callee_text
assert "GYM_LOCAL_FIXTURE_ONLY: "+'$'+"{{ inputs.fixture_only_qa == true && 'disposable-api36-fixture-only' || '' }}" in callee_text
assert not any(x in callee_texts[1] for x in ('firebase emulators:exec','adb install','gradlew','npm ci','workflow_dispatch:\n'))
assert 'GYM_LOCAL_DOZE_VENUE: disposable-api36-only' in callee_texts[1]
assert 'timeout-minutes: 100' in callee_texts[2] and "GYM_LOCAL_TIMER_SCENARIO: "+'$'+"{{ inputs.local_doze_start_probe && 'long-doze-start-probe' || 'long-doze' }}" in callee_texts[2]
assert 'workflow_dispatch:\n' not in callee_texts[2]
assert 'workflow_dispatch:\n' not in callee_texts[6]
assert 'GYM_LOCAL_TIMER_SCENARIO: ordinary-cold-alarm' in callee_texts[6] and 'GYM_LOCAL_COLD_ALARM: disposable-api36-cold-180-only' in callee_texts[6]
assert 'gym-local-cold-alarm-evidence' in callee_texts[6] and 'native-cold-alarm-local-build-' in callee_texts[6]
assert 'test-cold-alarm.py' in callee_texts[6]
# Dedicated actual normal prelaunch has no Compose/ActivityScenario teardown.
# The historical Compose start is not a callable dispatch path.
shell=(ROOT/'android/live-qa/run-timer-local-qa.sh').read_text()
assert shell.count('phase startLocalDozeAlarm LongLocalDozeJourneyTest')==1
assert 'phase startLocalDozeAlarm NativeLiveJourneyTest' not in shell
fixture_branch='if [ "$scenario" = fixture-only ]; then\n    fixture_only_proved=1\n    exit 0\nfi'
assert shell.count(fixture_branch)==1
assert shell.index("phase guardLocalTransport LocalTimerFixtureTest") < shell.index("phase prepareLocalTimerFixture LocalTimerFixtureTest") < shell.index("phase verifyLocalOfflineTransport LocalTimerFixtureTest") < shell.index("assert b['actualLocalAuth'] is True and a['fieldsHash']==b['fieldsHash']") < shell.index(fixture_branch) < shell.index("phase startLocalDozeAlarm LongLocalDozeJourneyTest")
assert shell.index(fixture_branch)<shell.index("phase verifyTimerMultiSet NativeLiveJourneyTest")
assert 'python3 android/live-qa/validate-fixture-observation.py "$private/local-timer-fixture-observation.json" "$fixture_status"' in shell
assert shell.count('phase verifyTimerNormalProbe NativeNormalShadowJourneyTest')==1
assert shell.count('phase verifyTimerNormalProbe NativeRealTimerJourneyTest')==1
a=shell.index('phase verifyTimerMultiSet NativeLiveJourneyTest')
b=shell.index('phase verifyTimerNormalProbe NativeNormalShadowJourneyTest')
c=shell.index('phase verifyTimerNormalProbe NativeRealTimerJourneyTest')
assert a<b<c and shell.index('python3 android/live-qa/validate-local-timer-evidence.py layout "$evidence"',a)<b
assert b<shell.index('[[ "$shadow_exit" == 0 ]]',b)<shell.index('python3 android/live-qa/validate-shadow-normal.py "$evidence" "$private/native-local-normal-shadow.json"',b)<c
assert 'node android/live-qa/timer-local-peer.mjs "$private/account.json" absent "$prepared_id"' in shell
# The independent compact journey is mandatory in the same order, between the
# normal shadow provenance and the only assignment that can prove the job.
compact=['PYSHADOWPROVENANCE\n    # Independent 320dp/150% keyboard journey','adb shell wm size 320x640','adb shell pm revoke "$pkg" android.permission.POST_NOTIFICATIONS',
    'phase verifyMissingAlertNotice NativeCompactShadowJourneyTest','adb shell pm grant "$pkg" android.permission.POST_NOTIFICATIONS\n    adb shell am force-stop',
    'phase verifyCompactShadow NativeCompactShadowJourneyTest','read "$prepared_id" > "$evidence/local-compact-web-read.json"','PYCOMPACTPEER\n    adb shell am force-stop',
    'phase verifyCompactShadowCleanup NativeCompactShadowJourneyTest','absent "$prepared_id" > "$evidence/local-compact-web-absent.json"',
    'python3 android/live-qa/validate-compact-shadow.py "$evidence"\n    restore_display\n    shadow_proved=1\n    exit 0\n']
at=b
for step in compact:
    at=shell.index(step,at)+1
assert shell.count('shadow_proved=1')==1 and shell.count('validate-compact-shadow.py "$evidence"')==1 and at<c
# Order alone would accept a commented or softened step, so the whole reviewed
# block is also pinned: changing it means changing this value in the same diff.
end=shell.index('    shadow_proved=1\n    exit 0\nfi\n',b)+len('    shadow_proved=1\n    exit 0\nfi\n')
assert hashlib.sha256(shell[shell.index(compact[0]):end].encode()).hexdigest()=='d8771021dc9a83541e506799e9036da8500c6b815e054737c48d6dd55e61bccd'

count=0
# Keep all original legacy truth cases with the newly introduced selectors
# absent or explicitly false; ordinary PR/push scopes do not change.
for event,ref,repo,flags,local_omitted in product(('pull_request','push','workflow_dispatch'),
        (*LIVE_REFS,'refs/heads/main','refs/tags/candidate'),(REPO,'fork/gym'),product((False,True),repeat=3),(False,True)):
    flags=dict(zip(LIVE,flags));typed=dict(flags);raw=raw_flags(flags)
    if not local_omitted:
        typed.update({key:False for key in LOCAL_FLAGS});raw.update({key:'false' for key in LOCAL_FLAGS})
    ctx=context(event,ref,repo,typed=typed if event=='workflow_dispatch' else {},raw=raw if event=='workflow_dispatch' else {})
    verify(ctx);count+=1

# Every canonical combination, all exact/foreign caller/repository/ref shapes.
for ref,repo,workflow,bits in product((*LIVE_REFS,'refs/heads/main','refs/tags/candidate'),
        (REPO,'fork/gym'),(BROWSER,'.github/workflows/other.yml',CALLEE),product((False,True),repeat=len(ALL_FLAGS))):
    typed=dict(zip(ALL_FLAGS,bits));raw=raw_flags(typed)
    verify(context('workflow_dispatch',ref,repo,workflow,typed,raw));count+=1

# Retain the complete previous physical malformed-input cross-product,
# now with the other local selectors explicitly false. This is additive to
# the new six-flag matrix, not a reduction in prior negative coverage.
for ref,repo,workflow,flags,raw_variant in product((REF,'refs/heads/main','refs/tags/candidate',LIVE_REFS[1],LIVE_REFS[2]),
        (REPO,'fork/gym'),(BROWSER,'.github/workflows/other.yml',CALLEE),product((False,True),repeat=3),
        ('exact','missing-native','missing-firebase','missing-editor','wrong-native','wrong-firebase','wrong-editor','local-missing','local-false','local-malformed')):
    typed=dict(zip(LIVE,flags));typed.update({key:key==LOCAL for key in LOCAL_FLAGS});raw=raw_flags(typed)
    changes={'native':LIVE[0],'firebase':LIVE[1],'editor':LIVE[2],'local':LOCAL}
    if raw_variant.startswith('missing-'):del raw[changes[raw_variant.split('-')[1]]]
    elif raw_variant.startswith('wrong-'):raw[changes[raw_variant.split('-')[1]]]='invalid'
    elif raw_variant=='local-missing':del raw[LOCAL]
    elif raw_variant=='local-false':raw[LOCAL]='false'
    elif raw_variant=='local-malformed':raw[LOCAL]='invalid'
    verify(context('workflow_dispatch',ref,repo,workflow,typed,raw));count+=1

# Explicit selected local routes with missing/mismatched/malformed raw
# live/other-local flags, and mismatched typed flags. Only one exclusive
# rejection job runs even if multiple selectors were requested.
for selected,key,raw_value in product(LOCAL_FLAGS,ALL_FLAGS,(None,'','invalid','1','opposite')):
    typed={k:k==selected for k in ALL_FLAGS};raw=raw_flags(typed)
    if raw_value is None:del raw[key]
    elif raw_value=='opposite':raw[key]='false' if typed[key] else 'true'
    else:raw[key]=raw_value
    verify(context(typed=typed,raw=raw));count+=1
for selected,key in product(LOCAL_FLAGS,ALL_FLAGS):
    typed={k:k==selected for k in ALL_FLAGS};raw=raw_flags(typed)
    typed[key]=not typed[key]
    verify(context(typed=typed,raw=raw));count+=1

# Raw local requests with false/absent typed inputs never fall into any
# live service gate on their respective exact branches.
for ref,selected,raw_local,typed_local in product(LIVE_REFS,LOCAL_FLAGS,('true','invalid','1'),(False,None)):
    typed={key:True for key in LIVE};typed.update({key:False for key in LOCAL_FLAGS});raw=raw_flags(typed);raw[selected]=raw_local
    if typed_local is None:del typed[selected]
    verify(context(ref=ref,typed=typed,raw=raw));count+=1

# The shared long workflow has two independently required call inputs.
# A caller cannot silently choose the other mode, both, or neither.
for selected in LOCAL_FLAGS[2:4]:
    typed={key:key==selected for key in ALL_FLAGS};raw=raw_flags(typed);ctx=context(typed=typed,raw=raw)
    for alarm_opt,probe_opt in product((False,True),repeat=2):
        # Required typed inputs are schema-checked above; test every
        # platform-canonical pair (both true/false or wrong mode reject).
        call={'local_doze_alarm':alarm_opt,'local_doze_start_probe':probe_opt}
        assert condition(callees[2],{'github':ctx['github'],'inputs':call})==(alarm_opt == (selected==LOCAL_FLAGS[2]) and probe_opt == (selected==LOCAL_FLAGS[3]))
        count+=1

# Callee's original standalone paths: same PR135 future updates use the
# accessibility-page mode; exact explicit direct dispatch remains physical.
for event,repo,workflow,pr_num,head_repo,head,base,ref,opt in product(('pull_request','push','workflow_dispatch'),
        (REPO,'fork/gym'),(CALLEE,BROWSER,'.github/workflows/other.yml'),(135,134),
        (REPO,'fork/gym'),('codex/android-native-rest-flow','other'),('main','other'),(REF,'refs/pull/135/merge','refs/heads/main'),(False,True)):
    ctx=context(event,ref,repo,workflow,{'local_timer_qa':opt},{'local_timer_qa':'true' if opt else 'false'},pr_num,head_repo,head,base)
    expected_auto=event=='pull_request' and repo==REPO and workflow==CALLEE and pr_num==135 and head_repo==REPO and head=='codex/android-native-rest-flow' and base=='main'
    expected_manual=event=='workflow_dispatch' and repo==REPO and workflow==CALLEE and ref==REF and opt
    assert condition(callee,ctx)==(expected_auto or expected_manual)
    assert all(not condition(c,ctx) for c in callees[1:4])
    assert all(condition(c,ctx)==(expected_auto or expected_manual) for c in callees[4:6])
    assert not condition(callees[6],ctx)
    count+=1

# Required reusable-call Booleans must agree with the sole exact canonical
# outer selector. The workflow_call schema rejects omitted inputs.
for selected in (LOCAL,FIXTURE,SHADOW):
    raw=raw_flags({key:key==selected for key in ALL_FLAGS})
    ctx=context(raw=raw)
    for physical,fixture,shadow in product((False,True),repeat=3):
        inputs={'physical_timer_qa':physical,'fixture_only_qa':fixture,'shadow_normal_qa':shadow}
        allowed=(physical==(selected==LOCAL) and fixture==(selected==FIXTURE) and shadow==(selected==SHADOW))
        assert condition(callee,{'github':ctx['github'],'inputs':inputs})==allowed
        count+=1
print(f'Exclusive local physical/Doze/fixture/shadow/cold dispatch source guard matrix: {count} cases passed (not runtime or release acceptance)')
