#!/usr/bin/env python3
"""Pure source guard matrix for the local physical route, not a workflow run.

Read the actual folded if expressions and evaluate the small supported syntax.
The dispatch event supplies string flags, while typed dispatch/call inputs are
Booleans. Missing context properties are empty strings, as in Actions. The
matrix includes malformed/inconsistent flags to prove local requests cannot
open a live-service gate; it is not an emulator or GitHub runtime test.
"""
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
expr = {name: job_if(caller_text, name) for name in ('android-local-physical', 'reject-invalid-local-physical', 'browser', *JOBS)}
callee = job_if(callee_text, 'timer-local')


def decision(ctx):
    return {name: condition(test, ctx) for name, test in expr.items()}


def local_call(ctx, opt=True):
    # The reusable workflow reads call inputs, not the caller's typed inputs.
    return condition(callee, {'github': ctx['github'], 'inputs': {'physical_timer_qa': opt}})


def raw_flags(typed):
    return {k: 'true' if v else 'false' for k,v in typed.items()}


# Verify exact dispatch schema and privilege shape without another dependency.
assert re.search(r'^ {12}local_physical_timer_qa:\n {16}description: [^\n]+\n {16}type: boolean\n {16}required: false\n {16}default: false\n', caller_text,re.M)
assert re.search(r'^    workflow_call:\n        inputs:\n            physical_timer_qa:\n                description: [^\n]+\n                type: boolean\n                required: true\npermissions:\n    contents: read\njobs:',callee_text,re.M)
call_block=job_block(caller_text,'android-local-physical')
assert re.search(r'^        uses: \./\.github/workflows/android-local-timer-qa\.yml\n        with:\n            physical_timer_qa: true\n        permissions:\n            contents: read\n$', call_block,re.M)
assert 'secrets:' not in call_block and 'secrets.' not in call_block and 'secrets.' not in callee_text
assert 'persist-credentials: false' in callee_text
assert 'env -u GOOGLE_APPLICATION_CREDENTIALS -u FIREBASE_TOKEN -u FIREBASE_CONFIG -u CLOUDSDK_AUTH_CREDENTIAL_FILE_OVERRIDE' in callee_text
assert '--only auth,firestore' in callee_text and '--project demo-gym-sync --config firebase.timer-local.json' in callee_text
assert 'FIREBASE_AUTH_EMULATOR_HOST=127.0.0.1:9099 FIRESTORE_EMULATOR_HOST=127.0.0.1:8189 GCLOUD_PROJECT=demo-gym-sync ./android/live-qa/run-timer-local-qa.sh' in callee_text
assert callee_text.count("github.event_name == 'pull_request' && 'accessibility-page' || 'physical'") == 2
assert 'permissions: {}' in job_block(caller_text,'reject-invalid-local-physical') and 'exit 1' in job_block(caller_text,'reject-invalid-local-physical')

count=0
# Legacy PR/default/push/live or mixed old flags are unchanged, including
# previous optional flag absence. The old browser rule is spelled directly.
for event,ref,repo,flags,local_omitted in product(('pull_request','push','workflow_dispatch'),
        (*LIVE_REFS,'refs/heads/main','refs/tags/candidate'),(REPO,'fork/gym'),product((False,True),repeat=3),(False,True)):
    flags=dict(zip(LIVE,flags)); typed=dict(flags); raw=raw_flags(flags)
    if not local_omitted:
        typed[LOCAL]=False;raw[LOCAL]='false'
    ctx=context(event,ref,repo,typed=typed if event=='workflow_dispatch' else {},raw=raw if event=='workflow_dispatch' else {})
    d=decision(ctx); old_live=event=='workflow_dispatch'
    for i,job in enumerate(JOBS):assert d[job] == (old_live and flags[LIVE[i]] and ref==LIVE_REFS[i]), (event,ref,repo,typed,d)
    old_browser=not (old_live and flags[LIVE[0]] and ref==REF and not flags[LIVE[1]] and not flags[LIVE[2]])
    assert d['browser']==old_browser and not d['android-local-physical'] and not d['reject-invalid-local-physical']
    assert not local_call(ctx)
    count+=1

# Actual local opt-in route: only the original event, exact caller/repo/ref,
# matching typed+raw local true and all three explicitly false live flags.
for ref,repo,workflow,flags,raw_variant in product((REF,'refs/heads/main','refs/tags/candidate',LIVE_REFS[1],LIVE_REFS[2]),
        (REPO,'fork/gym'),(BROWSER,'.github/workflows/other.yml',CALLEE),product((False,True),repeat=3),
        ('exact','missing-native','missing-firebase','missing-editor','wrong-native','wrong-firebase','wrong-editor','local-missing','local-false','local-malformed')):
    flags=dict(zip(LIVE,flags));typed=dict(flags,local_physical_timer_qa=True);raw=raw_flags(typed)
    changes={'native':LIVE[0],'firebase':LIVE[1],'editor':LIVE[2],'local':LOCAL}
    if raw_variant.startswith('missing-'):del raw[changes[raw_variant.split('-')[1]]]
    elif raw_variant.startswith('wrong-'):raw[changes[raw_variant.split('-')[1]]]='invalid'
    elif raw_variant=='local-missing':del raw[LOCAL]
    elif raw_variant=='local-false':raw[LOCAL]='false'
    elif raw_variant=='local-malformed':raw[LOCAL]='invalid'
    ctx=context('workflow_dispatch',ref,repo,workflow,typed,raw)
    d=decision(ctx)
    possible=ref==REF and repo==REPO and workflow==BROWSER
    valid=possible and not any(flags.values()) and raw_variant=='exact'
    assert d['android-local-physical']==valid and d['reject-invalid-local-physical']!=valid
    assert not any(d[j] for j in JOBS) and d['browser']!=valid
    # The independently safe callee consumes raw original event plus explicit
    # call opt-in; typed caller flags do not appear in its inputs context.
    callee_valid=possible and raw.get(LOCAL)=='true' and all(raw.get(key)=='false' for key in LIVE)
    assert local_call(ctx)==callee_valid and not local_call(ctx,False)
    count+=1

# A missing/inconsistent typed local input with a raw local request must
# reject, not activate a legacy live flag. The real dispatch normalizes them.
for ref,raw_local,typed_local in product(LIVE_REFS,('true','invalid','1'),(False,None)):
    typed={key:True for key in LIVE};raw=raw_flags(typed);raw[LOCAL]=raw_local
    if typed_local is not None:typed[LOCAL]=typed_local
    d=decision(context(ref=ref,typed=typed,raw=raw))
    assert d['reject-invalid-local-physical'] and not d['android-local-physical'] and not any(d[j] for j in JOBS)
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
    count+=1

print(f'Physical local dispatch source guard matrix: {count} cases passed (not runtime or release acceptance)')
