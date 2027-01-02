#!/usr/bin/env python3
"""Local diagnostic preserves the installed timer predicates verbatim.
It is not the historical upgrade/live-service acceptance workflow."""
import sys
import json
from pathlib import Path

def verify_actual_anchor_trace(report,anchor):
    # In the local-only actual-window venue the formerly lost coroutine must
    # resume its frame and either consume the proven minimal positive scroll
    # once or explicitly do no movement if the real row already fits.
    trace=report['restAnchorTrace']
    events=trace['events']
    assert trace['omitted']==0 and trace['count']==len(events) and 0<len(events)<=32
    consumes=[i for i,x in enumerate(events) if x['point']=='EFFECT' and x['reason']=='CONSUMED_HINT']
    assert len(consumes)==1
    consume=events[consumes[0]]
    assert consume['samePinGeneration'] is True and consume['sameEffectGeneration'] is True and consume['pinHeight']>0
    segment=events[consumes[0]+1:]
    resumed=[i for i,x in enumerate(segment) if x['point']=='AFTER_FRAME' and x['reason']=='FRAME_RESUMED']
    assert len(resumed)==1
    assert not any(x['reason'] in ('FRAME_CANCELLED','SCROLL_CANCELLED','PIN_MEASUREMENT_CHANGED') for x in segment)
    after_frame=segment[resumed[0]+1:]
    corrections=[x for x in after_frame if x['point']=='CORRECTION']
    scrolls=[x for x in after_frame if x['point']=='SCROLL' and x['reason']=='SCROLL_CONSUMED']
    assert len(corrections)==1
    if anchor['minimalCorrectionPx']>0:
        assert corrections[0]['reason']=='OK' and len(scrolls)==1
        requested=corrections[0]['requestedPx'];consumed=scrolls[0]['consumedPx']
        assert requested>0 and consumed>0
        assert abs(requested-anchor['minimalCorrectionPx'])<=2
        assert abs(scrolls[0]['requestedPx']-requested)<=2
        assert abs(consumed-anchor['observedCorrectionPx'])<=2
    else:
        assert corrections[0]['reason']=='ALREADY_VISIBLE' and not scrolls

def verify_local_modal(report,mode,receipt_key,ime_key):
    """Closed, mode-specific success receipt from the single physical tap."""
    m=report[receipt_key]
    common={'mode','elapsedMs','stableMs','candidateChanges','rootBounds','labelRect','actionRect',
        'onePhysicalTap','sameFreshIdentity','exactInput','defaultBeforeVerified','sameTimelineBeforeTap','windowVerified',
        'separateNativeDialog','exactContentAndCancel','sameBoundNativeRootAndToken','imeClear','geometry'}
    extras={'inputExactlyTen','defaultBeforeTwelve'} if mode=='DEFAULT_SAVE' else set()
    assert set(m)==common|extras and m['mode']==mode
    assert type(m['elapsedMs']) is int and type(m['stableMs']) is int and type(m['candidateChanges']) is int
    assert 200<=m['stableMs']<=m['elapsedMs']<=5000 and m['candidateChanges']>=1
    flags=common-{'mode','elapsedMs','stableMs','candidateChanges','rootBounds','labelRect','actionRect','geometry'}
    assert all(m[k] is True for k in flags|extras)
    root,label,action=(m[k] for k in ('rootBounds','labelRect','actionRect'))
    assert all(type(r) is list and len(r)==4 and all(type(x) is int for x in r) and r[0]<r[2] and r[1]<r[3] for r in (root,label,action))
    assert root[0]<=action[0]<=label[0]<label[2]<=action[2]<=root[2]
    assert root[1]<=action[1]<=label[1]<label[3]<=action[3]<=root[3]
    g=m['geometry']
    required={'separateNativeDialog','uniqueComposeDialogProvider','rootContainedInNativeWindow','titleFieldButtonsContained','distinctControls',
        'higherWindowClear','dismissibleSiblingClear','active','focused','uniqueActiveFocusedApplicationWindow','applicationWindow',
        'containedInRoot','widthAtLeast48Dp','heightAtLeast48Dp'}
    assert set(g)==required|{'modalAncestor','density','actionWidthPx','actionHeightPx'}
    assert all(g[k] is True for k in required) and type(g['modalAncestor']) is bool
    assert type(g['density']) in (int,float) and 0<g['density']<=10
    assert type(g['actionWidthPx']) is int and type(g['actionHeightPx']) is int
    assert g['actionWidthPx']==action[2]-action[0] and g['actionHeightPx']==action[3]-action[1]
    assert g['actionWidthPx']/g['density']>=48 and g['actionHeightPx']/g['density']>=48
    ime=report[ime_key]
    assert ime['stage']=='verified' and type(ime['elapsedMs']) is int and 0<=ime['elapsedMs']<=5000
    assert all(ime[k] is True for k in ['postSameBoundRoot','postSameBoundToken','dialogRootNonActivity',
        'dialogRootAttached','dialogRootShown','dialogRootFocused','dialogInsetsAvailable',
        'sameDialogAndExactInput','bothImeAbsent','sameOwnedTimeline'])
    assert ime['dialogRootCount']==1 and ime['postImeWindow'] is False and ime['postDialogImeInsets'] is False
    if ime['mode']=='one-back-key':
        assert all(ime[k] is True for k in ('beforeImeWindow','beforeDialogImeInsets','keyAttempted','keyInjected'))
    else:
        assert ime['mode']=='already-clear'
        assert all(ime[k] is False for k in ('beforeImeWindow','beforeDialogImeInsets','keyAttempted')) and ime['keyInjected'] is None

def verify_integrated_default_input(report):
    # A separate integrated receipt must contain the EXACT focused input
    # core (same validator), plus actual integrated-only draft and dual IME.
    assert not any(key in report for key in ('focusedDefaultInput','focusedDefaultInputFailure','focusedDefaultPreTapFailure',
        'integratedDefaultInputFailure','integratedDefaultPreTapFailure'))
    m=report['integratedDefaultInput']
    flags={'integratedOnly','genuineDualImeBeforeSetText','genuineDualImeAtReadback','sameReadbackNativeRootAndToken'}
    assert type(m) is dict and set(m)==flags|{'mode','input','scope'} and m['mode']=='DEFAULT_SAVE'
    assert all(m[k] is True for k in flags)
    verify_keyboard_input(m['input'])
    scope=m['scope']
    scope_flags={'sameFrozenRawDraft','sameFrozenVmDraft','sameRawVmDraft','exactThirdLoad14Reps10','queueEmpty',
        'navigationUnchanged','rawOwnerDefaultTimelineAndVmScope'}
    assert type(scope) is dict and set(scope)==scope_flags and all(scope[k] is True for k in scope_flags)
    hand=report['integratedDefaultImeHandoff']
    hand_flags={'priorInputGenuineDualImeShown','sameInputRootAndTokenAtArm','sameInputRootAndTokenAfterHide','bothImeAbsent'}
    assert type(hand) is dict and set(hand)==hand_flags|{'oneBackAttempted','naturallyAlreadyClear'}
    assert all(hand[k] is True for k in hand_flags)
    assert type(hand['oneBackAttempted']) is bool and type(hand['naturallyAlreadyClear']) is bool
    assert hand['oneBackAttempted']!=hand['naturallyAlreadyClear']
    ime=report['defaultModalIme']
    assert hand['oneBackAttempted']==ime['keyAttempted']
    assert hand['naturallyAlreadyClear']==(ime['mode']=='already-clear')

def verify_integrated_override_input(report):
    # The same exact core is required, but the only permitted literal
    # readback claim is 45, not the DEFAULT_SAVE value 10. Project that
    # single reviewed field for the unchanged focused keyboard verifier.
    assert not any(key in report for key in ('focusedDefaultInput','focusedDefaultInputFailure','focusedDefaultPreTapFailure',
        'integratedOverrideInputFailure','integratedOverridePreTapFailure'))
    m=report['integratedOverrideInput']
    flags={'integratedOnly','genuineDualImeBeforeSetText','genuineDualImeAtReadback','sameReadbackNativeRootAndToken'}
    assert type(m) is dict and set(m)==flags|{'mode','input','scope'} and m['mode']=='OVERRIDE'
    assert all(m[k] is True for k in flags)
    core=m['input']
    assert type(core) is dict and 'exactTenReadback' not in core and core.get('exactFortyFiveReadback') is True
    projected=dict(core);projected['exactTenReadback']=projected.pop('exactFortyFiveReadback')
    verify_keyboard_input(projected)
    scope=m['scope']
    scope_flags={'sameFrozenRawDraft','sameFrozenVmDraft','sameRawVmDraft','exactThirdLoad14Reps10','queueEmpty',
        'navigationUnchanged','rawOwnerDefaultTimelineAndVmScope'}
    assert type(scope) is dict and set(scope)==scope_flags and all(scope[k] is True for k in scope_flags)
    hand=report['integratedOverrideImeHandoff']
    hand_flags={'priorInputGenuineDualImeShown','sameInputRootAndTokenAtArm','sameInputRootAndTokenAfterHide','bothImeAbsent'}
    assert type(hand) is dict and set(hand)==hand_flags|{'oneBackAttempted','naturallyAlreadyClear'}
    assert all(hand[k] is True for k in hand_flags)
    assert type(hand['oneBackAttempted']) is bool and type(hand['naturallyAlreadyClear']) is bool
    assert hand['oneBackAttempted']!=hand['naturallyAlreadyClear']
    ime=report['overrideModalIme']
    assert hand['oneBackAttempted']==ime['keyAttempted']
    assert hand['naturallyAlreadyClear']==(ime['mode']=='already-clear')

EXPIRY_TRANSITION_FLAGS=frozenset({'priorCompleteScheduledNoAlert','sameExactNewRawTimerBracket','sameExactNewVmTimer',
    'sameRawTimelineAfter','rawBeforeBracketClockOrder','ownAlertUntagged','sameBoot','scopeAndOwnerUnchanged','rawVmQueueEmpty','rawDatabaseVmMatch','oldActiveRestZero','onlyActiveRestChanged',
    'exactOwnRestDoneAlert','sourceCandidateBounds','oneRebase','lockedThroughLastCompleteScope'})
EXPIRY_TRANSITION_NUMBERS=frozenset({'setIndex','durationSeconds','differentFieldCount','observerLateMs','bracketLateMs','alertLateMs',
    'lowerMeasuredSeconds','upperMeasuredSeconds','candidateCount','matchingCandidateCount','measuredSeconds','subsequentLockedScopeChecks'})
EXPIRY_DIAGNOSTIC_FLAGS=frozenset({'diagnosticOnly','priorCompleteScheduledNoAlert','exactMode','sameExactNewRawTimerBracket',
    'sameExactNewVmTimer','sameRawTimelineAfter','rawBeforeBracketClockOrder','ownAlertUntagged','sameBoot','scopeAndOwnerUnchanged','rawVmQueueEmpty','rawDatabaseVmMatch','oldActiveRestZero',
    'activeRestChanged','onlyActiveRestChanged','exactOwnRestDoneAlert','sourceCandidateBounds','priorRebase','lockedScopeIntact'})
EXPIRY_DIAGNOSTIC_NUMBERS={'differentFieldCountCappedAt8':(0,8),'ownAlertCountCappedAt2':(0,2),
    'observerLateMs':(-1,5001),'bracketLateMs':(-1,5001),'candidateCount':(0,7),'matchingCandidateCount':(0,7)}


def verify_integrated_expiry_transition(report,mode):
    # Optional only on the two integrated modes; an absent receipt leaves
    # all original mandatory input/IME/confirm proofs unchanged. A present
    # receipt must be the one exact positive transition, not a diagnostic.
    assert mode in ('DEFAULT_SAVE','OVERRIDE')
    assert not any(prefix+'ExpiryDraftDiagnostic' in report for prefix in ('integratedDefault','integratedOverride'))
    prefix='integratedDefault' if mode=='DEFAULT_SAVE' else 'integratedOverride'
    other='integratedOverride' if mode=='DEFAULT_SAVE' else 'integratedDefault'
    assert other+'ExpiryDraftTransition' not in report or other+'Input' in report
    key=prefix+'ExpiryDraftTransition'
    if key not in report:return
    assert prefix+'Input' in report
    x=report[key]
    assert type(x) is dict and set(x)==EXPIRY_TRANSITION_FLAGS|EXPIRY_TRANSITION_NUMBERS|{'mode'} and x['mode']==mode
    assert all(x[k] is True for k in EXPIRY_TRANSITION_FLAGS)
    assert all(type(x[k]) is int for k in EXPIRY_TRANSITION_NUMBERS)
    set_index,duration=(1,12) if mode=='DEFAULT_SAVE' else (2,10)
    assert x['setIndex']==set_index and x['durationSeconds']==duration
    assert x['differentFieldCount']==1 and x['matchingCandidateCount']==1
    assert 0<=x['observerLateMs']<=x['bracketLateMs']<=5000 and 0<=x['alertLateMs']<=5000
    assert x['lowerMeasuredSeconds']==duration-1 and x['upperMeasuredSeconds']==duration+x['observerLateMs']//1000
    assert x['candidateCount']==x['upperMeasuredSeconds']-x['lowerMeasuredSeconds']+1 and 2<=x['candidateCount']<=7
    assert x['lowerMeasuredSeconds']<=x['measuredSeconds']<=x['upperMeasuredSeconds']
    assert 0<=x['subsequentLockedScopeChecks']<=255


def verify_integrated_expiry_diagnostic(x):
    # Redacted failure shape, never positive admission.
    assert type(x) is dict and set(x)==EXPIRY_DIAGNOSTIC_FLAGS|set(EXPIRY_DIAGNOSTIC_NUMBERS)|{'mode','alertLateMs'}
    assert x['mode'] in ('DEFAULT_SAVE','OVERRIDE') and x['diagnosticOnly'] is True
    assert all(type(x[k]) is bool for k in EXPIRY_DIAGNOSTIC_FLAGS)
    for k,(lo,hi) in EXPIRY_DIAGNOSTIC_NUMBERS.items():
        assert type(x[k]) is int and lo<=x[k]<=hi
    assert x['alertLateMs'] is None or type(x['alertLateMs']) is int and -1<=x['alertLateMs']<=5001
    assert x['matchingCandidateCount']<=x['candidateCount']


def verify_integrated_override_modal(report):
    assert 'overrideModalFailure' not in report
    verify_local_modal(report,'OVERRIDE','overrideModal','overrideModalIme')
    verify_integrated_override_input(report)
    verify_integrated_expiry_transition(report,'OVERRIDE')

def verify_integrated_default_native_diagnostic(m):
    # Failure diagnostic only; valid shape never implies modal admission.
    assert type(m) is dict and set(m)=={'diagnosticOnly','observations','states'} and m['diagnosticOnly'] is True
    assert type(m['observations']) is int and 0<=m['observations']<=2048
    states=m['states']
    assert type(states) is list and (not states)==(m['observations']==0) and len(states)<=min(8,m['observations'])
    flags={'rootPresent','tokenPresent','dialogRootOwned','dialogRootNonActivity','dialogRootAttached','dialogRootShown',
        'dialogRootFocused','dialogInsetsAvailable','rootReady','sameBoundView','sameBoundToken','sameBoundIdentity','originalGuardBlocked'}
    elapsed=-1
    for sample in states:
        assert type(sample) is dict and set(sample)==flags|{'dialogRootCount','dialogImeInsetsShown','elapsedMs'}
        assert all(type(sample[k]) is bool for k in flags)
        count=sample['dialogRootCount'];ime=sample['dialogImeInsetsShown']
        assert type(count) is int and 0<=count<=2048
        assert ime is None or type(ime) is bool
        assert sample['dialogInsetsAvailable']==(ime is not None)
        assert sample['rootPresent']==(count==1)
        if not sample['rootPresent']:
            assert not any(sample[k] for k in ('tokenPresent','dialogRootOwned','dialogRootNonActivity',
                'dialogRootAttached','dialogRootShown','dialogRootFocused','dialogInsetsAvailable','sameBoundView','sameBoundToken'))
        assert not sample['sameBoundView'] or sample['rootPresent']
        assert not sample['sameBoundToken'] or sample['tokenPresent']
        assert sample['sameBoundIdentity']==(sample['sameBoundView'] and sample['sameBoundToken'])
        ready=count==1 and all(sample[k] for k in ('rootPresent','tokenPresent','dialogRootOwned','dialogRootNonActivity',
            'dialogRootAttached','dialogRootShown','dialogRootFocused','dialogInsetsAvailable'))
        assert sample['rootReady']==ready
        assert sample['originalGuardBlocked']==(not ready or ime is not False or not sample['sameBoundIdentity'])
        assert type(sample['elapsedMs']) is int and elapsed<=sample['elapsedMs']<=2**31-1 and sample['elapsedMs']>=0
        elapsed=sample['elapsedMs']

def verify_integrated_default_modal(report):
    # This named local integrated path must prove the exact same native
    # clear-IME DEFAULT_SAVE tap as the independently focused path, not
    # borrow its receipt or the distinct override receipt. The original
    # post-confirm wait now requires both actual default publications.
    assert 'focusedModal' not in report and 'integratedDefaultModalFailure' not in report
    verify_local_modal(report,'DEFAULT_SAVE','integratedDefaultModal','defaultModalIme')
    verify_integrated_default_input(report)
    verify_integrated_expiry_transition(report,'DEFAULT_SAVE')
    post=report['defaultPostConfirm']
    assert type(post) is dict and set(post)=={'originalPredicatePassed','focusedRequiresDefaults','elapsedMs','samples',
        'integratedFinalSample','sameCompleteActualSampleAndOriginalPredicate'}
    assert all(post[k] is True for k in ('originalPredicatePassed','focusedRequiresDefaults','sameCompleteActualSampleAndOriginalPredicate'))
    assert type(post['elapsedMs']) is int and 0<=post['elapsedMs']<=5000
    assert type(post['samples']) is list and 1<=len(post['samples'])<=8
    sample=post['integratedFinalSample']
    assert sample==post['samples'][-1]
    true_flags={'activeRootPresent','activeRootIsApp','activeTreeAvailable','activeActionAbsent','owned','dbDefaultTen',
        'authOwnerMatches','authGenerationMatches','dbOwnerMatches','dbCaptureMatches','dbTimelineContinuous',
        'actualOwnedActiveActivityTree','actualModalContentAbsent','rawDraftStillSameSample','rawThirdLoadAndRepsExact','queueEmpty'}
    false_flags={'modalWindowPresent','boundModalTreeAvailable','modalConfirmPresent','modalTitlePresent','modalExactTenPresent','modalValidationErrorPresent'}
    assert type(sample) is dict and set(sample)==true_flags|false_flags|{'appRootCount','vm','elapsedMs'}
    assert all(sample[k] is True for k in true_flags) and all(sample[k] is False for k in false_flags)
    assert type(sample['appRootCount']) is int and sample['appRootCount']==1
    assert type(sample['elapsedMs']) is int and 0<=sample['elapsedMs']<=post['elapsedMs']
    vm=sample['vm']
    vm_true={'lifecycleResumed','activityFocused','screenSession','vmOwnerMatches','vmOwnerGenerationMatches','vmCaptureMatches',
        'vmDefaultTen','vmTimelineContinuous','vmExactCurrentRawUnsubmittedDraft'}
    vm_false={'vmBusy','vmMessagePresent'}
    assert type(vm) is dict and set(vm)==vm_true|vm_false
    assert all(vm[k] is True for k in vm_true) and all(vm[k] is False for k in vm_false)
    # Prior diagnostics are permitted to be genuinely unavailable while
    # native closure settles, but every sample has the exact typed schema,
    # one consistent clock and the actual final sample is the last one.
    previous=-1
    modal_flags={'modalConfirmPresent','modalTitlePresent','modalExactTenPresent','modalValidationErrorPresent'}
    availability={'activeTreeAvailable','boundModalTreeAvailable'}
    for x in post['samples']:
        assert type(x) is dict and set(x)==true_flags|false_flags|{'appRootCount','vm','elapsedMs'}
        assert all(type(x[k]) is bool for k in availability)
        assert all(x[k] is None or type(x[k]) is bool for k in (true_flags|false_flags)-availability)
        assert x['appRootCount'] is None or type(x['appRootCount']) is int and 0<=x['appRootCount']<=64
        assert (x['appRootCount'] is None)==(x['modalWindowPresent'] is None)
        assert (x['activeRootPresent'] is None)==(x['activeRootIsApp'] is None)
        if x['activeRootPresent'] is False:assert x['activeRootIsApp'] is False
        if not x['activeTreeAvailable']:assert x['activeActionAbsent'] is None
        if x['modalWindowPresent'] is False:
            assert x['boundModalTreeAvailable'] is False and all(x[k] is False for k in modal_flags)
        elif not x['boundModalTreeAvailable']:
            assert all(x[k] is None for k in modal_flags)
        else:assert x['modalWindowPresent'] is True
        assert x['vm'] is None or (type(x['vm']) is dict and set(x['vm'])==vm_true|vm_false and
            all(type(x['vm'][k]) is bool for k in vm_true|vm_false))
        assert type(x['elapsedMs']) is int and 0<=x['elapsedMs']<=post['elapsedMs'] and x['elapsedMs']>=previous
        previous=x['elapsedMs']

def verify_higher_region(m):
    assert set(m)=={'expectedBoundingOverlapCount','freshBoundingOverlapCount','coherentWindowSet','higherClear','candidates'}
    assert m['coherentWindowSet'] is True and m['higherClear'] is True
    n=m['expectedBoundingOverlapCount']
    assert type(n) is int and 0<=n<=8 and type(m['freshBoundingOverlapCount']) is int and m['freshBoundingOverlapCount']==n==len(m['candidates'])
    assert type(m['candidates']) is list
    diagnostic={'active','focused','rootProbeKnown','rootPresent','rootOwnPackage','relationsKnown',
        'parentIsOwn','parentIsBoundIme','childIsOwn','childIsBoundIme'}
    admitted={'freshIdentityAndBounds','regionAvailable','regionNonempty','regionBoundsAgree','admitted'}
    for c in m['candidates']:
        assert set(c)==diagnostic|admitted|{'windowType','layerAbove','ownWindowIdentity','boundImeIdentity','regionDisjoint','admission','handleProof'}
        assert type(c['windowType']) is int and type(c['layerAbove']) is int and c['layerAbove']>0
        assert all(type(c[k]) is bool for k in diagnostic)
        assert not c['rootOwnPackage'] or c['rootPresent']
        assert all(c[k] is True for k in admitted)
        assert c['ownWindowIdentity'] is False and c['boundImeIdentity'] is False
        if c['admission']=='region-disjoint':
            assert c['regionDisjoint'] is True and c['handleProof'] is None
        else:
            assert c['admission']=='owned-selection-handle' and c['regionDisjoint'] is False and n==1
            assert c['windowType']==1 and c['active'] is False and c['focused'] is False
            assert all(c[k] is True for k in ('rootProbeKnown','rootPresent','rootOwnPackage','relationsKnown','parentIsOwn'))
            assert all(c[k] is False for k in ('parentIsBoundIme','childIsOwn','childIsBoundIme'))
            h=c['handleProof']
            flags={'positiveNativePopup','sameParentToken','exactPinnedFlags','nativeAnchor','exactMarker',
                'noCompetingAccessibility','noCompetingSemantics','reciprocalParent','semanticOnlyNotTouchExemption'}
            assert type(h) is dict and set(h)==flags|{'markerCount'} and all(h[k] is True for k in flags)
            assert type(h['markerCount']) is int and h['markerCount']==1

def verify_reps_focus(m):
    flags={'boundRepsPath','exactRepsTen','enabledEditableReps','exactRepsLabel','actualRepsIntersection','noNestedRepsAction','freshActualReps'}
    assert type(m) is dict and set(m)==flags|{'focusedCandidateCount','exactRepsLabelCount','admitted'}
    assert m['admitted'] is True and type(m['focusedCandidateCount']) is int and type(m['exactRepsLabelCount']) is int
    assert m['focusedCandidateCount'] in (0,1) and m['exactRepsLabelCount']>=0
    if m['focusedCandidateCount']==1:
        assert m['exactRepsLabelCount']==1 and all(m[k] is True for k in flags)
    else:
        assert all(m[k] is False for k in flags)

def verify_passive_description_actions(m):
    flags={'basePassiveRole','exactDescriptionOnly','fakeDescriptionClass','leaf','selectionAdvertised',
        'nextTraversalAdvertised','previousTraversalAdvertised','uniqueActionIds','forbiddenSetText',
        'forbiddenClickOrLongClick','forbiddenClipboard','forbiddenDismiss','forbiddenScroll','admitted',
        'accessibilityFocusAdvertised','clearAccessibilityFocusAdvertised','actualAccessibilityFocused','inputFocusable','inputFocusActionAdvertised'}
    assert type(m) is dict and set(m)==flags|{'actionCount','reason','unexpectedActionCount'} and all(type(m[k]) is bool for k in flags)
    assert m['basePassiveRole'] and m['uniqueActionIds'] and m['admitted']
    assert all(m[k] is False for k in ('forbiddenSetText','forbiddenClickOrLongClick','forbiddenClipboard','forbiddenDismiss','forbiddenScroll'))
    assert type(m['actionCount']) is int and 0<=m['actionCount']<=64
    assert type(m['unexpectedActionCount']) is int and 0<=m['unexpectedActionCount']<=m['actionCount']
    if m['selectionAdvertised']:
        assert m['reason']=='source-audited-description-traversal' and m['actionCount']==4 and m['unexpectedActionCount']==0
        assert all(m[k] is True for k in ('exactDescriptionOnly','fakeDescriptionClass','leaf','nextTraversalAdvertised','previousTraversalAdvertised'))
        assert m['accessibilityFocusAdvertised']!=m['clearAccessibilityFocusAdvertised']
        assert m['clearAccessibilityFocusAdvertised']==m['actualAccessibilityFocused'] and m['accessibilityFocusAdvertised']!=m['actualAccessibilityFocused']
        assert m['inputFocusable'] is False and m['inputFocusActionAdvertised'] is False
    else:assert m['reason']=='no-selection-capability'

def verify_post_drag_readbacks(m):
    # Closed local-only receipt: no incoherent observation can count as
    # movement/stability, nor authorize the original physical field tap.
    rows=m['postDragReadbacks']
    assert type(rows) is list and len(rows)<=14
    if m['mode']=='already-interior':
        assert rows==[] and m['gestureSlot'] is None and m['preGestureLabelMode'] is None and m['preArmPassiveLabelActions'] is None
        assert all(m[k] is None for k in ('ordinaryExactSourceAgreed','fullFinalRetainedKeyAgreed','preArmedRetainedKeyAgreed'))
        return
    assert all(m[k] is True for k in ('ordinaryExactSourceAgreed','fullFinalRetainedKeyAgreed','preArmedRetainedKeyAgreed'))
    assert m['preGestureLabelMode'] in ('retained-direct','retained-passive')
    if m['preGestureLabelMode']=='retained-passive':verify_passive_description_actions(m['preArmPassiveLabelActions'])
    else:assert m['preArmPassiveLabelActions'] is None
    assert len(rows)>=3 and type(m['gestureSlot']) is int and 2<=m['gestureSlot']<=m['slotsUsed']-2
    flags={'scopeVerified','sameRootListWindow','freshNativeRoot','freshImeClear','freshWindowClear',
        'exactKnownRepsAndFocus','listBoundsSame','allNonGeometry','directional','allRetainedSourcesLocated','coherentCurrentTopology'}
    node_flags={'sameRetainedSource','refreshed','reciprocalOwnedAncestors','uniqueFreshEnumeration','sameCurrentPath','boundPayloadRole','exactCurrentPayloadRoleActionsFocus','exactSetTextMembership','exactCurrentChildCount','exactCurrentAccessibilityFocus','positiveOwnedIntersection','directional'}
    names=None;baseline={};last={};previous=None;stable_since=None;stable_target=None;stable_key=None
    previous_mode=m['preGestureLabelMode'];last_mode=previous_mode;label_epoch=0;last_epoch=0
    vp=m['listBounds'];initial=m['beforeTarget'];ending=m['afterTarget'];margin=m['marginPx']
    def rectangle(r):
        return type(r) is list and len(r)==4 and all(type(x) is int for x in r) and r[0]<r[2] and r[1]<r[3]
    def positive(r):
        return rectangle(r) and vp[0]<=r[0]<r[2]<=vp[2] and r[1]<vp[3] and r[3]>vp[1]
    def contain(inner,outer):
        return rectangle(inner) and rectangle(outer) and outer[0]<=inner[0]<inner[2]<=outer[2] and outer[1]<=inner[1]<inner[3]<=outer[3]
    def label_direction(old,good,r,parent):
        return all(positive(x) for x in (old,good,r,parent)) and old[0]==good[0]==r[0] and old[2]==good[2]==r[2] and old[1]<=good[1]<=r[1] and old[3]<=good[3]<=r[3] and old[3]-old[1]<=good[3]-good[1]<=r[3]-r[1] and contain(r,parent) and contain(r,vp)
    def directional(old,good,r):
        assert all(positive(x) for x in (old,good,r))
        return old[0]==good[0]==r[0] and old[2]==good[2]==r[2] and old[3]-old[1]==good[3]-good[1]==r[3]-r[1] and old[1]<=good[1]<=r[1] and r[3]<=vp[3]
    for index,row in enumerate(rows):
        assert type(row) is dict and set(row)==flags|{'slot','stage','elapsedMs','allBoundsEqual','classification','nodes','freshOwnedNodeCount','samePathsAsLastCoherent','currentRepsLabelMode','currentRepsLabelPositive','currentRepsLabelBounds','sameCurrentLabelSource','labelRepresentationChanged','sameLabelSourceAsLastCoherent','currentPassiveLabelActions'}
        assert all(row[k] is True for k in flags)
        assert type(row['freshOwnedNodeCount']) is int and 4<=row['freshOwnedNodeCount']<=2048 and type(row['samePathsAsLastCoherent']) is bool
        assert type(row['slot']) is int and 3<=row['slot']<=m['slotsUsed'] and type(row['elapsedMs']) is int and 0<=row['elapsedMs']<5000 and row['elapsedMs']<=m['elapsedMs']
        assert row['stage'] in ('sample','final')
        if previous is None:
            assert row['stage']=='sample' and row['slot']==m['gestureSlot']+1
        else:
            assert row['elapsedMs']>=previous['elapsedMs']
            if row['stage']=='final':
                assert row['slot']==previous['slot'] and previous['stage']=='sample' and previous['classification']=='coherent'
            else:
                assert row['slot']==previous['slot']+1 and row['elapsedMs']-previous['elapsedMs']>=300
        nodes=row['nodes'];assert type(nodes) is dict and set(nodes) in ({'root','list','load','reps'},{'root','list','load','reps','repsLabel'}) and row['freshOwnedNodeCount']>=len(nodes)
        if names is None:names=set(nodes)
        assert set(nodes)==names and ('repsLabel' in nodes)==(m['preGestureLabelMode']=='retained-passive')
        label_mode=row['currentRepsLabelMode'];label_bounds=row['currentRepsLabelBounds']
        assert row['currentRepsLabelPositive'] is True and label_mode in (
            ('retained-passive','same-parent-direct-now') if 'repsLabel' in nodes else ('retained-direct','same-parent-passive-now'))
        assert row['sameCurrentLabelSource'] is True and type(row['labelRepresentationChanged']) is bool and type(row['sameLabelSourceAsLastCoherent']) is bool
        def passive(mode):return mode in ('retained-passive','same-parent-passive-now')
        if passive(label_mode):verify_passive_description_actions(row['currentPassiveLabelActions'])
        else:assert row['currentPassiveLabelActions'] is None
        changed=passive(previous_mode)!=passive(label_mode)
        assert row['labelRepresentationChanged']==changed
        if changed:label_epoch+=1
        if label_mode!=last_mode:assert row['sameLabelSourceAsLastCoherent'] is False
        elif label_epoch==last_epoch:assert row['sameLabelSourceAsLastCoherent'] is True
        previous_mode=label_mode
        if label_mode=='retained-passive':assert label_bounds==nodes['repsLabel']['treeBounds']
        elif label_mode in ('retained-direct','same-parent-direct-now'):assert label_bounds==nodes['reps']['treeBounds']
        else:assert contain(label_bounds,nodes['reps']['treeBounds']) and contain(label_bounds,vp)
        equal=[]
        for kind,n in nodes.items():
            assert type(n) is dict and set(n)==node_flags|{'sameBounds','treeBounds','actualBounds','beforeBounds','lastCoherentBounds','pathChangedFromBefore'}
            assert all(n[k] is True for k in node_flags)
            t,a,b,g=(n[k] for k in ('treeBounds','actualBounds','beforeBounds','lastCoherentBounds'))
            assert all(rectangle(r) for r in (t,a,b,g)) and type(n['pathChangedFromBefore']) is bool
            if kind not in baseline:baseline[kind]=b
            assert b==baseline[kind] and g==last.get(kind,b)
            if kind=='root':
                assert t==a==b==g and contain(vp,t) and n['pathChangedFromBefore'] is False
            elif kind=='list':assert t==a==b==g==vp
            elif kind=='repsLabel':
                assert label_direction(b,g,t,nodes['reps']['treeBounds']) and label_direction(b,g,a,nodes['reps']['actualBounds'])
            else:
                assert directional(b,g,t) and directional(b,g,a)
                if kind=='load':assert b==initial
            assert type(n['sameBounds']) is bool and n['sameBounds']==(t==a)
            equal.append(t==a)
        coherent=all(equal)
        assert type(row['allBoundsEqual']) is bool and row['allBoundsEqual']==coherent
        assert row['classification']==('coherent' if coherent else 'geometry-only')
        t=nodes['load']['treeBounds']
        if not coherent:
            stable_since=None;stable_target=None;stable_key=None
        else:
            last={kind:n['treeBounds'] for kind,n in nodes.items()};last_mode=label_mode;last_epoch=label_epoch
            progressed=t[1]>initial[1] and t[1]>=vp[1]+margin and t[3]<=vp[3]-margin
            key={kind:n['treeBounds'] for kind,n in nodes.items()};key['currentRepsLabel']=[label_mode,label_bounds,row['currentPassiveLabelActions']]
            if not progressed or row['stage']=='final' and changed:
                stable_since=None;stable_target=None;stable_key=None
            elif stable_key!=key or not row['samePathsAsLastCoherent'] or not row['sameLabelSourceAsLastCoherent'] or changed:
                stable_since=row['elapsedMs'];stable_target=t;stable_key=key
            if row['stage']=='final' and not changed:
                assert progressed and previous is not None and previous['nodes']['load']['treeBounds']==t and row['samePathsAsLastCoherent'] and row['sameLabelSourceAsLastCoherent']
            if row['stage']=='final' and changed:assert index<len(rows)-1
        previous=row
    assert previous['stage']=='final' and previous['classification']=='coherent' and previous['slot']==m['slotsUsed']
    assert stable_target==ending and stable_since is not None and previous['elapsedMs']-stable_since>=200
    # Final receipt is allowed to include the fresh post-stability readback
    # overhead; stability cannot exceed total since first coherent sample.
    assert m['postStableMs']<=previous['elapsedMs']-stable_since+1

def verify_local_invalid_load_reveal(m,physical_count):
    import math
    flags={'keyScopeVerified','sameCurrentRootListField','bothImeClear','sameRawVmTimelineAndValues',
        'accessibilityActionsUnchanged','exactFullPhysicalTarget','wholeDraftAndQueueFrozen','noAlternateInputFocus'}
    ints={'elapsedMs','preStableMs','postStableMs','slotsUsed','physicalRevealCount','marginPx','touchSlopPx',
        'minimumTravelPx','maximumTravelPx','deficitPx','opposingSlackPx','travelPx','steps'}
    assert set(m)==flags|ints|{'mode','physicalAttempted','physicalInjected','listBounds','beforeTarget','afterTarget',
        'safeBounds','density','lane','gestureMs','preFocusProof','postFocusProof','passiveStartBounds','ownedUpControl','upControlBounds','actualTouchDelivery','postDragReadbacks','gestureSlot','ordinaryExactSourceAgreed','fullFinalRetainedKeyAgreed','preArmedRetainedKeyAgreed','preGestureLabelMode','preArmPassiveLabelActions'}
    assert all(m[k] is True for k in flags) and all(type(m[k]) is int for k in ints)
    verify_reps_focus(m['preFocusProof']);verify_reps_focus(m['postFocusProof'])
    assert 200<=m['preStableMs']<=m['elapsedMs']<=5000 and 200<=m['postStableMs']<=m['elapsedMs'] and 2<=m['slotsUsed']<=7
    assert type(physical_count) is int and m['physicalRevealCount']==physical_count
    viewport,before,after=(m[k] for k in ('listBounds','beforeTarget','afterTarget'))
    def rect(r):return type(r) is list and len(r)==4 and all(type(x) is int for x in r) and r[0]<r[2] and r[1]<r[3]
    assert all(rect(r) for r in (viewport,before,after))
    density=m['density'];assert type(density) in (int,float) and 0<density<=10
    assert m['marginPx']==math.ceil(4*density) and m['touchSlopPx']>0
    assert m['minimumTravelPx']==math.ceil(48*density) and m['maximumTravelPx']==math.floor(64*density)
    assert before[0]==after[0] and before[2]==after[2] and before[3]-before[1]==after[3]-after[1]
    assert (before[2]-before[0])/density>=48 and (before[3]-before[1])/density>=48
    assert viewport[0]<=before[0]<before[2]<=viewport[2] and viewport[1]<=after[1]<after[3]<=viewport[3]
    margin=m['marginPx'];slop=m['touchSlopPx'];travel=m['travelPx']
    assert m['opposingSlackPx']==viewport[3]-margin-before[3]
    if m['mode']=='one-top-drag':
        assert m['physicalAttempted'] is True and m['physicalInjected'] is True and physical_count==1 and m['slotsUsed']>=4
        assert before[1]<viewport[1]<before[3] and m['deficitPx']==viewport[1]+margin-before[1]>0
        assert after[1]>=viewport[1]+margin and after[3]<=viewport[3]-margin and after[1]>before[1] and after[3]>before[3]
        assert m['minimumTravelPx']<=travel<=m['maximumTravelPx'] and travel>m['deficitPx']+slop and travel<=m['opposingSlackPx']
        lane=m['lane'];safe=m['safeBounds']
        assert rect(safe) and viewport[0]<=safe[0]<safe[2]<=viewport[2] and viewport[1]<=safe[1]<safe[3]<=viewport[3]
        assert type(lane) is list and len(lane)==3 and all(type(x) is int for x in lane)
        x,upper,lower=lane;assert lower-upper==travel and safe[0]<=x-1<x+2<=safe[2] and safe[1]<=upper<lower+1<=safe[3]
        passive,end=m['passiveStartBounds'],m['upControlBounds']
        assert rect(passive) and rect(end) and m['ownedUpControl'] in ('ADD_SET','REMOVE_LAST')
        assert all(viewport[0]<=r[0]<r[2]<=viewport[2] and viewport[1]<=r[1]<r[3]<=viewport[3] for r in (passive,end))
        assert passive[0]<=x<passive[2] and passive[1]<=upper<passive[3]<=end[1]<=lower<end[3] and end[0]<=x<end[2]
        assert (end[2]-end[0])/density>=48 and (end[3]-end[1])/density>=48
        delivery=m['actualTouchDelivery']
        assert type(delivery) is dict and set(delivery)=={'callbackRestored','captureFailed','overflow','validActualDelivery','totalSampleCount','stationaryUnhandledMoveCount','events'}
        assert delivery['callbackRestored'] is True and delivery['validActualDelivery'] is True
        assert delivery['captureFailed'] is False and delivery['overflow'] is False
        e=delivery['events'];assert type(e) is list and 3<=len(e)<=128
        assert [v['action'] for v in e]==[0]+[2]*(len(e)-2)+[1]
        samples=[];moves=[];pointer_id=e[0]['pointerId'];down=e[0]['downFromArmMs']
        assert type(pointer_id) is int and pointer_id>=0 and type(down) is int and down>=0
        for v in e:
            assert set(v)=={'action','pointers','pointerId','downFromArmMs','current','historySize','history','originalHandled'}
            assert type(v['action']) is int and type(v['pointers']) is int and v['pointers']==1 and type(v['originalHandled']) is bool
            assert type(v['pointerId']) is int and v['pointerId']==pointer_id and type(v['downFromArmMs']) is int and v['downFromArmMs']==down
            assert type(v['history']) is list and type(v['historySize']) is int and 0<=v['historySize']==len(v['history'])<=128
            assert v['action']==2 or v['historySize']==0
            for point in v['history']+[v['current']]:
                assert type(point) is dict and set(point)=={'x','y','fromArmMs'}
                assert type(point['x']) in (int,float) and type(point['y']) in (int,float) and math.isfinite(point['x']) and math.isfinite(point['y'])
                assert point['x']==x and upper<=point['y']<=lower
                assert type(point['fromArmMs']) is int and down<=point['fromArmMs']<=m['elapsedMs']
                samples.append(point)
                if v['action']==2 and v['originalHandled']:moves.append(point)
        assert type(delivery['totalSampleCount']) is int and 3<=delivery['totalSampleCount']==len(samples)<=256
        assert samples[0]['y']==upper and samples[0]['fromArmMs']==down and samples[-1]['y']==lower
        assert all(b['y']>=a['y'] and b['fromArmMs']>=a['fromArmMs'] for a,b in zip(samples,samples[1:]))
        assert any(v['y']-samples[0]['y']>slop for v in moves)
        # Independently classify the sole source-consistent stationary false
        # MOVE. Keep all actual samples; an unhandled zero delta never
        # establishes motion or touch-slop progress.
        unhandled=[i for i,v in enumerate(e) if not v['originalHandled']]
        count=delivery['stationaryUnhandledMoveCount']
        assert type(count) is int and 0<=count==len(unhandled)<=1
        if unhandled:
            i=unhandled[0];assert 1<i<len(e)-2
            previous,duplicate,following=e[i-1:i+2]
            assert previous['action']==duplicate['action']==following['action']==2
            assert previous['originalHandled'] is True and following['originalHandled'] is True
            assert duplicate['historySize']==0 and duplicate['history']==[]
            p,d,f=previous['current'],duplicate['current'],following['current']
            assert p['x']==d['x']==f['x'] and p['y']==d['y']<f['y']
            preceding=e[i-2]
            assert preceding['action'] in (0,2) and preceding['originalHandled'] is True
            assert preceding['current']['y']<p['y'] # predecessor packet itself moved
            assert p['y']-samples[0]['y']>slop
            assert p['fromArmMs']<d['fromArmMs']<f['fromArmMs']

        assert m['steps']==32 and type(m['gestureMs']) is int and 0<m['gestureMs']<=5000
        assert m['preStableMs']+m['postStableMs']+m['gestureMs']<=m['elapsedMs']
    else:
        assert m['mode']=='already-interior' and m['physicalAttempted'] is False and m['physicalInjected'] is None and physical_count==0
        assert before==after and m['deficitPx']==0 and travel==0 and m['steps']==0
        assert all(m[k] is None for k in ('lane','safeBounds','gestureMs','passiveStartBounds','ownedUpControl','upControlBounds','actualTouchDelivery'))
    verify_post_drag_readbacks(m)

def verify_keyboard_input(m):
    flags={'onePhysicalFieldTap','oneActualSetText','sameNativeDialogAndToken','sameSemanticField',
        'exactFreshPreTapDialog','postFocusGeometryStable','allFinalNodePredicates','sameOwnedTimeline','exactTenReadback','sameSemanticNativeReadback','phaseAwareNonActionMarkers','positiveOwnedFieldIntersection','sameSelectionHandleOrNaturallyAbsentReadback'}
    assert set(m)==flags|{'elapsedMs','stableMs','readbackElapsedMs','preTapElapsedMs','higherWindowRegionBeforeSetText','higherWindowRegionReadback'}
    assert all(m[k] is True for k in flags)
    assert all(type(m[k]) is int for k in ('elapsedMs','stableMs','readbackElapsedMs','preTapElapsedMs'))
    assert 200<=m['stableMs']<=m['elapsedMs']<=5000 and 0<=m['readbackElapsedMs']<=5000 and 0<=m['preTapElapsedMs']<=5000
    verify_higher_region(m['higherWindowRegionBeforeSetText'])
    verify_higher_region(m['higherWindowRegionReadback'])
    before_handles=sum(c['admission']=='owned-selection-handle' for c in m['higherWindowRegionBeforeSetText']['candidates'])
    after_handles=sum(c['admission']=='owned-selection-handle' for c in m['higherWindowRegionReadback']['candidates'])
    assert after_handles<=before_handles

def verify_invalid_final_pre_action(m,success):
    flags={'sameRootSource','sameListSource','sameEditableSource','exactRootKey','exactListKey','exactFieldKey',
        'exactCurrentLabelSourceAndRole','sameActualInputFocus','sameNativeDecorToken','sameActivityWindow','sameNativeBounds',
        'actualImeWindowBound','actualImeWindowShown','actualImeInsetsShown','uniqueWindowMetadata','exactOwnWindowMetadata',
        'exactImeWindowMetadata','exactHigherWindowMetadata','allClauses'}
    fields={'labelMode','actualImeWindowCount','oldHigherCount','currentHigherCount','scope'}
    assert type(m) is dict and set(m)==flags|fields and all(type(m[k]) is bool for k in flags)
    assert m['labelMode'] in ('direct','passive') and type(m['actualImeWindowCount']) is int and m['actualImeWindowCount']==1
    assert all(type(m[k]) is int and 0<=m[k]<=8 for k in ('oldHigherCount','currentHigherCount'))
    scope_flags={'rawOwnerGeneration','rawDraftAllowed','rawDefaultTen','rawTimeline','wholeQueueUnchanged',
        'vmResumedSessionWindow','vmOwnerGeneration','vmDraftAllowed','vmDefaultTen','vmTimeline','navigationUnchanged'}
    assert type(m['scope']) is dict and set(m['scope'])==scope_flags|{'rawVmExactlyEdited'}
    assert all(m['scope'][k] is True for k in scope_flags) and m['scope']['rawVmExactlyEdited'] is False
    hard={'sameRootSource','sameListSource','sameEditableSource','exactCurrentLabelSourceAndRole','sameActualInputFocus','sameNativeDecorToken','sameActivityWindow',
        'actualImeWindowBound','actualImeWindowShown','actualImeInsetsShown','uniqueWindowMetadata'}
    assert all(m[k] is True for k in hard)
    assert m['allClauses'] is success and all(m[k] for k in flags-{'allClauses'})==success
    if m['exactHigherWindowMetadata']:assert m['oldHigherCount']==m['currentHigherCount']

def verify_invalid_pre_action_rearms(m):
    final=m['finalPreActionClauses'];verify_invalid_final_pre_action(final,True)
    assert final['labelMode']==m['armedLabelMode']
    assert final['oldHigherCount']==final['currentHigherCount']==m['higherBeforeSetText']['expectedBoundingOverlapCount']
    count=m['preActionRearmCount'];items=m['preActionRearms']
    assert type(count) is int and type(items) is list and 0<=count==len(items)<=3
    flags={'sameRetainedSourcesAndRoles','exactCurrentPositive','sameActualFocus','sameNativeAndIme','exactWholeScope',
        'sameObservedDirectCurrentKey','sameObservedWindowSet','knownHandleTransition','onlyAllowedWindowMetadata','failureExplained',
        'noSetTextAttempted','readOnlyRearmAllowed','stabilityReset','exactRearmKeyRequiredForRestabilization'}
    fields={'geometryChanged','labelGeometryChanged','handleChanged','priorHandlePresent','currentHandlePresent','priorNativeHandleAbsent','priorFinalClauses','elapsedMs'}
    previous=-1;previous_handle=None
    for item in items:
        assert type(item) is dict and set(item)==flags|fields and all(item[k] is True for k in flags)
        assert all(type(item[k]) is bool for k in ('geometryChanged','labelGeometryChanged','handleChanged','priorHandlePresent','currentHandlePresent'))
        assert item['geometryChanged'] or item['handleChanged']
        assert not item['labelGeometryChanged'] or item['geometryChanged']
        assert not item['currentHandlePresent'] or item['priorHandlePresent']
        if not item['priorHandlePresent']:assert not item['handleChanged']
        if item['priorHandlePresent'] and not item['currentHandlePresent']:
            assert item['handleChanged'] and item['priorNativeHandleAbsent'] is True
        else:assert item['priorNativeHandleAbsent'] is None
        if previous_handle is not None:assert item['priorHandlePresent']==previous_handle
        previous_handle=item['currentHandlePresent']
        old=item['priorFinalClauses'];verify_invalid_final_pre_action(old,False)
        assert old['labelMode']==final['labelMode']
        if item['priorHandlePresent']:assert old['oldHigherCount']==1
        if not all(old[k] for k in ('exactRootKey','exactListKey','exactFieldKey','sameNativeBounds','exactOwnWindowMetadata','exactImeWindowMetadata')):
            assert item['geometryChanged']
        if not old['exactHigherWindowMetadata']:assert item['geometryChanged'] or item['handleChanged']
        assert type(item['elapsedMs']) is int and 200<=item['elapsedMs']<m['elapsedMs'] and previous<item['elapsedMs']
        if previous>=0:assert item['elapsedMs']-previous>=200
        previous=item['elapsedMs']
    if items:
        assert 200<=m['stableMs']<=m['elapsedMs']-previous
        assert previous_handle==any(c['admission']=='owned-selection-handle' for c in m['higherBeforeSetText']['candidates'])

def verify_peripheral_recoveries(m):
    count=m['peripheralRefreshRecoveryCount'];items=m['peripheralRefreshRecoveries']
    assert type(count) is int and type(items) is list and 0<=count==len(items)<=3
    assert count+m['preActionRearmCount']<=3
    flags={'entireIncompleteEnumerationDiscarded','sameCriticalRetainedRootListLoad','currentCriticalChainsExcludeMissedSource',
        'sameExactLoadLabel','sameActualRepsTenAndLabel','sameActualFocus','sameNativeActivity','sameActualBoundIme',
        'sameActualHigherProof','exactWholeRawVmScope','finalNativeImeReproved','allowed','noSetTextAttempted','stabilityReset',
        'exactPreviouslyProvenKeyRequired'}
    node_flags={'ownedBefore','sameActualSource','ownedAfter','knownPriorSource','sameKnownPassiveLeafRole',
        'outsidePriorCriticalChains','freshParentReciprocalChild','currentParentNonAction','independentChildRefreshTrue','uniqueActualChildIndex','eligibleReadOnlyDiscard'}
    previous=-1
    for item in items:
        assert type(item) is dict and set(item)==flags|{'peripheralNode','elapsedMs'} and all(item[k] is True for k in flags)
        node=item['peripheralNode']
        assert type(node) is dict and set(node)==node_flags|{'depth','refreshReturned'}
        assert all(node[k] is True for k in node_flags) and node['refreshReturned'] is False and type(node['depth']) is int and 1<=node['depth']<=40
        assert type(item['elapsedMs']) is int and 200<=item['elapsedMs']<m['elapsedMs'] and item['elapsedMs']>previous
        previous=item['elapsedMs']
    # Both read-only recovery types share the original bounded count, clock
    # and re-stabilization interval; neither can borrow the other's time.
    times=sorted([x['elapsedMs'] for x in items]+[x['elapsedMs'] for x in m['preActionRearms']])
    assert all(b-a>=200 for a,b in zip(times,times[1:]))
    if times:assert 200<=m['stableMs']<=m['elapsedMs']-times[-1]

def verify_focused_cancel(m):
    root_flags={'oneOriginalCancelTap','sameExistingWait','sameFinalFreshCancelTarget','originalPreTapDeadlineMet','sameBoundNativePopupBeforeTap',
        'finalRawTimerNullBracket','finalFrozenRawVmDraftExact','finalHardScopeReproved'}
    assert type(m) is dict and set(m)==root_flags|{'elapsedMs','samples','final','observations'}
    assert all(m[k] is True for k in root_flags)
    assert type(m['elapsedMs']) is int and 0<=m['elapsedMs']<=5000 and type(m['samples']) is int and 1<=m['samples']<=128
    common={'sameOwnerGeneration','originalSessionUnchanged','routinesUnchanged','queueEmpty','rawDefaultTen','sameBoot',
        'rawRowsAndExpectedDraft','rawTimerExpectedOrNull','vmOwnerGeneration','vmRowsExact','vmExpectedDraft',
        'vmTimerExpectedOrNull','vmDefaultTen','sameNativeActivityRoot','knownOwnedPopupOrAbsent','knownOwnedFocusTransition',
        'actualImeClear','hardPredicates','expiryDraftConsistent','vmFinalCandidateConsistent','rawExpiryMonotonic','vmExpiryMonotonic'}
    terminal={'rawTimerNull','rawExactThirdMeasurement','vmTimerNull','vmDraftMatchesRaw','actualOwnFocused',
        'knownPopupAbsent','finalDraftFrozen','vmDraftMatchesFrozen'}
    bracket={'rawTimerBeforePersistedNull','rawTimerAfterPersistedNull','rawTimerBeforeNull','rawLocalBeforeNull','rawTimerAfterNull','rawLocalAfterNull'}
    publication={'rawDraftOriginal','rawDraftMatchesKnownExpiry','rawExpiryProvedNow','knownExactExpiryDraft',
        'vmDraftOriginal','vmDraftMatchesKnownExpiry','vmExactFinalMeasurement','expiryPreviouslyKnown',
        'rawTimerBeforeDueOrNull','rawLocalBeforeDueOrNull','rawTimerAfterDueOrNull','rawLocalAfterDueOrNull'}
    quantities={'knownExpirySeconds','rawMeasurementSeconds','vmMeasurementSeconds'}
    def check(sample):
        assert type(sample) is dict and set(sample)==common|terminal|bracket|publication|quantities|{'vmPublicationPhase','simultaneouslyVerified','elapsedMs'}
        assert all(sample[k] is True for k in common)
        assert all(type(sample[k]) is bool for k in terminal|bracket|publication|{'simultaneouslyVerified'})
        assert sample['rawTimerBeforePersistedNull']==(sample['rawTimerBeforeNull'] and sample['rawLocalBeforeNull'])
        assert sample['rawTimerAfterPersistedNull']==(sample['rawTimerAfterNull'] and sample['rawLocalAfterNull'])
        assert not sample['rawTimerBeforeNull'] or sample['rawLocalBeforeNull']
        assert not sample['rawTimerAfterNull'] or sample['rawLocalAfterNull']
        assert not sample['rawLocalBeforeNull'] or sample['rawTimerAfterPersistedNull']
        assert sample['rawTimerNull']==(sample['rawTimerBeforePersistedNull'] and sample['rawTimerAfterPersistedNull'])
        assert not sample['rawTimerNull'] or sample['rawExactThirdMeasurement']
        assert sample['finalDraftFrozen']==(sample['rawTimerNull'] and sample['rawExactThirdMeasurement'])
        assert sample['rawDraftOriginal'] or sample['rawDraftMatchesKnownExpiry'] or sample['rawExactThirdMeasurement']
        assert sample['rawTimerAfterNull'] or sample['rawDraftOriginal'] or sample['rawDraftMatchesKnownExpiry']
        assert not(sample['rawDraftOriginal'] and sample['rawDraftMatchesKnownExpiry'])
        assert not(sample['vmDraftOriginal'] and sample['vmDraftMatchesKnownExpiry'])
        assert not(sample['rawDraftMatchesKnownExpiry'] or sample['vmDraftMatchesKnownExpiry']) or sample['knownExactExpiryDraft']
        assert not sample['rawExpiryProvedNow'] or (not sample['rawDraftOriginal'] and sample['rawDraftMatchesKnownExpiry'] and
            not sample['rawTimerAfterNull'] and not sample['rawLocalAfterNull'] and sample['rawTimerAfterDueOrNull'] and
            sample['rawLocalAfterDueOrNull'])
        expiry,raw,vm=(sample[k] for k in ('knownExpirySeconds','rawMeasurementSeconds','vmMeasurementSeconds'))
        assert all(v is None or type(v) is int and v>=0 for v in (expiry,raw,vm))
        assert (expiry is not None)==sample['knownExactExpiryDraft']
        assert (raw is not None)==(sample['rawExactThirdMeasurement'] or sample['rawDraftMatchesKnownExpiry'])
        assert (vm is not None)==(sample['vmExactFinalMeasurement'] or sample['vmDraftMatchesKnownExpiry'])
        for whole in ('rawTimerBefore','rawLocalBefore','rawTimerAfter','rawLocalAfter'):
            assert not sample[whole+'Null'] or sample[whole+'DueOrNull']
        if expiry is not None:
            assert not sample['rawDraftOriginal'] and raw is not None and raw>=expiry
            assert sample['rawTimerAfterDueOrNull'] and sample['rawLocalAfterDueOrNull']
            if sample['expiryPreviouslyKnown']:
                assert sample['rawTimerBeforeDueOrNull'] and sample['rawLocalBeforeDueOrNull']
            assert sample['rawDraftMatchesKnownExpiry']==(raw==expiry)
            assert sample['vmDraftMatchesKnownExpiry']==(vm==expiry)
        if raw is not None and vm is not None:
            assert sample['vmDraftMatchesRaw']==(raw==vm)
        # Both sides' exact equality to either immutable known draft is
        # independently sufficient (and necessary for that pair).
        if sample['rawDraftOriginal'] or sample['vmDraftOriginal']:
            assert sample['vmDraftMatchesRaw']==(sample['rawDraftOriginal'] and sample['vmDraftOriginal'])
        if sample['rawDraftMatchesKnownExpiry'] or sample['vmDraftMatchesKnownExpiry']:
            assert sample['vmDraftMatchesRaw']==(sample['rawDraftMatchesKnownExpiry'] and sample['vmDraftMatchesKnownExpiry'])
        assert sample['vmDraftMatchesFrozen']==(sample['finalDraftFrozen'] and sample['vmDraftMatchesRaw'])
        assert not sample['vmDraftMatchesFrozen'] or sample['vmExactFinalMeasurement']
        phase=3 if sample['vmDraftMatchesFrozen'] else 0 if sample['vmDraftOriginal'] else 1 if sample['vmDraftMatchesKnownExpiry'] else (
            2 if not sample['finalDraftFrozen'] and sample['vmExactFinalMeasurement'] else -1)
        assert type(sample['vmPublicationPhase']) is int and 0<=phase<=3 and sample['vmPublicationPhase']==phase
        if expiry is not None and phase>=2:
            assert vm is not None and vm>=expiry
        assert sample['simultaneouslyVerified']==all(sample[k] for k in terminal)
        assert type(sample['elapsedMs']) is int and 0<=sample['elapsedMs']<=m['elapsedMs']
    observed=m['observations'];final=m['final']
    assert type(observed) is list and len(observed)==m['samples']
    check(final);assert final['simultaneouslyVerified'] is True
    expiry_known=None;final_candidate=None
    for x in observed:
        check(x)
        assert x['expiryPreviouslyKnown']==(expiry_known is not None)
        if x['rawExpiryProvedNow']:
            if expiry_known is None:expiry_known=x['knownExpirySeconds']
            else:assert expiry_known==x['knownExpirySeconds']
        assert x['knownExpirySeconds']==expiry_known
        if final_candidate is not None and x['finalDraftFrozen']:
            assert x['rawMeasurementSeconds']==final_candidate
        if x['vmPublicationPhase']>=2:
            if final_candidate is None:final_candidate=x['vmMeasurementSeconds']
            else:assert x['vmMeasurementSeconds']==final_candidate
    sequence=observed
    assert observed[-1]==final
    assert all(a['vmPublicationPhase']<=b['vmPublicationPhase'] for a,b in zip(sequence,sequence[1:]))
    assert all(b['elapsedMs']>=a['elapsedMs'] for a,b in zip(sequence,sequence[1:]))
    assert all(not a['rawTimerNull'] or b['rawTimerNull'] for a,b in zip(sequence,sequence[1:]))
    assert all(not a['rawLocalAfterNull'] or b['rawTimerNull'] for a,b in zip(sequence,sequence[1:]))
    assert all(not a['vmTimerNull'] or b['vmTimerNull'] for a,b in zip(sequence,sequence[1:]))
    assert all(not a['finalDraftFrozen'] or (b['finalDraftFrozen'] and a['rawDraftOriginal']==b['rawDraftOriginal'] and
        a['rawDraftMatchesKnownExpiry']==b['rawDraftMatchesKnownExpiry'] and a['rawMeasurementSeconds']==b['rawMeasurementSeconds'])
        for a,b in zip(sequence,sequence[1:]))
    assert not any(x['simultaneouslyVerified'] for x in sequence[:-1])

def verify_focus_viewport_discards(m,density):
    count=m['focusViewportDiscardCount'];items=m['focusViewportDiscards']
    assert type(count) is int and type(items) is list and 0<=count==len(items)<=3
    assert count+m['preActionRearmCount']+m['peripheralRefreshRecoveryCount']+m['focusRefreshRecoveryCount']<=3
    flags={'priorCompleteReadyKey','sameRetainedSources','completeReciprocalCurrentTree','sameResolvedList','exactCurrentRootBounds',
        'sameRootNongeometry','sameLoadNongeometry','sameListNongeometryExceptProvenCount','sameExactPriorLabelSourceRole',
        'fullGeometryInPriorDirectAndCurrentViews','sameActualFocusAndValue','sameNativeIme','sameKnownHandle',
        'allOtherPredicatesPositive','exactWholeRawVmScope','finalNativeImeReproved','positiveViewportChange','mismatchFullyExplained',
        'allowed','entireIncoherentObservationDiscarded','noSetTextAttempted','stabilityReset','nextCoherentKeyLocked','nextCoherentRootBoundsExact'}
    changed={'rootGeometryChanged','listGeometryChanged','fieldGeometryChanged','listChildCountChanged','oldDirectListExactlyPrior'}
    numbers={'priorListChildCount','directListChildCount','currentListChildCount','traversedListChildCount'}
    rects={'priorViewport','directViewport','currentViewport','priorRoot','directRoot','currentRoot','directField','currentField',
        'nextCoherentViewport','nextCoherentRoot','nextCoherentField'}
    previous=-1;previous_lock=None
    def valid(r):return type(r) is list and len(r)==4 and all(type(x) is int for x in r) and r[0]<r[2] and r[1]<r[3]
    def contained(inner,outer):return outer[0]<=inner[0]<inner[2]<=outer[2] and outer[1]<=inner[1]<inner[3]<=outer[3]
    def min48(r):return (r[2]-r[0])/density>=48 and (r[3]-r[1])/density>=48
    for x in items:
        assert type(x) is dict and set(x)==flags|changed|numbers|rects|{'priorReadyElapsedMs','elapsedMs','nextCoherentElapsedMs'}
        assert all(x[k] is True for k in flags) and all(type(x[k]) is bool for k in changed)
        assert all(type(x[k]) is int and 1<=x[k]<=2048 for k in numbers)
        assert x['currentListChildCount']==x['traversedListChildCount']
        assert x['listChildCountChanged']==(x['directListChildCount']!=x['currentListChildCount'])
        if x['oldDirectListExactlyPrior']:
            assert x['directViewport']==x['priorViewport'] and x['directListChildCount']==x['priorListChildCount']
        if x['listChildCountChanged']:assert x['oldDirectListExactlyPrior']
        assert any(x[k] for k in changed-{'oldDirectListExactlyPrior'})
        assert all(valid(x[k]) for k in rects)
        assert x['priorViewport']!=x['currentViewport']
        for kind in ('prior','direct','current','nextCoherent'):
            assert contained(x[kind+'Viewport'],x[kind+'Root'])
        for k in ('directField','currentField'):
            assert min48(x[k]) and all(contained(x[k],x[v]) for v in (
                'priorViewport','priorRoot','directViewport','directRoot','currentViewport','currentRoot'))
        assert min48(x['nextCoherentField']) and contained(x['nextCoherentField'],x['nextCoherentViewport'])
        assert x['rootGeometryChanged'] or x['directRoot']==x['currentRoot']
        assert x['listGeometryChanged'] or x['directViewport']==x['currentViewport']
        assert x['fieldGeometryChanged'] or x['directField']==x['currentField']
        assert all(type(x[k]) is int for k in ('priorReadyElapsedMs','elapsedMs','nextCoherentElapsedMs'))
        assert 0<=x['priorReadyElapsedMs']<x['elapsedMs']<x['nextCoherentElapsedMs']<m['elapsedMs']
        assert x['elapsedMs']>previous
        if previous_lock is not None:
            assert x['elapsedMs']<previous_lock and x['nextCoherentElapsedMs']==previous_lock
        previous=x['elapsedMs'];previous_lock=x['nextCoherentElapsedMs']
    if items:
        last=items[-1]
        assert 200<=m['stableMs']<=m['elapsedMs']-last['nextCoherentElapsedMs']
        rest=[x['elapsedMs'] for x in m['preActionRearms']]+[x['elapsedMs'] for x in m['peripheralRefreshRecoveries']]
        if rest:assert min(rest)-last['nextCoherentElapsedMs']>=200
        else:assert (last['nextCoherentRoot'],last['nextCoherentViewport'],last['nextCoherentField'])==(
            m['armedRootBounds'],m['armedListBounds'],m['armedBounds'])

def verify_focus_refresh_recoveries(m):
    count=m['focusRefreshRecoveryCount'];items=m['focusRefreshRecoveries']
    # Initial FOCUS locks the one exact prior/current proved key. No
    # second initial recovery or mixing with a pending viewport discard.
    assert type(count) is int and type(items) is list and 0<=count==len(items)<=1
    assert count+m['focusViewportDiscardCount']+m['preActionRearmCount']+m['peripheralRefreshRecoveryCount']<=3
    assert not(count and m['focusViewportDiscardCount'])
    flags={'entireIncompleteEnumerationDiscarded','sameCriticalRetainedRootListLoad','sameActualAppRoot',
        'allSixActualCriticalEndpointsExact','samePriorCurrentActualChainMembership','failedActualSourceAndParentReproved',
        'sameExactLoadLabel','sameActualRepsTenAndLabel','sameActualFocus','sameNativeActivity','sameActualBoundIme',
        'sameActualHigherProof','exactWholeRawVmScope','finalNativeImeReproved','allowed','noSetTextAttempted',
        'stabilityReset','exactPreviouslyProvenKeyRequired','nextCompleteActualTreeAgreed',
        'nextCompleteFailedSourceAndParentExact','nextCompleteEndpointSourcesAndChainsExact'}
    node_flags={'ownedBefore','sameActualSource','ownedAfter','knownPriorSource','actualSamePriorParent',
        'freshParentExactPriorRolePayloadGeometry','uniqueCurrentReciprocalIndex','independentChildRefreshTrue',
        'samePriorCurrentSourceRolePayloadGeometry','actualChildParentReciprocal','finalFreshParentExact','finalFreshSourceExact',
        'eligibleReadOnlyDiscard'}
    roles={'Editable','Clickable','ActionClick','Scrollable','Dismissable','Focused','LongClickable','InputFocusable'}
    role_fields={prefix+role for prefix in ('prior','current') for role in roles}
    number_fields={prefix+name for prefix in ('prior','current') for name in ('ChildCount','ActionCount')}
    endpoints={'root','list','load','loadLabel','reps','repsLabel'}
    for x in items:
        assert type(x) is dict and set(x)==flags|{'focusNode','priorReadyElapsedMs','currentActualEndpointChains','elapsedMs','nextCoherentElapsedMs'}
        assert all(x[k] is True for k in flags)
        node=x['focusNode']
        assert type(node) is dict and set(node)==node_flags|role_fields|number_fields|{
            'depth','refreshReturned','priorBroadCritical','priorActualProtectedChain','actualPriorEndpointChains'}
        assert all(node[k] is True for k in node_flags) and node['refreshReturned'] is False
        assert type(node['depth']) is int and 1<=node['depth']<=40
        assert all(type(node[k]) is bool for k in role_fields|{'priorBroadCritical','priorActualProtectedChain'})
        assert all(type(node[k]) is int and 0<=node[k]<=2048 for k in number_fields)
        assert all(node['prior'+r]==node['current'+r] for r in roles|{'ChildCount','ActionCount'})
        prior=node['actualPriorEndpointChains'];current=x['currentActualEndpointChains']
        assert type(prior) is dict and set(prior)==endpoints and all(type(v) is bool for v in prior.values())
        assert type(current) is dict and set(current)==endpoints and all(type(v) is bool for v in current.values()) and prior==current
        assert node['priorActualProtectedChain']==any(prior.values())
        assert prior['root'] is False # a successful reciprocal child proof has depth >=1
        assert not node['priorActualProtectedChain'] or node['priorBroadCritical']
        assert all(type(x[k]) is int for k in ('priorReadyElapsedMs','elapsedMs','nextCoherentElapsedMs'))
        assert 0<=x['priorReadyElapsedMs']<x['elapsedMs']<x['nextCoherentElapsedMs']<m['elapsedMs']
        assert 200<=m['stableMs']<=m['elapsedMs']-x['nextCoherentElapsedMs']
        rest=[y['elapsedMs'] for y in m['preActionRearms']]+[y['elapsedMs'] for y in m['peripheralRefreshRecoveries']]
        if rest:assert min(rest)-x['nextCoherentElapsedMs']>=200

def verify_focus_dismissal_discards(m):
    # This separate typed proof admits only an initial FOCUS whole-scan
    # discard followed by the exact complete inventory minus two sources.
    # Do not change the original rebound or viewport validators.
    count=m['focusDismissalDiscardCount'];items=m['focusDismissalDiscards']
    assert type(count) is int and type(items) is list and count==len(items)==1
    assert count+m['focusViewportDiscardCount']+m['focusRefreshRecoveryCount']+m['preActionRearmCount']+m['peripheralRefreshRecoveryCount']<=3
    assert not(count and (m['focusViewportDiscardCount'] or m['focusRefreshRecoveryCount']))
    flags={'knownOwnSameSourceRefreshFalse','priorDismissOnlyRole','oneKnownPassiveChild','outsideAllSixPriorChains',
        'sameActualRefreshedParent','soleExactChildCountDecrement','freshReciprocalOrderedSurvivorsExact','finalParentReprovedExact',
        'entireIncompleteEnumerationDiscarded','exactWholeRawVmScopeBeforeDiscard','noSetTextAttempted','stabilityReset',
        'exactPreviouslyProvenKeyRequired','nextCompleteActualTreeAgreed','allSubsequentCompletePreActionScansExcludedSources'}
    proof_flags={'completeFreshInventory','bothPriorSourcesPositivelyAbsent','allSurvivingSourcesParentLinksRolesPayloadGeometryExact',
        'freshParentAndSurvivorsReproved','allSixEndpointSourcesExact','allSixActualEndpointChainsExact','samePriorReadyKey',
        'originalReadyAndSiblingClear','freshNativeImeHigherFocusExact','exactWholeRawVmScopeAfter','allowed'}
    for x in items:
        assert type(x) is dict and set(x)==flags|{'priorChildCount','currentChildCount','priorReadyElapsedMs','elapsedMs','nextCoherentElapsedMs','completeProof'}
        assert all(x[k] is True for k in flags)
        assert all(type(x[k]) is int for k in ('priorChildCount','currentChildCount','priorReadyElapsedMs','elapsedMs','nextCoherentElapsedMs'))
        assert 1<=x['priorChildCount']<=256 and x['currentChildCount']==x['priorChildCount']-1
        proof=x['completeProof']
        assert type(proof) is dict and set(proof)==proof_flags|{'priorInventoryCount','currentInventoryCount'}
        assert all(proof[k] is True for k in proof_flags)
        assert type(proof['priorInventoryCount']) is int and type(proof['currentInventoryCount']) is int
        assert 3<=proof['priorInventoryCount']<=256 and proof['currentInventoryCount']==proof['priorInventoryCount']-2
        assert x['priorChildCount']<proof['priorInventoryCount'] and x['currentChildCount']<proof['currentInventoryCount']
        assert 0<=x['priorReadyElapsedMs']<x['elapsedMs']<x['nextCoherentElapsedMs']<m['elapsedMs']
        assert 200<=m['stableMs']<=m['elapsedMs']-x['nextCoherentElapsedMs']
        rest=[y['elapsedMs'] for y in m['preActionRearms']]+[y['elapsedMs'] for y in m['peripheralRefreshRecoveries']]
        if rest:assert min(rest)-x['nextCoherentElapsedMs']>=200

FINAL_VIEWPORT_FLAGS=frozenset({'pairedInitialInvalidPreActionOnly','exactOldDirectList','onlyDirectListKeyMismatched',
    'bottomOnlyViewportDelta','exactPriorCurrentRootNativeFieldLabel','exactAllSixEndpointChains','sameWindowMetadataAndHandle',
    'actualImeDisjointField','allowed','exactNewCopyKeyRequired','nextCompleteActualTreeAgreed','allSubsequentCompletePreActionScansLocked'})
FINAL_VIEWPORT_NUMBERS=frozenset({'priorTraversedListChildCount','currentInventoryListChildCount','priorInventoryCount',
    'currentInventoryCount','completeLockChecks'})
FINAL_VIEWPORT_DIAGNOSTIC_FLAGS=frozenset({'diagnosticOnly','eligiblePairedInitialPreAction','sameRetainedListSource','exactOldDirectList',
    'sameDirectCurrentListPath','directCurrentListKeyEqual','directCurrentRootKeyEqual','directCurrentFieldKeyEqual'})
FINAL_VIEWPORT_DIAGNOSTIC_OPTIONAL_FLAGS=frozenset({'bottomOnlyViewportDelta','exactAllSixEndpointChains',
    'exactPriorCurrentRootNativeFieldLabel','sameWindowMetadataAndHandle','actualImeDisjointField','lockedKeyAgreed','lockedChainsAgreed','lockedWindowImeAgreed'})


def verify_final_viewport_discard(m,density):
    # The same one proof only at FINAL after coherent FOCUS, or ARMED after
    # coherent FINAL; all original common FOCUS facts remain mandatory and no other recovery
    # can be mixed before or after this exact lock.
    assert type(m['finalViewportDiscardCount']) is int and m['finalViewportDiscardCount']==1
    assert all(m[k]==0 for k in ('focusViewportDiscardCount','focusRefreshRecoveryCount','preActionRearmCount','peripheralRefreshRecoveryCount'))
    assert 'focusDismissalDiscardCount' not in m and 'focusDismissalDiscards' not in m
    x=m['finalViewportDiscard']
    assert type(x) is dict and set(x)==FINAL_VIEWPORT_FLAGS|FINAL_VIEWPORT_NUMBERS|{'sharedViewportProof','actualImeBounds','discardAt','priorReadyStage'}
    assert type(x['discardAt']) is str and type(x['priorReadyStage']) is str
    assert (x['discardAt'],x['priorReadyStage']) in (('FINAL','FOCUS'),('ARMED','FINAL'))
    assert all(x[k] is True for k in FINAL_VIEWPORT_FLAGS)
    assert all(type(x[k]) is int for k in FINAL_VIEWPORT_NUMBERS)
    common=x['sharedViewportProof']
    # Project only the shared actual proof into its unchanged verifier.
    # This neither classifies FINAL as a FOCUS recovery nor relaxes it.
    projected={**m,'focusViewportDiscardCount':1,'focusViewportDiscards':[common]}
    verify_focus_viewport_discards(projected,density)
    assert common['oldDirectListExactlyPrior'] is True and common['listGeometryChanged'] is True
    assert common['rootGeometryChanged'] is False and common['fieldGeometryChanged'] is False
    old,direct,current=(common[k] for k in ('priorViewport','directViewport','currentViewport'))
    assert old==direct and old[:3]==current[:3] and old[3]!=current[3]
    assert common['priorRoot']==common['directRoot']==common['currentRoot']==common['nextCoherentRoot']==m['armedRootBounds']
    assert common['directField']==common['currentField']==common['nextCoherentField']==m['armedBounds']
    assert common['currentViewport']==common['nextCoherentViewport']==m['armedListBounds']
    assert common['priorListChildCount']==common['directListChildCount']==x['priorTraversedListChildCount']
    assert common['currentListChildCount']==common['traversedListChildCount']==x['currentInventoryListChildCount']
    assert 1<=x['priorTraversedListChildCount']<x['priorInventoryCount']<=256
    assert 1<=x['currentInventoryListChildCount']<x['currentInventoryCount']<=256
    assert 4<=x['completeLockChecks']<=256
    ime=x['actualImeBounds'];field=common['currentField']
    assert type(ime) is list and len(ime)==4 and all(type(v) is int for v in ime) and ime[0]<ime[2] and ime[1]<ime[3]
    assert field[2]<=ime[0] or field[0]>=ime[2] or field[3]<=ime[1] or field[1]>=ime[3]


def verify_final_viewport_diagnostic(x):
    # Failure-only shape; no source ids, text, or diagnostic can mint input.
    count_fields={'priorListCount','directListCount','currentListCount'}
    rect_fields={'priorViewport','directViewport','currentViewport'}
    assert type(x) is dict and set(x)==FINAL_VIEWPORT_DIAGNOSTIC_FLAGS|FINAL_VIEWPORT_DIAGNOSTIC_OPTIONAL_FLAGS|count_fields|rect_fields|{'discardAt','priorReadyStage'}
    assert type(x['discardAt']) is str and x['discardAt'] in ('FINAL','ARMED')
    assert x['priorReadyStage'] is None or type(x['priorReadyStage']) is str and x['priorReadyStage'] in ('FOCUS','FINAL','ARMED')
    if x['eligiblePairedInitialPreAction'] is True:
        assert (x['discardAt'],x['priorReadyStage']) in (('FINAL','FOCUS'),('ARMED','FINAL'))
    assert x['diagnosticOnly'] is True and all(type(x[k]) is bool for k in FINAL_VIEWPORT_DIAGNOSTIC_FLAGS)
    assert all(x[k] is None or type(x[k]) is bool for k in FINAL_VIEWPORT_DIAGNOSTIC_OPTIONAL_FLAGS)
    assert all(x[k] is None or type(x[k]) is int and 0<=x[k]<=2048 for k in count_fields)
    for k in rect_fields:
        r=x[k]
        assert (r is None and k=='priorViewport') or type(r) is list and len(r)==4 and all(type(v) is int for v in r)


PASSIVE_CORRECTION_PHYSICAL_FLAGS=frozenset({'exactUniqueImmediatePassiveLabel','wholeSameRectParent501',
    'actualRetainedParentAndLabelAcrossPreTap','actualNoOtherFocus','actualReciprocalLabelAfterFinalScope',
    'onePhysicalParentTap','noLabelAction'})
PASSIVE_CORRECTION_INPUT_FLAGS=frozenset({'seededFromExactRetainedPreTapPassiveLabel','existingActualSameParentLabelContinuity',
    'sameModeSourceRequired'})


def verify_correction_passive_physical(m,target):
    assert type(m) is dict and set(m)==PASSIVE_CORRECTION_PHYSICAL_FLAGS|{'mode','labelBounds','parentBounds','passiveActions'}
    assert m['mode']=='CORRECTION_501_TO_14' and all(m[k] is True for k in PASSIVE_CORRECTION_PHYSICAL_FLAGS)
    assert m['labelBounds']==m['parentBounds']==target
    actions=m['passiveActions']
    verify_passive_description_actions(actions)
    assert all(actions[k] is True for k in ('basePassiveRole','exactDescriptionOnly','fakeDescriptionClass','leaf','uniqueActionIds'))
    assert type(actions['unexpectedActionCount']) is int and actions['unexpectedActionCount']==0
    assert actions['inputFocusable'] is False and actions['inputFocusActionAdvertised'] is False


def verify_correction_passive_continuity(m,input_receipt):
    assert type(m) is dict and set(m)==PASSIVE_CORRECTION_INPUT_FLAGS|{'mode','firstObservedLabelMode','armedLabelMode','readbackLabelMode'}
    assert m['mode']=='CORRECTION_501_TO_14' and all(m[k] is True for k in PASSIVE_CORRECTION_INPUT_FLAGS)
    assert m['firstObservedLabelMode'] in ('direct','passive')
    assert m['armedLabelMode']==input_receipt['armedLabelMode'] and m['readbackLabelMode']==input_receipt['readbackLabelMode']


READBACK_NULL_CHILD_FLAGS=frozenset({'priorCompleteReadyKeyExact','sameActualRefreshedChildAndParent',
    'priorReciprocalRelationExact','sameBoundNativeDualImeAndEditedScope','nullSlotIdentityNotInferred',
    'entirePartialReadDiscarded','oneDiscardOnly','noAdditionalInputOrNavigation',
    'completeEqualReadbackPair','finalExactEditedScope'})

def verify_readback_null_child(m,readback_elapsed):
    numbers={'priorInventoryCount','ascendedDepth','parentChildCount','priorChildIndex','missingChildIndex',
        'discardElapsedMs','completedPairElapsedMs'}
    assert type(m) is dict and set(m)==READBACK_NULL_CHILD_FLAGS|numbers|{'mode','discardAt','retainedTarget'}
    assert all(m[k] is True for k in READBACK_NULL_CHILD_FLAGS) and all(type(m[k]) is int for k in numbers)
    assert m['mode']=='INITIAL_INVALID_501' and m['discardAt'] in ('READBACK','FRESH_READBACK') and m['retainedTarget'] in ('list','load')
    assert 2<=m['priorInventoryCount']<=256 and 0<=m['ascendedDepth']<40 and 1<=m['parentChildCount']<=2048
    assert 0<=m['priorChildIndex']<m['parentChildCount'] and 0<=m['missingChildIndex']<m['parentChildCount']
    assert 0<=m['discardElapsedMs']<m['completedPairElapsedMs']==readback_elapsed<=5000

READBACK_PASSIVE_FLAGS=frozenset({'priorCompletePassiveLeafOutsideAllSixChains','samePriorParentPathIndexCount','priorCompleteReadyKeyExact',
    'sameBoundNativeDualImeAndEditedScope','entirePartialReadDiscarded','oneDiscardOnly','noAdditionalInputOrNavigation',
    'completeReadbackSamePassiveSourceParentAndChains','completeFreshReadbackSamePassiveSourceParentAndChains',
    'completeEqualReadbackPair','finalExactEditedScope'})
READBACK_PASSIVE_PROVIDER_FLAGS=frozenset({'ownedBefore','sameActualSource','ownedAfter','knownPriorSource','sameKnownPassiveLeafRole',
    'outsidePriorCriticalChains','freshParentReciprocalChild','currentParentNonAction','independentChildRefreshTrue',
    'uniqueActualChildIndex','eligibleReadOnlyDiscard','priorSixChainProof'})

def verify_readback_passive(m,readback_elapsed):
    numbers={'priorInventoryCount','parentChildCount','childIndex','depth','discardElapsedMs','completedPairElapsedMs'}
    assert type(m) is dict and set(m)==READBACK_PASSIVE_FLAGS|numbers|{'mode','discardAt','providerProof'}
    assert all(m[k] is True for k in READBACK_PASSIVE_FLAGS) and all(type(m[k]) is int for k in numbers)
    assert m['mode']=='INITIAL_INVALID_501_POST_ACTION' and m['discardAt'] in ('READBACK','FRESH_READBACK')
    assert 2<=m['priorInventoryCount']<=256 and 1<=m['parentChildCount']<=2048 and 0<=m['childIndex']<m['parentChildCount']
    assert 1<=m['depth']<=40 and 0<=m['discardElapsedMs']<m['completedPairElapsedMs']==readback_elapsed<=5000
    p=m['providerProof'];assert type(p) is dict and set(p)==READBACK_PASSIVE_PROVIDER_FLAGS|{'depth','refreshReturned','mode','readbackCategory'}
    assert all(p[k] is True for k in READBACK_PASSIVE_PROVIDER_FLAGS) and p['refreshReturned'] is False
    assert p['mode']==m['mode'] and p['readbackCategory']=='EXACT_PASSIVE_REBOUND' and type(p['depth']) is int and p['depth']==m['depth']

CORRECTION_STALE_READBACK_PROOF=frozenset({'exactCorrectionPostActionStage','priorArmedKeyRetained','oneDiscardBudgetUnused',
    'oldDirectExactlyArmed','currentExactlyArmedTextEdited','directTextOnlyEqualsCurrent','originalMismatchNotReady',
    'sameActualRetainedSources','exactRootListContext','exactDirectGeometry','exactCurrentEditableValueFocus','uniqueActualLabelContinuity',
    'noNestedActions','ownedFullGeometry','siblingHigherClear','uniqueOwnedWindow','sameBoundNativeDualIme','sameHandleOrAbsent',
    'wholeRawVmEditedScope','withinOriginalReadbackBudget'})
CORRECTION_STALE_READBACK_FLAGS=frozenset({'entireIncoherentObservationDiscarded','oneDiscardOnly','noAdditionalInputOrNavigation',
    'completeEqualReadbackPair','finalExactEditedScope'})

def verify_correction_stale_readback(m,readback_elapsed):
    assert type(m) is dict and set(m)==CORRECTION_STALE_READBACK_FLAGS|{'mode','discardAt','priorReadyStage','proof',
        'discardElapsedMs','completedPairElapsedMs'}
    assert m['mode']=='CORRECTION_501_TO_14_POST_ACTION' and m['discardAt'] in ('READBACK','FRESH_READBACK') and m['priorReadyStage']=='ARMED'
    assert all(m[k] is True for k in CORRECTION_STALE_READBACK_FLAGS)
    p=m['proof'];assert type(p) is dict and set(p)==CORRECTION_STALE_READBACK_PROOF
    assert all(p[k] is True for k in CORRECTION_STALE_READBACK_PROOF)
    assert all(type(m[k]) is int for k in ('discardElapsedMs','completedPairElapsedMs'))
    assert 0<=m['discardElapsedMs']<m['completedPairElapsedMs']==readback_elapsed<=5000

def verify_local_invalid_load_input(m,reveal,correction=False):
    # Separate direct semantic proof of the one already physically
    # tapped invalid value, not a shortcut for any other field.
    flags={'onePhysicalFieldTap','oneActualSetText','sameNativeActivityRootTokenWindow','sameRetainedEditableSource',
        'freshReciprocalCurrentPath','uniqueActualFocusAndLabel','ownedFullCurrentPhysicalGeometry',
        'sameRawVmDraftTimelineQueueBefore','exactExpectedRawVmEditOnlyAfter','imeBothShownBeforeAndReadback',
        'sameHandleOrAbsentReadback','noAdditionalNavigation','wholeFinalKeyRefreshedAfterHigher','physicalFullFieldHigherClear','physicalDeadlineMet','finalScopeReprovedBeforeSetText'}
    flags.add('exact14SourceReadback' if correction else 'exact501SourceReadback')
    fields={'currentPathChangedFromPhysicalTap','currentRectChangedFromPhysicalTap','stableMs','elapsedMs','readbackElapsedMs','physicalTapElapsedMs',
        'physicalTapBounds','armedBounds','armedListBounds','armedRootBounds','readbackBounds','readbackListBounds','readbackRootBounds',
        'armedLabelMode','readbackLabelMode','armedPassiveLabelActions','readbackPassiveLabelActions',
        'higherBeforeSetText','higherReadback','finalPreActionClauses','preActionRearmCount','preActionRearms','peripheralRefreshRecoveryCount','peripheralRefreshRecoveries'}
    if not correction:fields|={'focusViewportDiscardCount','focusViewportDiscards','focusRefreshRecoveryCount','focusRefreshRecoveries'}
    dismissal_fields={'focusDismissalDiscardCount','focusDismissalDiscards'}
    # Old exact outer receipt remains readable and unchanged when this new
    # separate proof is unused. Partial/zero-count new extensions reject.
    dismissal_used=not correction and bool(dismissal_fields & set(m))
    if dismissal_used:fields|=dismissal_fields
    final_viewport_fields={'finalViewportDiscardCount','finalViewportDiscard'}
    final_viewport_used=not correction and bool(final_viewport_fields & set(m))
    if final_viewport_used:fields|=final_viewport_fields
    passive_correction_used=correction and 'correctionPassiveLabelContinuity' in m
    if passive_correction_used:fields.add('correctionPassiveLabelContinuity')
    readback_discard_used=not correction and 'readbackNullChildDiscard' in m
    if readback_discard_used:fields.add('readbackNullChildDiscard')
    readback_passive_used=not correction and 'readbackPassiveDiscard' in m
    if readback_passive_used:fields.add('readbackPassiveDiscard')
    correction_stale_used=correction and 'correctionStaleReadbackDiscard' in m
    if correction_stale_used:fields.add('correctionStaleReadbackDiscard')
    assert not (readback_discard_used and readback_passive_used)
    assert sum((readback_discard_used,readback_passive_used,correction_stale_used))<=1
    assert type(m) is dict and set(m)==flags|fields and all(m[k] is True for k in flags)
    assert type(m['currentPathChangedFromPhysicalTap']) is bool and type(m['currentRectChangedFromPhysicalTap']) is bool
    assert all(type(m[k]) is int for k in ('stableMs','elapsedMs','readbackElapsedMs'))
    assert 200<=m['stableMs']<=m['elapsedMs']<=5000 and 0<=m['readbackElapsedMs']<=5000
    assert type(m['physicalTapElapsedMs']) is int and 0<=m['physicalTapElapsedMs']<=5000
    density=reveal['density']
    def positive(r):return type(r) is list and len(r)==4 and all(type(x) is int for x in r) and r[0]<r[2] and r[1]<r[3]
    def contain(inner,outer):return positive(inner) and positive(outer) and outer[0]<=inner[0]<inner[2]<=outer[2] and outer[1]<=inner[1]<inner[3]<=outer[3]
    assert m['physicalTapBounds']==reveal['afterTarget'] and positive(m['physicalTapBounds'])
    for phase in ('armed','readback'):
        field=m[phase+'Bounds'];viewport=m[phase+'ListBounds'];root=m[phase+'RootBounds']
        assert contain(field,viewport) and contain(viewport,root)
        assert (field[2]-field[0])/density>=48 and (field[3]-field[1])/density>=48
        mode=m[phase+'LabelMode'];proof=m[phase+'PassiveLabelActions']
        assert mode in ('direct','passive')
        if mode=='passive':verify_passive_description_actions(proof)
        else:assert proof is None
    assert m['currentRectChangedFromPhysicalTap']==(m['readbackBounds']!=m['physicalTapBounds'])
    if passive_correction_used:verify_correction_passive_continuity(m['correctionPassiveLabelContinuity'],m)
    if readback_discard_used:verify_readback_null_child(m['readbackNullChildDiscard'],m['readbackElapsedMs'])
    if readback_passive_used:verify_readback_passive(m['readbackPassiveDiscard'],m['readbackElapsedMs'])
    if correction_stale_used:verify_correction_stale_readback(m['correctionStaleReadbackDiscard'],m['readbackElapsedMs'])
    verify_higher_region(m['higherBeforeSetText']);verify_higher_region(m['higherReadback'])
    before=sum(c['admission']=='owned-selection-handle' for c in m['higherBeforeSetText']['candidates'])
    after=sum(c['admission']=='owned-selection-handle' for c in m['higherReadback']['candidates'])
    assert after<=before
    verify_invalid_pre_action_rearms(m)
    verify_peripheral_recoveries(m)
    if not correction:
        verify_focus_viewport_discards(m,density)
        verify_focus_refresh_recoveries(m)
        if dismissal_used:verify_focus_dismissal_discards(m)
        if final_viewport_used:verify_final_viewport_discard(m,density)

def verify_local_invalid_load_back(m,input_receipt,reveal,ime,correction=False):
    flags={'sameRetainedSourceBeforeAndAfter','currentReciprocalOwnedPaths',
        'sameNativeActivityAnd45Timeline','inputFocusRequiredWhenShown','noAlternateInputFocusAfter','exactCurrentLabelSource',
        'strictClearAfterNoHigherException','sameAcceptedReadbackHandleOrAbsentBefore','oneBackMaximum',
        'afterImeClear','clearAfterHigherWindowAbsent','wholeFinalKeyRefreshedAfterHigher','finalScopeAndNativeImeWindowsReproved'}
    fields={'beforeImeShown','beforeFocusPresent','afterFocusPresent','keyAttempted','keyInjected','elapsedMs',
        'beforeBounds','beforeListBounds','beforeRootBounds','afterBounds','afterListBounds','afterRootBounds',
        'beforePathChangedFromTap','afterPathChangedFromTap','higherBeforeBack'}
    flags.add('exact14AndWholeRawVmDraftQueue' if correction else 'exact501AndWholeRawVmDraftQueue')
    if correction:
        flags|={'noKeyRequiresActualNoFocus','actualBothImeClearFinal'}
        fields|={'stableClearMs','stableClearObservations'}
    assert type(m) is dict and set(m)==flags|fields and all(m[k] is True for k in flags)
    assert all(type(m[k]) is bool for k in ('beforeImeShown','beforeFocusPresent','afterFocusPresent','keyAttempted',
        'beforePathChangedFromTap','afterPathChangedFromTap'))
    assert type(m['elapsedMs']) is int and 0<=m['elapsedMs']<=5000 and m['elapsedMs']==ime['elapsedMs']
    def positive(r):return type(r) is list and len(r)==4 and all(type(x) is int for x in r) and r[0]<r[2] and r[1]<r[3]
    def contain(inner,outer):return positive(inner) and positive(outer) and outer[0]<=inner[0]<inner[2]<=outer[2] and outer[1]<=inner[1]<inner[3]<=outer[3]
    for phase in ('before','after'):
        target=m[phase+'Bounds'];viewport=m[phase+'ListBounds'];root=m[phase+'RootBounds']
        assert contain(target,viewport) and contain(viewport,root)
        assert (target[2]-target[0])/reveal['density']>=48 and (target[3]-target[1])/reveal['density']>=48
    assert m['keyAttempted']==m['beforeImeShown'] and ime['keyAttempted']==m['keyAttempted'] and ime['keyInjected']==m['keyInjected']
    assert ime['beforeImeWindow']==ime['beforeImeInsets']==m['beforeImeShown']
    if m['beforeImeShown']:
        assert m['beforeFocusPresent'] is True and m['keyInjected'] is True and ime['mode']=='one-back-key'
        verify_higher_region(m['higherBeforeBack'])
        prior=sum(c['admission']=='owned-selection-handle' for c in input_receipt['higherReadback']['candidates'])
        current=sum(c['admission']=='owned-selection-handle' for c in m['higherBeforeBack']['candidates'])
        assert current<=prior
    else:
        assert m['keyInjected'] is None and ime['mode']=='already-clear' and m['higherBeforeBack'] is None
    if correction:
        assert type(m['stableClearMs']) is int and 500<=m['stableClearMs']<=m['elapsedMs']<=5000
        assert type(m['stableClearObservations']) is int and 2<=m['stableClearObservations']<=128
        if not m['keyAttempted']:
            assert m['beforeFocusPresent'] is False and m['afterFocusPresent'] is False

def verify_local_load_correction(report,field):
    # A distinct correction, never interchangeable with the previous
    # invalid tap/source. Require the prior actual refusal and the fresh
    # current owned physical target, then all original semantic receipts.
    refusal=report['localInvalidRefusal']
    refusal_flags={'actualRefusalAndErrorDismissed','priorPhysical501InputAndBack','exactUnsubmittedRawVm501AndRepsTen',
        'sameOwnerCaptureTimeline45','rawVmDefaultTenAndEmptyQueue'}
    assert type(refusal) is dict and set(refusal)==refusal_flags and all(refusal[k] is True for k in refusal_flags)
    physical=report['localLoadCorrectionPhysical']
    flags={'onePhysicalTap','sameFreshCurrentRootListField','actualRefusalBeforeTap','exact501PreTapWholeRawVm',
        'actualBothImeClear','strictFullHigherClear','physicalDeadlineMet','noExtraPhysicalReveal'}
    fields={'elapsedMs','density','rootBounds','listBounds','fieldBounds','physicalRevealCountBefore','physicalRevealCountAtTap',
        'accessibilityCountBeforeOrdinaryReveal','accessibilityCountAtTap'}
    passive_used='passiveCorrectionPreTap' in physical
    if passive_used:fields.add('passiveCorrectionPreTap')
    assert type(physical) is dict and set(physical)==flags|fields and all(physical[k] is True for k in flags)
    assert type(physical['elapsedMs']) is int and 0<=physical['elapsedMs']<=5000
    density=physical['density']
    assert type(density) in (int,float) and 0<density<=10 and density==report['localInvalidLoadReveal']['density']
    root,viewport,target=(physical[k] for k in ('rootBounds','listBounds','fieldBounds'))
    assert all(type(r) is list and len(r)==4 and all(type(x) is int for x in r) and r[0]<r[2] and r[1]<r[3] for r in (root,viewport,target))
    assert root[0]<=viewport[0]<=target[0]<target[2]<=viewport[2]<=root[2]
    assert root[1]<=viewport[1]<=target[1]<target[3]<=viewport[3]<=root[3]
    assert (target[2]-target[0])/density>=48 and (target[3]-target[1])/density>=48
    assert all(type(physical[k]) is int for k in ('physicalRevealCountBefore','physicalRevealCountAtTap',
        'accessibilityCountBeforeOrdinaryReveal','accessibilityCountAtTap'))
    assert physical['physicalRevealCountBefore']==physical['physicalRevealCountAtTap']==report['localPhysicalRevealCount']
    assert 0<=physical['accessibilityCountBeforeOrdinaryReveal']<=physical['accessibilityCountAtTap']<=report['localAccessibilityActionCount']<=84
    prior=report['localInvalidLoadInput'];prior_back=report['localInvalidLoadBack']
    assert prior['exact501SourceReadback'] is True and prior_back['exact501AndWholeRawVmDraftQueue'] is True
    assert prior_back['strictClearAfterNoHigherException'] is True
    input_receipt=report['localLoadCorrectionInput']
    anchor={'afterTarget':target,'density':density}
    assert passive_used==('correctionPassiveLabelContinuity' in input_receipt)
    if passive_used:verify_correction_passive_physical(physical['passiveCorrectionPreTap'],target)
    verify_local_invalid_load_input(input_receipt,anchor,correction=True)
    assert input_receipt['physicalTapElapsedMs']==physical['elapsedMs']
    assert field['parentRect']==input_receipt['readbackBounds']
    assert 'ordinaryTypedImeStability' not in field['imeDismissal'] and 'preActionWholeRawVmOriginAndSource' not in field
    verify_local_invalid_load_back(report['localLoadCorrectionBack'],input_receipt,anchor,field['imeDismissal'],correction=True)

def verify_ordinary_typed_ime(ime,physical=None):
    m=ime['ordinaryTypedImeStability']
    flags={'sameActedEditableAndRoot','sameNativeActivityRootTokenWindow','preActionWholeRawVmOriginAndSource','exactWholeRawVmEditOnly',
        'sameOwnerCaptureTimelineDefaultQueue','strictOriginalFieldPathGeometryRole','actualUniqueInputFocusOrAbsent',
        'freshActualImeWindowInsetsMetadata','finalClearKeyReproved','oneBackMaximum','noAdditionalNavigation'}
    fields={'beforeFocusOnActedField','afterFocusOnActedField','beforeBoundImeShown','stableClearMs','stableClearObservations','elapsedMs',
        'beforeNoInputFocus','afterNoInputFocus','beforeImeWindowCount','beforeImeIdPresent','afterImeWindowCount','afterImeIdPresent',
        'afterImeWindowShown','afterImeInsetsShown'}
    if physical is not None:
        flags.remove('strictOriginalFieldPathGeometryRole');flags.add('sameRetainedOriginalFieldPathAndCurrentGeometryRole')
        fields.add('physicalImeViewport')
    assert type(m) is dict and set(m)==flags|fields and all(m[k] is True for k in flags)
    assert all(type(m[k]) is bool for k in ('beforeFocusOnActedField','afterFocusOnActedField','beforeBoundImeShown',
        'beforeNoInputFocus','afterNoInputFocus','beforeImeIdPresent','afterImeIdPresent','afterImeWindowShown','afterImeInsetsShown'))
    assert all(type(m[k]) is int for k in ('stableClearMs','stableClearObservations','elapsedMs','beforeImeWindowCount','afterImeWindowCount'))
    assert m['beforeNoInputFocus']!=m['beforeFocusOnActedField'] and m['afterNoInputFocus']!=m['afterFocusOnActedField']
    assert m['afterImeWindowCount']==0 and not any(m[k] for k in ('afterImeIdPresent','afterImeWindowShown','afterImeInsetsShown'))
    assert 500<=m['stableClearMs']<=m['elapsedMs']<=5000 and 3<=m['stableClearObservations']<=128
    assert m['elapsedMs']==ime['elapsedMs'] and ime['stage']=='verified'
    assert m['beforeBoundImeShown']==m['beforeFocusOnActedField']==ime['beforeImeWindow']==ime['beforeImeInsets']==ime['keyAttempted']
    assert all(ime[k] is True for k in ('imeWindowAbsent','imeInsetsAbsent','sameOwnedWindowAndTimer','exactVisibleValueAfter','exactDraftValueBeforeAndAfter'))
    if m['beforeBoundImeShown']:
        assert ime['mode']=='one-back-key' and ime['keyInjected'] is True and m['beforeImeWindowCount']==1 and m['beforeImeIdPresent'] is True
    else:
        assert ime['mode']=='already-clear' and ime['keyInjected'] is None and m['afterFocusOnActedField'] is False
        assert m['beforeImeWindowCount']==0 and m['beforeImeIdPresent'] is False
    if physical is not None:
        density,pre=physical
        g=m['physicalImeViewport'];assert type(g) is dict and set(g)=={'before','after'}
        verify_physical_viewport(g['before'],density,pre,m['beforeBoundImeShown'])
        verify_physical_viewport(g['after'],density,pre,False)

PHYSICAL_FIRST_INPUT_FLAGS=frozenset({'physicalTap','sameFreshPreTap','sameFocusedPreTapParent','sameFreshFocusAndLabel',
    'actualSetText','exactVisibleValue','preActionWholeRawVmOriginAndSource','exactDraftValue'})
PHYSICAL_FIRST_BINDING_FLAGS=frozenset({'actualSameRetainedRootListEditable','exactWholePreTapRawVmAndAuth','secondRestTwelveAndDefaultTwelve',
    'threeRowsQueueEmpty','actualDualImeClearBeforeTap','actualDualImeShownBeforeAndReadback','exactVisible14AndWholeRawVmEditReadback',
    'noAdditionalNavigationOrInput','actualReciprocalLabelAndFocus','sameRetainedSourceAtFocus','sameOriginalPathVerticalGeometry'})
PHYSICAL_FIRST_BACK_FLAGS=frozenset({'samePreTapActualRootListEditableAndAuth','noAdditionalNavigationOrInput','exactWholeRawVmEdit'})

def verify_physical_terminal_add_reverse(m,buttons):
    # This optional success is scoped to an actual physical reverse after
    # the exact removal; a candidate/failure or accessibility page is never
    # a successful physical reverse. The original tap/add/save gates remain.
    import math
    flags={'sameCompleteFreshOwnedRootList','sameActualBackwardOnlyInBoth','sameFreshTerminalMarkers',
        'exactTargetAbsentInBoth','sameRemovalTimerAndRawVmTwoRows','actualOwnerGenerationAndImeClear',
        'actualOneReverseGesture','actualFullUniqueTargetAfterReverse','actualMovementAndStable','noFurtherInputAfterReverse'}
    fields={'mode','saveAction','saveLabel','discardLabel','listBounds','safeBounds','density','slot','actualX','fromY','toY',
        'steps','minimumTravelPx','reserveMs','budgetMs','maxSlots','actualGestureMs','gestureEndedElapsedMs','swipesAtReverse',
        'physicalRevealCountAtReverse','physicalRevealCountAtCompletion','swipesAtCompletion','observations','targetBounds',
        'labelBounds','stableMs','completedElapsedMs'}
    assert type(m) is dict and set(m)==flags|fields and all(m[x] is True for x in flags)
    assert m['mode']=='LOCAL_PHYSICAL_ADD_AFTER_REMOVE_TERMINAL_REVERSE'
    nums=fields-{'mode','saveAction','saveLabel','discardLabel','listBounds','safeBounds','density','observations','targetBounds','labelBounds'}
    assert all(type(m[x]) is int for x in nums)
    assert type(m['density']) in (int,float) and 0<m['density']<=10
    assert (m['steps'],m['reserveMs'],m['budgetMs'],m['maxSlots'])==(24,960,5000,7)
    assert 0<=m['slot']<=4 and 0<m['actualGestureMs']<=m['gestureEndedElapsedMs']<m['completedElapsedMs']<5000
    assert 1<=m['swipesAtReverse']==m['swipesAtCompletion']<=m['slot']+1
    assert m['physicalRevealCountAtReverse']==m['physicalRevealCountAtCompletion']>=m['swipesAtReverse']
    def positive(r):return type(r) is list and len(r)==4 and all(type(x) is int for x in r) and r[0]<r[2] and r[1]<r[3]
    def contains(outer,inner):return positive(outer) and positive(inner) and outer[0]<=inner[0]<inner[2]<=outer[2] and outer[1]<=inner[1]<inner[3]<=outer[3]
    viewport=m['listBounds'];save=m['saveAction'];discard=m['discardLabel'];safe=m['safeBounds']
    assert contains(viewport,save) and contains(save,m['saveLabel']) and contains(viewport,discard) and discard[1]>=save[3]
    assert (save[2]-save[0])/m['density']>=48 and (save[3]-save[1])/m['density']>=48
    assert contains(viewport,safe) and safe[0]<=m['actualX']-1 and m['actualX']+2<=safe[2]
    assert m['minimumTravelPx']>=math.ceil(96*m['density']) and safe[1]<=m['fromY']<m['toY']<safe[3]
    assert m['toY']-m['fromY']>=m['minimumTravelPx']
    observations=m['observations'];assert type(observations) is list and 2<=len(observations)<=6-m['slot']
    obflags={'sameActualRootListNativeScope','knownMarkersMovedDown','targetAppeared','positiveMovement','fullTarget'}
    last_slot=m['slot'];last_elapsed=m['gestureEndedElapsedMs'];appeared=False;progress=False;previous_target=None
    for ob in observations:
        assert type(ob) is dict and set(ob)==obflags|{'slot','elapsedMs','targetBounds','labelBounds','stableMs'}
        assert all(type(ob[k]) is bool for k in obflags) and ob['sameActualRootListNativeScope'] is True
        assert type(ob['slot']) is int and last_slot<ob['slot']<=6
        assert type(ob['elapsedMs']) is int and last_elapsed+300<=ob['elapsedMs']<=m['completedElapsedMs']
        assert type(ob['stableMs']) is int and 0<=ob['stableMs']<=ob['elapsedMs']-m['gestureEndedElapsedMs']
        target=ob['targetBounds'];label=ob['labelBounds']
        if target is not None:
            assert positive(target) and contains(target,label)
            assert previous_target is None or target[1]>=previous_target[1]-1
            previous_target=target;appeared=True
        else:assert not appeared and label is None
        progress=progress or ob['knownMarkersMovedDown'] or appeared
        assert ob['targetAppeared'] is appeared and ob['positiveMovement'] is progress
        if ob['fullTarget']:
            assert contains(viewport,target) and contains(viewport,label)
            assert (target[2]-target[0])/m['density']>=48 and (target[3]-target[1])/m['density']>=48
            margin=math.ceil(4*m['density'])
            assert target[1]>=viewport[1]+margin and target[3]<=viewport[3]-margin
            assert label[1]>=viewport[1]+margin and label[3]<=viewport[3]-margin
        else:assert ob['stableMs']==0
        last_slot=ob['slot'];last_elapsed=ob['elapsedMs']
    final=observations[-1];previous=observations[-2]
    assert final['fullTarget'] is True and previous['fullTarget'] is True and final['targetAppeared'] is True
    assert final['positiveMovement'] is True and 200<=m['stableMs']==final['stableMs']
    assert final['targetBounds']==previous['targetBounds']==m['targetBounds'] and final['labelBounds']==previous['labelBounds']==m['labelBounds']
    assert all(not x['fullTarget'] or x['stableMs']<200 for x in observations[:-1])
    assert type(buttons) is list
    remove=[i for i,x in enumerate(buttons) if x['kind']=='REMOVE_LAST'];add=[i for i,x in enumerate(buttons) if x['kind']=='ADD_SET']
    assert len(remove)==len(add)==1 and add[0]==remove[0]+1
    for b in (buttons[remove[0]],buttons[add[0]]):
        assert all(b[k] is True for k in ('physicalTap','viewportRequired','min48Required','sameFreshPathsAndGeometry'))
    a=buttons[add[0]]
    assert a['actionBounds']==m['targetBounds'] and a['labelBounds']==m['labelBounds']

def verify_local_second_row_navigation(m):
    # This is the independent physical navigation proof, not a timer SLA or
    # a replacement for the following actual second start and pin proof.
    import math
    fields={'mode','navigationOnly','expectedRow','budgetMs','maxSlots','maxSwipes','reserveMsPerStep',
        'startElapsedMs','deadlineElapsedMs','finishElapsedMs','elapsedMs','density','actualSwipes',
        'interiorSwipes','readinessSlots','reached','attempts'}
    assert type(m) is dict and set(m)==fields and m['mode']=='LOCAL_PHYSICAL_SECOND_ROW_NAVIGATION'
    assert m['navigationOnly'] is True and m['reached'] is True
    nums=fields-{'mode','navigationOnly','reached','density','attempts'}
    assert all(type(m[k]) is int for k in nums)
    assert (m['expectedRow'],m['budgetMs'],m['maxSlots'],m['maxSwipes'],m['reserveMsPerStep'])==(1,10000,7,3,80)
    assert 0<=m['startElapsedMs']<m['finishElapsedMs']<m['deadlineElapsedMs']
    assert m['deadlineElapsedMs']-m['startElapsedMs']==m['budgetMs']
    assert m['finishElapsedMs']-m['startElapsedMs']==m['elapsedMs']<10000
    assert 0<=m['actualSwipes']==m['interiorSwipes']<=3
    assert type(m['density']) in (int,float) and 0<m['density']<=10
    attempts=m['attempts'];assert type(attempts) is list and 1<=len(attempts)<=7
    assert 0<=m['readinessSlots']==len(attempts)-m['actualSwipes']-1<=6
    readiness={'ACTIVITY_NOT_READY','ACTIVE_ROOT_NOT_READY','APP_WINDOW_NOT_READY','CONTROL_CONTEXT_NOT_READY',
        'ROW_SETTLING','GEOMETRY_CHANGED'}
    own_flags=('sameOwner','sameCapture','screenSession','resumed','focused','decorReady')
    def positive(r):return type(r) is list and len(r)==4 and all(type(x) is int for x in r) and r[0]<r[2] and r[1]<r[3]
    def contains(outer,inner):return positive(outer) and positive(inner) and outer[0]<=inner[0]<inner[2]<=outer[2] and outer[1]<=inner[1]<inner[3]<=outer[3]
    completed=0;last_elapsed=0
    for i,a in enumerate(attempts):
        assert type(a) is dict and type(a.get('slot')) is int and a['slot']==i
        assert type(a.get('localSecondRowBudgetMs')) is int and a['localSecondRowBudgetMs']==10000
        assert type(a.get('elapsedMs')) is int and last_elapsed<=a['elapsedMs']<=m['elapsedMs']
        assert type(a.get('swipes')) is int and a['swipes']==completed
        assert a['sameOwner'] is True and a['sameCapture'] is True and a['screenSession'] is True
        kind=a['kind']
        if i==len(attempts)-1:
            assert kind=='ROW_REACHED' and all(a[k] is True for k in own_flags) and a['lifecycle']=='RESUMED'
            row=a['row'];assert type(row) is dict and set(row)=={'present','edge','labelBounds','actionBounds','listBounds','marginPx','stableMs'}
            assert row['present'] is True and row['edge']=='INTERIOR'
            assert type(row['stableMs']) is int and 200<=row['stableMs']<=a['elapsedMs']
            assert i>0 and attempts[i-1]['kind']=='ROW_SETTLING'
            previous=attempts[i-1].get('freshRow',attempts[i-1].get('row'))
            assert type(previous) is dict and set(previous)==set(row)
            assert all(previous[x]==row[x] for x in ('present','edge','labelBounds','actionBounds','listBounds','marginPx'))
            assert type(previous['stableMs']) is int and 0<=previous['stableMs']<=row['stableMs']
            assert type(row['marginPx']) is int and row['marginPx']==math.ceil(4*m['density'])
            action=row['actionBounds'];label=row['labelBounds'];viewport=row['listBounds'];margin=row['marginPx']
            assert contains(a['decorBounds'],viewport) and contains(viewport,action) and contains(action,label)
            assert action[1]>=viewport[1]+margin and action[3]<=viewport[3]-margin
            assert label[1]>=viewport[1]+margin and label[3]<=viewport[3]-margin
            assert (action[2]-action[0])/m['density']>=48 and (action[3]-action[1])/m['density']>=48
            assert 'actualGestureMs' not in a
        elif kind=='SWIPE_CANDIDATE':
            assert completed<3 and all(a[k] is True for k in own_flags) and a['lifecycle']=='RESUMED'
            assert all(a[k] is True for k in ('startEndClear','higherWindowClear','dismissibleOverlayClear','sameFreshWindowAndGeometry'))
            assert a['derivedGap'] is False
            assert type(a['steps']) is int and a['steps'] in (16,24,32)
            assert type(a['nominalGestureMs']) is int and a['nominalGestureMs']==a['steps']*5
            assert type(a['measuredReserveMs']) is int and a['measuredReserveMs']==a['steps']*80
            assert type(a['remainingBeforeGestureMs']) is int and a['measuredReserveMs']+300<=a['remainingBeforeGestureMs']<=10000
            assert type(a['actualGestureMs']) is int and 0<a['actualGestureMs']<=10000
            # Reserve is only admission; validate the real completed gesture
            # and original 300ms settle, not an asserted latency estimate.
            assert a['elapsedMs']+a['actualGestureMs']+300<=attempts[i+1]['elapsedMs']<=m['elapsedMs']
            assert all(type(a[k]) is int for k in ('actualX','fromY','toY','travelPx','minimumTravelPx'))
            assert a['travelPx']==abs(a['fromY']-a['toY']) and a['travelPx']>=a['minimumTravelPx']>0
            assert positive(a['safeBounds']) and contains(a['listBounds'],a['safeBounds'])
            r=a['safeBounds'];x=a['actualX'];upper=min(a['fromY'],a['toY']);lower=max(a['fromY'],a['toY'])
            assert r[0]<=x-1 and x+2<=r[2] and r[1]<=upper<lower<r[3]
            completed+=1
        else:
            assert kind in readiness and 'actualGestureMs' not in a
            assert a['elapsedMs']+300<=attempts[i+1]['elapsedMs']
        last_elapsed=a['elapsedMs']
    assert completed==m['actualSwipes']

def verify_physical_viewport(g,density,pre,shown,phase=False):
    import math
    fields={'rootBounds','listBounds','fieldBounds','labelBounds','pinBounds','imeBounds','marginPx'}
    flags={'bothImeShown','sameBoundNative','uniqueOwnedImeAndWindow','higherClear'} if phase else set()
    if phase:fields|={'nativeBounds','ownBounds','elapsedMs'}
    assert type(g) is dict and set(g)==fields|flags and all(g[x] is True for x in flags)
    def positive(r):return type(r) is list and len(r)==4 and all(type(x) is int for x in r) and r[0]<r[2] and r[1]<r[3]
    def contains(outer,inner):return positive(outer) and positive(inner) and outer[0]<=inner[0]<inner[2]<=outer[2] and outer[1]<=inner[1]<inner[3]<=outer[3]
    field=g['fieldBounds'];list_bounds=g['listBounds'];pin=g['pinBounds']
    assert positive(pre) and contains(g['rootBounds'],list_bounds) and contains(list_bounds,field) and g['labelBounds']==field
    assert (field[0],field[2],field[3]-field[1])==(pre[0],pre[2],pre[3]-pre[1])
    assert (field[2]-field[0])/density>=48 and (field[3]-field[1])/density>=48
    assert contains(g['rootBounds'],pin) and pin[3]<=list_bounds[1]
    assert type(g['marginPx']) is int and g['marginPx']==math.ceil(4*density)
    if shown:
        k=g['imeBounds'];assert positive(k) and list_bounds[3]+g['marginPx']<=k[1] and field[3]+g['marginPx']<=k[1]
        assert pin[2]<=k[0] or k[2]<=pin[0] or pin[3]<=k[1] or k[3]<=pin[1]
    else:assert g['imeBounds'] is None
    if phase:
        assert shown and contains(g['nativeBounds'],g['rootBounds']) and contains(g['ownBounds'],g['rootBounds'])
        assert type(g['elapsedMs']) is int and 0<=g['elapsedMs']<5000

def verify_physical_first_load(input_receipt,back_receipt,reps=False):
    binding='physicalFirstRepsBinding' if reps else 'physicalFirstLoadBinding'
    mode='PHYSICAL_FIRST_REPS10' if reps else 'PHYSICAL_FIRST_LOAD14'
    assert type(input_receipt) is dict and set(input_receipt)==PHYSICAL_FIRST_INPUT_FLAGS|{'field','mode','parentRect','labelRect',binding}
    assert input_receipt['field']==('THIRD_REPS' if reps else 'THIRD_LOAD') and all(input_receipt[k] is True for k in PHYSICAL_FIRST_INPUT_FLAGS)
    assert input_receipt['mode'] in ('same-node','immediate-passive-child')
    m=input_receipt[binding]
    flags=PHYSICAL_FIRST_BINDING_FLAGS
    if reps:flags=(flags-{'exactVisible14AndWholeRawVmEditReadback'})|{'exactVisible10AndWholeRawVmEditReadback'}
    fields={'mode','physicalTapElapsedMs','density','preTapRootBounds','preTapListBounds','preTapFieldBounds','readbackFieldBounds',
        'readbackLabelBounds','readbackMode','readbackPassiveActions','readbackElapsedMs','readbackGeometry',
        'focusReadyGeometry','armedGeometry','armedLabelMode','armedPassiveActions','priorLoad14Verified'}
    assert type(m) is dict and set(m)==flags|fields and all(m[k] is True for k in flags)
    assert m['priorLoad14Verified'] is reps
    assert m['mode']==mode and type(m['physicalTapElapsedMs']) is int and 0<=m['physicalTapElapsedMs']<=5000
    assert type(m['density']) in (int,float) and 0<m['density']<=10
    def positive(r):return type(r) is list and len(r)==4 and all(type(x) is int for x in r) and r[0]<r[2] and r[1]<r[3]
    def contains(outer,inner):return positive(outer) and positive(inner) and outer[0]<=inner[0]<inner[2]<=outer[2] and outer[1]<=inner[1]<inner[3]<=outer[3]
    r=m['preTapFieldBounds']
    assert contains(m['preTapRootBounds'],m['preTapListBounds']) and contains(m['preTapListBounds'],r)
    assert (r[2]-r[0])/m['density']>=48 and (r[3]-r[1])/m['density']>=48
    for phase in ('focusReadyGeometry','armedGeometry'):verify_physical_viewport(m[phase],m['density'],r,True,phase=True)
    assert input_receipt['parentRect']==input_receipt['labelRect']==m['focusReadyGeometry']['fieldBounds']==m['armedGeometry']['fieldBounds']
    assert m['focusReadyGeometry']['elapsedMs']<=m['armedGeometry']['elapsedMs']
    assert m['armedLabelMode']==input_receipt['mode']
    if m['armedLabelMode']=='immediate-passive-child':verify_passive_description_actions(m['armedPassiveActions'])
    else:assert m['armedPassiveActions'] is None
    assert type(m['readbackElapsedMs']) is int and 0<=m['readbackElapsedMs']<=5000
    g=m['readbackGeometry'];verify_physical_viewport(g,m['density'],r,True)
    assert m['readbackFieldBounds']==m['readbackLabelBounds']==g['fieldBounds']
    assert m['readbackMode'] in ('same-node','immediate-passive-child')
    if m['readbackMode']=='immediate-passive-child':verify_passive_description_actions(m['readbackPassiveActions'])
    else:assert m['readbackPassiveActions'] is None
    assert type(back_receipt) is dict and set(back_receipt)==PHYSICAL_FIRST_BACK_FLAGS|{'mode','imeDismissal'}
    assert back_receipt['mode']==mode and all(back_receipt[k] is True for k in PHYSICAL_FIRST_BACK_FLAGS)
    verify_ordinary_typed_ime(back_receipt['imeDismissal'],physical=(m['density'],r))

def verify_post_return_ime(m):
    flags={'boundCurrentActivityRoot','sameSemanticRepsField','freshPreActionScopeAndIme','sameOwnedTimeline','defaultTenUnchanged',
        'exactLoadAndRepsPreserved','sameBoundRootAndToken','priorActualThirdInputs','phaseAwareClippedReadOnlyFields','bothImeAbsent'}
    assert set(m)==flags|{'stage','mode','elapsedMs','beforeImeWindow','beforeImeInsets','keyAttempted','keyInjected'}
    assert m['stage']=='verified' and all(m[k] is True for k in flags)
    assert type(m['elapsedMs']) is int and 0<=m['elapsedMs']<=5000
    if m['mode']=='one-back-key':
        assert all(m[k] is True for k in ('beforeImeWindow','beforeImeInsets','keyAttempted','keyInjected'))
    else:
        assert m['mode']=='already-clear' and m['keyInjected'] is None
        assert all(m[k] is False for k in ('beforeImeWindow','beforeImeInsets','keyAttempted'))

mode=sys.argv.pop(1)
if mode=='keyboard-self-test':
    from copy import deepcopy
    flags={'onePhysicalFieldTap','oneActualSetText','sameNativeDialogAndToken','sameSemanticField',
        'exactFreshPreTapDialog','postFocusGeometryStable','allFinalNodePredicates','sameOwnedTimeline','exactTenReadback','sameSemanticNativeReadback','phaseAwareNonActionMarkers','positiveOwnedFieldIntersection','sameSelectionHandleOrNaturallyAbsentReadback'}
    region={'expectedBoundingOverlapCount':0,'freshBoundingOverlapCount':0,'coherentWindowSet':True,'higherClear':True,'candidates':[]}
    source={**dict.fromkeys(flags,True),'elapsedMs':400,'stableMs':200,'readbackElapsedMs':100,'preTapElapsedMs':400,
        'higherWindowRegionBeforeSetText':region,'higherWindowRegionReadback':region}
    tests=0
    verify_keyboard_input(source);tests+=1
    for key,val in [(k,False) for k in flags]+[('elapsedMs',5001),('elapsedMs',True),('stableMs',199),
        ('stableMs',401),('readbackElapsedMs',5001),('readbackElapsedMs',-1),('preTapElapsedMs',5001),('unknown',True)]:
        bad=deepcopy(source);bad[key]=val
        try:verify_keyboard_input(bad)
        except (AssertionError,KeyError):tests+=1
        else:raise AssertionError('Keyboard input receipt negative accepted')
    candidate={'windowType':3,'layerAbove':1,'active':False,'focused':False,'rootProbeKnown':True,'rootPresent':True,
        'rootOwnPackage':False,'relationsKnown':True,'ownWindowIdentity':False,'boundImeIdentity':False,
        'parentIsOwn':False,'parentIsBoundIme':False,'childIsOwn':False,'childIsBoundIme':False,
        'freshIdentityAndBounds':True,'regionAvailable':True,'regionNonempty':True,'regionBoundsAgree':True,'regionDisjoint':True,'admitted':True,
        'admission':'region-disjoint','handleProof':None}
    region_one={**region,'expectedBoundingOverlapCount':1,'freshBoundingOverlapCount':1,'candidates':[candidate]}
    verify_higher_region(region_one);tests+=1
    for k,v in [('freshIdentityAndBounds',False),('regionAvailable',False),('regionNonempty',False),('regionBoundsAgree',False),
        ('regionDisjoint',False),('regionDisjoint',None),('admitted',False),('ownWindowIdentity',True),('boundImeIdentity',True),('layerAbove',0),('unknown',True)]:
        bad=deepcopy(region_one);bad['candidates'][0][k]=v
        try:verify_higher_region(bad)
        except (AssertionError,KeyError):tests+=1
        else:raise AssertionError('Higher Region negative accepted')
    for k,v in [('expectedBoundingOverlapCount',2),('freshBoundingOverlapCount',0),('coherentWindowSet',False),('higherClear',False),('unknown',True)]:
        bad=deepcopy(region_one);bad[k]=v
        try:verify_higher_region(bad)
        except (AssertionError,KeyError):tests+=1
        else:raise AssertionError('Higher Region set negative accepted')
    handle_flags={'positiveNativePopup','sameParentToken','exactPinnedFlags','nativeAnchor','exactMarker',
        'noCompetingAccessibility','noCompetingSemantics','reciprocalParent','semanticOnlyNotTouchExemption'}
    handle={**candidate,'windowType':1,'rootOwnPackage':True,'parentIsOwn':True,'regionDisjoint':False,
        'admission':'owned-selection-handle','handleProof':{**dict.fromkeys(handle_flags,True),'markerCount':1}}
    region_handle={**region_one,'candidates':[handle]}
    verify_higher_region(region_handle);tests+=1
    for k,v in [(k,False) for k in handle_flags]+[('markerCount',0),('markerCount',2),('unknown',True)]:
        bad=deepcopy(region_handle);bad['candidates'][0]['handleProof'][k]=v
        try:verify_higher_region(bad)
        except (AssertionError,KeyError):tests+=1
        else:raise AssertionError('Owned handle marker/role negative accepted')
    for k,v in [('windowType',3),('active',True),('focused',True),('parentIsOwn',False),('rootOwnPackage',False),
        ('regionDisjoint',None),('regionAvailable',False),('handleProof',None),('admission','blocked')]:
        bad=deepcopy(region_handle);bad['candidates'][0][k]=v
        try:verify_higher_region(bad)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Owned handle identity negative accepted')
    # A newly present handle cannot inherit a receipt from an absent one.
    focus_source=deepcopy(source);focus_source['higherWindowRegionBeforeSetText']=region_handle
    focus_source['higherWindowRegionReadback']=region_handle
    verify_keyboard_input(focus_source);tests+=1
    focus_source['higherWindowRegionReadback']=region
    verify_keyboard_input(focus_source);tests+=1
    bad=deepcopy(source);bad['higherWindowRegionReadback']=region_handle
    try:verify_keyboard_input(bad)
    except (AssertionError,KeyError):tests+=1
    else:raise AssertionError('New post-action handle accepted')
    focus_flags={'boundRepsPath','exactRepsTen','enabledEditableReps','exactRepsLabel','actualRepsIntersection','noNestedRepsAction','freshActualReps'}
    focus_proof={**dict.fromkeys(focus_flags,True),'focusedCandidateCount':1,'exactRepsLabelCount':1,'admitted':True}
    no_focus={**dict.fromkeys(focus_flags,False),'focusedCandidateCount':0,'exactRepsLabelCount':1,'admitted':True}
    verify_reps_focus(focus_proof);verify_reps_focus(no_focus);tests+=2
    for k,v in [(k,False) for k in focus_flags]+[('focusedCandidateCount',2),('exactRepsLabelCount',0),('admitted',False)]:
        bad=deepcopy(focus_proof);bad[k]=v
        try:verify_reps_focus(bad)
        except (AssertionError,KeyError):tests+=1
        else:raise AssertionError('Alternate/reused reps focus accepted')
    reveal_flags={'keyScopeVerified','sameCurrentRootListField','bothImeClear','sameRawVmTimelineAndValues',
        'accessibilityActionsUnchanged','exactFullPhysicalTarget','wholeDraftAndQueueFrozen','noAlternateInputFocus'}
    selection_proof={'basePassiveRole':True,'exactDescriptionOnly':True,'fakeDescriptionClass':True,'leaf':True,
        'selectionAdvertised':True,'nextTraversalAdvertised':True,'previousTraversalAdvertised':True,'uniqueActionIds':True,
        'forbiddenSetText':False,'forbiddenClickOrLongClick':False,'forbiddenClipboard':False,'forbiddenDismiss':False,
        'forbiddenScroll':False,'admitted':True,'actionCount':4,'reason':'source-audited-description-traversal',
        'accessibilityFocusAdvertised':True,'clearAccessibilityFocusAdvertised':False,'actualAccessibilityFocused':False,
        'inputFocusable':False,'inputFocusActionAdvertised':False,'unexpectedActionCount':0}
    verify_passive_description_actions(selection_proof);tests+=1
    accessibility_focused={**selection_proof,'accessibilityFocusAdvertised':False,'clearAccessibilityFocusAdvertised':True,'actualAccessibilityFocused':True}
    verify_passive_description_actions(accessibility_focused);tests+=1
    no_selection={**selection_proof,'selectionAdvertised':False,'exactDescriptionOnly':False,'fakeDescriptionClass':False,
        'leaf':False,'nextTraversalAdvertised':False,'previousTraversalAdvertised':False,'actionCount':0,'reason':'no-selection-capability',
        'accessibilityFocusAdvertised':False}
    verify_passive_description_actions(no_selection);tests+=1
    for k,v in [(k,False) for k in ('basePassiveRole','exactDescriptionOnly','fakeDescriptionClass','leaf','nextTraversalAdvertised',
        'previousTraversalAdvertised','uniqueActionIds','admitted')]+[(k,True) for k in ('forbiddenSetText','forbiddenClickOrLongClick',
        'forbiddenClipboard','forbiddenDismiss','forbiddenScroll')]+[('actionCount',-1),('actionCount',2),('actionCount',3),('actionCount',5),('actionCount',65),
        ('actionCount',True),('reason','no-selection-capability'),('selectionAdvertised',False),('unknown',True),
        ('accessibilityFocusAdvertised',False),('clearAccessibilityFocusAdvertised',True),('actualAccessibilityFocused',True),
        ('inputFocusable',True),('inputFocusActionAdvertised',True),('unexpectedActionCount',1),('unexpectedActionCount',-1),('unexpectedActionCount',True)]:
        bad=deepcopy(selection_proof);bad[k]=v
        try:verify_passive_description_actions(bad)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Incorrect passive selection role accepted')
    for k,v in [('actualAccessibilityFocused',False),('accessibilityFocusAdvertised',True),('clearAccessibilityFocusAdvertised',False)]:
        bad=deepcopy(accessibility_focused);bad[k]=v
        try:verify_passive_description_actions(bad)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Incorrect actual accessibility focus concordance accepted')
    drag={**dict.fromkeys(reveal_flags,True),'mode':'one-top-drag','elapsedMs':1400,'preStableMs':250,'postStableMs':250,
        'slotsUsed':4,'gestureSlot':2,'ordinaryExactSourceAgreed':True,'fullFinalRetainedKeyAgreed':True,'preArmedRetainedKeyAgreed':True,'preGestureLabelMode':'retained-passive','preArmPassiveLabelActions':selection_proof,'physicalAttempted':True,'physicalInjected':True,'physicalRevealCount':1,
        'listBounds':[0,208,320,483],'beforeTarget':[34,188,155,258],'afterTarget':[34,231,155,301],
        'safeBounds':[24,232,296,459],'density':1.0,'marginPx':4,'touchSlopPx':8,'minimumTravelPx':48,'maximumTravelPx':64,
        'deficitPx':24,'opposingSlackPx':221,'travelPx':48,'lane':[100,396,444],'steps':32,'gestureMs':500,
        'passiveStartBounds':[34,385,160,408],'ownedUpControl':'ADD_SET','upControlBounds':[34,416,155,468],
        'preFocusProof':focus_proof,'postFocusProof':no_focus,
        'actualTouchDelivery':{'callbackRestored':True,'validActualDelivery':True,'captureFailed':False,'overflow':False,'totalSampleCount':5,'stationaryUnhandledMoveCount':0,
            'events':[{'action':a,'pointers':1,'pointerId':7,'downFromArmMs':1,'current':{'x':100,'y':y,'fromArmMs':ms},
                'historySize':len(hist),'history':[{'x':100,'y':hy,'fromArmMs':ht} for hy,ht in hist],'originalHandled':True}
                for a,y,ms,hist in [(0,396,1,[]),(2,410,20,[(400,10)]),(2,440,100,[]),(1,444,120,[])]]}}
    rbflags={'scopeVerified','sameRootListWindow','freshNativeRoot','freshImeClear','freshWindowClear','exactKnownRepsAndFocus','listBoundsSame','allNonGeometry','directional','allRetainedSourcesLocated','coherentCurrentTopology'}
    rnflags={'sameRetainedSource','refreshed','reciprocalOwnedAncestors','uniqueFreshEnumeration','sameCurrentPath','boundPayloadRole','exactCurrentPayloadRoleActionsFocus','exactSetTextMembership','exactCurrentChildCount','exactCurrentAccessibilityFocus','positiveOwnedIntersection','directional'}
    def rbnode(tree,live,before,last,changed=False):
        return {**dict.fromkeys(rnflags,True),'sameBounds':tree==live,'treeBounds':tree,'actualBounds':live,
            'beforeBounds':before,'lastCoherentBounds':last,'pathChangedFromBefore':changed}
    old=drag['beforeTarget'];new=drag['afterTarget'];vp=drag['listBounds']
    rold=[165,188,286,258];rnew=[165,231,286,301];root=[0,0,320,616];lold=[165,208,286,258];lnew=rnew
    def readback(slot,stage,elapsed,tree,live,rt,ra,last,rlast):
        equal=tree==live and rt==ra
        return {**dict.fromkeys(rbflags,True),'slot':slot,'stage':stage,'elapsedMs':elapsed,'classification':'coherent' if equal else 'geometry-only',
            'allBoundsEqual':equal,'freshOwnedNodeCount':50,'samePathsAsLastCoherent':last!=old,
            'currentRepsLabelMode':'retained-passive','currentRepsLabelPositive':True,'currentRepsLabelBounds':lold if rt==rold else lnew,
            'sameCurrentLabelSource':True,'labelRepresentationChanged':False,'sameLabelSourceAsLastCoherent':True,'currentPassiveLabelActions':selection_proof,
            'nodes':{'root':rbnode(root,root,root,root),'list':rbnode(vp,vp,vp,vp),
                'load':rbnode(tree,live,old,last,True),'reps':rbnode(rt,ra,rold,rlast,True),
                'repsLabel':rbnode(lold if rt==rold else lnew,lold if ra==rold else lnew,
                    lold,lold if rlast==rold else lnew,True)}}
    drag['postDragReadbacks']=[readback(3,'sample',1000,new,new,rnew,rnew,old,rold),
        readback(4,'sample',1300,new,new,rnew,rnew,new,rnew),readback(4,'final',1350,new,new,rnew,rnew,new,rnew)]
    verify_local_invalid_load_reveal(drag,1);tests+=1
    no_selection_drag=deepcopy(drag);no_selection_drag['preArmPassiveLabelActions']=no_selection
    for r in no_selection_drag['postDragReadbacks']:r['currentPassiveLabelActions']=no_selection
    verify_local_invalid_load_reveal(no_selection_drag,1);tests+=1
    focus_drag=deepcopy(drag);focus_drag['preArmPassiveLabelActions']=accessibility_focused
    for r in focus_drag['postDragReadbacks']:r['currentPassiveLabelActions']=accessibility_focused
    verify_local_invalid_load_reveal(focus_drag,1);tests+=1
    delayed=deepcopy(drag);delayed.update(elapsedMs=2000,slotsUsed=5,postDragReadbacks=[
        readback(3,'sample',1000,old,new,rold,rnew,old,rold),readback(4,'sample',1300,new,new,rnew,rnew,old,rold),
        readback(5,'sample',1600,new,new,rnew,rnew,new,rnew),readback(5,'final',1650,new,new,rnew,rnew,new,rnew)])
    verify_local_invalid_load_reveal(delayed,1);tests+=1
    # Actual source proof is mandatory even if all current paths and rects
    # match. Both direct/passive representations and real transitions have
    # their own stable interval; an old retained separate label stays in
    # the source set even when its literal is carried by the parent.
    direct=deepcopy(drag);direct['preGestureLabelMode']='retained-direct';direct['preArmPassiveLabelActions']=None
    for r in direct['postDragReadbacks']:
        del r['nodes']['repsLabel'];r['currentRepsLabelMode']='retained-direct';r['currentRepsLabelBounds']=r['nodes']['reps']['treeBounds'];r['currentPassiveLabelActions']=None
    verify_local_invalid_load_reveal(direct,1);tests+=1
    to_passive=deepcopy(direct)
    for i,r in enumerate(to_passive['postDragReadbacks']):
        r['currentRepsLabelMode']='same-parent-passive-now';r['currentRepsLabelBounds']=r['nodes']['reps']['treeBounds'];r['currentPassiveLabelActions']=selection_proof
        r['labelRepresentationChanged']=i==0;r['sameLabelSourceAsLastCoherent']=i!=0
    verify_local_invalid_load_reveal(to_passive,1);tests+=1
    to_direct=deepcopy(drag)
    for i,r in enumerate(to_direct['postDragReadbacks']):
        r['currentRepsLabelMode']='same-parent-direct-now';r['currentRepsLabelBounds']=r['nodes']['reps']['treeBounds'];r['currentPassiveLabelActions']=None
        r['labelRepresentationChanged']=i==0;r['sameLabelSourceAsLastCoherent']=i!=0
    verify_local_invalid_load_reveal(to_direct,1);tests+=1
    after_final_change=deepcopy(drag);after_final_change.update(elapsedMs=2400,slotsUsed=6,postStableMs=250)
    changed=after_final_change['postDragReadbacks'][-1];changed['currentRepsLabelMode']='same-parent-direct-now'
    changed['currentRepsLabelBounds']=rnew;changed['currentPassiveLabelActions']=None;changed['labelRepresentationChanged']=True;changed['sameLabelSourceAsLastCoherent']=False
    for slot,stage,elapsed in ((5,'sample',1650),(6,'sample',1950),(6,'final',2000)):
        row=readback(slot,stage,elapsed,new,new,rnew,rnew,new,rnew)
        row['currentRepsLabelMode']='same-parent-direct-now';row['currentRepsLabelBounds']=rnew;row['currentPassiveLabelActions']=None
        after_final_change['postDragReadbacks'].append(row)
    verify_local_invalid_load_reveal(after_final_change,1);tests+=1
    for sample in (drag,direct,to_passive,to_direct,after_final_change):
        for k,v in [('ordinaryExactSourceAgreed',False),('fullFinalRetainedKeyAgreed',None),('preArmedRetainedKeyAgreed',False)]:
            bad=deepcopy(sample);bad[k]=v
            try:verify_local_invalid_load_reveal(bad,1)
            except (AssertionError,KeyError,TypeError):tests+=1
            else:raise AssertionError('Incomplete all-source final/armed receipt accepted')
    for path,value in [((0,k),False) for k in rbflags]+[((0,'nodes','load',k),False) for k in rnflags]+[
        ((0,'classification'),'coherent'),((0,'allBoundsEqual'),True),((0,'elapsedMs'),5000),
        ((0,'freshOwnedNodeCount'),3),((0,'freshOwnedNodeCount'),2049),((0,'nodes','root','pathChangedFromBefore'),True),
        ((0,'currentPassiveLabelActions'),None),((0,'currentPassiveLabelActions','forbiddenSetText'),True),
        ((0,'currentPassiveLabelActions','fakeDescriptionClass'),False),((0,'sameCurrentLabelSource'),False),((0,'labelRepresentationChanged'),True),((0,'sameLabelSourceAsLastCoherent'),False),
        ((3,'sameCurrentLabelSource'),False),((3,'sameLabelSourceAsLastCoherent'),False),
        ((0,'currentRepsLabelMode'),'same-parent-passive-now'),((0,'currentRepsLabelPositive'),False),((0,'currentRepsLabelBounds'),[0,208,1,209]),
        ((0,'nodes','repsLabel','sameRetainedSource'),False),((0,'nodes','repsLabel','actualBounds'),[165,228,286,302]),
        ((3,'samePathsAsLastCoherent'),False),
        ((0,'slot'),2),((0,'stage'),'final'),((0,'nodes','list','sameBounds'),False),
        ((0,'nodes','load','actualBounds'),[34,187,155,257]),((0,'nodes','load','actualBounds'),[35,231,156,301]),
        ((0,'nodes','load','actualBounds'),[34,414,155,484]),((0,'nodes','load','actualBounds'),None),
        ((0,'nodes','load','sameBounds'),True),((1,'nodes','load','lastCoherentBounds'),new),
        ((2,'elapsedMs'),1500),((3,'classification'),'geometry-only'),((3,'stage'),'sample')]:
        bad=deepcopy(delayed);target=bad['postDragReadbacks']
        for k in path[:-1]:target=target[k]
        target[path[-1]]=value
        try:verify_local_invalid_load_reveal(bad,1)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Post-drag geometry-only negative accepted')
    for sample,proof in ((drag,None),(direct,selection_proof),(drag,{**selection_proof,'forbiddenScroll':True})):
        bad=deepcopy(sample);bad['preArmPassiveLabelActions']=proof
        try:verify_local_invalid_load_reveal(bad,1)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Incorrect pre-arm passive label proof accepted')
    for kind in ('root','load','reps','repsLabel'):
        bad=deepcopy(delayed);del bad['postDragReadbacks'][1]['nodes'][kind]
        try:verify_local_invalid_load_reveal(bad,1)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Missing retained node source accepted')
    for rows in ([],delayed['postDragReadbacks'][:2],delayed['postDragReadbacks'][1:],delayed['postDragReadbacks']*5):
        bad=deepcopy(delayed);bad['postDragReadbacks']=rows
        try:verify_local_invalid_load_reveal(bad,1)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Incomplete post-drag receipt accepted')

    for k,v in [(k,False) for k in reveal_flags]+[('mode','other'),('elapsedMs',5001),('preStableMs',199),('postStableMs',199),
        ('slotsUsed',8),('physicalInjected',False),('physicalRevealCount',0),('deficitPx',0),('opposingSlackPx',47),
        ('travelPx',47),('lane',[160,350,302]),('lane',[0,300,348]),('afterTarget',[34,182,155,252]),
        ('afterTarget',[34,410,155,480]),('steps',0),('gestureMs',0),('ownedUpControl','SAVE_WORKOUT'),
        ('passiveStartBounds',[0,208,20,230]),('upControlBounds',[34,416,155,443]),('actualTouchDelivery',None),('unknown',True)]:
        bad=deepcopy(drag);bad[k]=v
        try:verify_local_invalid_load_reveal(bad,1)
        except (AssertionError,KeyError):tests+=1
        else:raise AssertionError('Local short drag receipt negative accepted')
    for path,v in [(('callbackRestored',),False),(('validActualDelivery',),False),(('captureFailed',),True),(('overflow',),True),
        (('totalSampleCount',),4),(('events',1,'action'),0),(('events',1,'action'),3),(('events',1,'pointers'),2),
        (('events',1,'pointerId'),8),(('events',1,'downFromArmMs'),2),(('events',1,'historySize'),0),
        (('events',1,'history',0,'x'),101),(('events',1,'history',0,'y'),411),(('events',1,'history',0,'fromArmMs'),21),
        (('events',1,'current','y'),395),(('events',2,'current','y'),409),
        (('events',2,'current','fromArmMs'),19),(('events',2,'originalHandled'),False),
        (('events',-1,'current','y'),445),(('events',0,'current','y'),395),(('events',1,'current','x'),101)]:
        bad=deepcopy(drag);target=bad['actualTouchDelivery']
        for k in path[:-1]:target=target[k]
        target[path[-1]]=v
        try:verify_local_invalid_load_reveal(bad,1)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Actual callback touch sequence negative accepted')
    # Source-consistent duplicate while retaining complete actual MOVE
    # history, identity, timed travel and exactly one callback stream.
    duplicate_drag=deepcopy(drag);ddel=duplicate_drag['actualTouchDelivery'];de=ddel['events']
    dup=deepcopy(de[1]);dup.update(historySize=0,history=[],originalHandled=False)
    dup['current']['fromArmMs']=30
    de.insert(2,dup);ddel.update(totalSampleCount=6,stationaryUnhandledMoveCount=1)
    verify_local_invalid_load_reveal(duplicate_drag,1);tests+=1
    next_history=deepcopy(duplicate_drag);nd=next_history['actualTouchDelivery'];nd['events'][3].update(historySize=1,history=[{'x':100,'y':415,'fromArmMs':70}]);nd['totalSampleCount']=7
    verify_local_invalid_load_reveal(next_history,1);tests+=1
    # The actual advancing predecessor was current 412.0254 -> 415,
    # with handled predecessor history at 414 before its current.
    prior_history=deepcopy(duplicate_drag);pd=prior_history['actualTouchDelivery'];pe=pd['events']
    earlier=deepcopy(pe[1]);earlier.update(historySize=0,history=[]);earlier['current'].update(y=412.0254,fromArmMs=15)
    pe[1].update(historySize=1,history=[{'x':100,'y':414,'fromArmMs':18}]);pe[1]['current']['y']=415
    pe[2]['current']['y']=415
    pe.insert(1,earlier);pd['totalSampleCount']=7
    verify_local_invalid_load_reveal(prior_history,1);tests+=1
    stationary_prior=deepcopy(prior_history);sp=stationary_prior['actualTouchDelivery']['events']
    sp[1]['current']['y']=415;sp[2]['history'][0]['y']=415
    try:verify_local_invalid_load_reveal(stationary_prior,1)
    except (AssertionError,KeyError,TypeError):tests+=1
    else:raise AssertionError('Stationary handled predecessor after earlier slop accepted')

    for path,value in [(('stationaryUnhandledMoveCount',),0),(('stationaryUnhandledMoveCount',),2),(('stationaryUnhandledMoveCount',),True),
        (('events',0,'originalHandled'),False),(('events',-1,'originalHandled'),False),(('events',1,'originalHandled'),False),
        (('events',3,'originalHandled'),False),(('events',2,'originalHandled'),True),(('events',2,'originalHandled'),0),
        (('events',2,'action'),3),(('events',2,'pointerId'),8),(('events',2,'downFromArmMs'),2),(('events',2,'pointers'),2),
        (('events',2,'current','y'),410.001),(('events',2,'current','x'),100.001),(('events',2,'current','fromArmMs'),20),
        (('events',3,'current','fromArmMs'),30),(('events',3,'current','y'),410)]:
        bad=deepcopy(duplicate_drag);target=bad['actualTouchDelivery']
        for k in path[:-1]:target=target[k]
        target[path[-1]]=value
        try:verify_local_invalid_load_reveal(bad,1)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Incorrect stationary unhandled MOVE accepted')
    bad_variants=[]
    for y in (403,404):
        bad=deepcopy(duplicate_drag);be=bad['actualTouchDelivery']['events'];be[1]['current']['y']=be[2]['current']['y']=y
        bad_variants.append(bad)
    bad=deepcopy(duplicate_drag);bd=bad['actualTouchDelivery'];bd['events'][2].update(historySize=1,history=[{'x':100,'y':410,'fromArmMs':25}]);bd['totalSampleCount']=7;bad_variants.append(bad)
    bad=deepcopy(duplicate_drag);bd=bad['actualTouchDelivery'];bd['events'].pop(3);bd['totalSampleCount']=5;bad_variants.append(bad)
    bad=deepcopy(duplicate_drag);bd=bad['actualTouchDelivery'];second=deepcopy(bd['events'][2]);second['current'].update(y=440,fromArmMs=110)
    bd['events'].insert(4,second);bd['stationaryUnhandledMoveCount']=2;bd['totalSampleCount']=7;bad_variants.append(bad)
    bad=deepcopy(drag);bad['actualTouchDelivery']['stationaryUnhandledMoveCount']=1;bad_variants.append(bad)
    for bad in bad_variants:
        try:verify_local_invalid_load_reveal(bad,1)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Source-audited stationary exception accepted invalid callback')
    # Exact local invalid input after one verified physical reveal/tap;
    # a source-audited own cursor handle is allowed only here and may
    # naturally disappear on value readback.
    invalid_flags={'onePhysicalFieldTap','oneActualSetText','sameNativeActivityRootTokenWindow','sameRetainedEditableSource',
        'freshReciprocalCurrentPath','uniqueActualFocusAndLabel','ownedFullCurrentPhysicalGeometry',
        'sameRawVmDraftTimelineQueueBefore','exactExpectedRawVmEditOnlyAfter','imeBothShownBeforeAndReadback',
        'sameHandleOrAbsentReadback','exact501SourceReadback','noAdditionalNavigation','wholeFinalKeyRefreshedAfterHigher','physicalFullFieldHigherClear','physicalDeadlineMet','finalScopeReprovedBeforeSetText'}
    compound_flags={'sameRootSource','sameListSource','sameEditableSource','exactRootKey','exactListKey','exactFieldKey',
        'exactCurrentLabelSourceAndRole','sameActualInputFocus','sameNativeDecorToken','sameActivityWindow','sameNativeBounds',
        'actualImeWindowBound','actualImeWindowShown','actualImeInsetsShown','uniqueWindowMetadata','exactOwnWindowMetadata',
        'exactImeWindowMetadata','exactHigherWindowMetadata','allClauses'}
    pre_scope={**dict.fromkeys(('rawOwnerGeneration','rawDraftAllowed','rawDefaultTen','rawTimeline','wholeQueueUnchanged',
        'vmResumedSessionWindow','vmOwnerGeneration','vmDraftAllowed','vmDefaultTen','vmTimeline','navigationUnchanged'),True),'rawVmExactlyEdited':False}
    final_compound={**dict.fromkeys(compound_flags,True),'labelMode':'passive','actualImeWindowCount':1,
        'oldHigherCount':1,'currentHigherCount':1,'scope':pre_scope}
    invalid={**dict.fromkeys(invalid_flags,True),'currentPathChangedFromPhysicalTap':False,'currentRectChangedFromPhysicalTap':False,
        'stableMs':250,'elapsedMs':800,'readbackElapsedMs':100,'physicalTapElapsedMs':300,'physicalTapBounds':new,'armedBounds':new,
        'armedListBounds':vp,'armedRootBounds':root,'readbackBounds':new,'readbackListBounds':vp,'readbackRootBounds':root,
        'armedLabelMode':'passive','readbackLabelMode':'passive','armedPassiveLabelActions':selection_proof,
        'readbackPassiveLabelActions':selection_proof,'higherBeforeSetText':region_handle,'higherReadback':region,
        'finalPreActionClauses':final_compound,'preActionRearmCount':0,'preActionRearms':[],
        'peripheralRefreshRecoveryCount':0,'peripheralRefreshRecoveries':[],
        'focusViewportDiscardCount':0,'focusViewportDiscards':[],'focusRefreshRecoveryCount':0,'focusRefreshRecoveries':[]}
    verify_local_invalid_load_input(invalid,drag);tests+=1
    # Missing slot is not presumed to be the known prior child. Only a
    # completed exact later pair can validate this single read-only discard.
    readback_null={**dict.fromkeys(READBACK_NULL_CHILD_FLAGS,True),'mode':'INITIAL_INVALID_501','discardAt':'READBACK',
        'retainedTarget':'list','priorInventoryCount':32,'ascendedDepth':2,'parentChildCount':4,
        'priorChildIndex':1,'missingChildIndex':3,'discardElapsedMs':10,'completedPairElapsedMs':100}
    readback_complete=deepcopy(invalid);readback_complete['readbackNullChildDiscard']=readback_null
    verify_local_invalid_load_input(readback_complete,drag);tests+=1
    readback_fresh=deepcopy(readback_complete);readback_fresh['readbackNullChildDiscard'].update(
        discardAt='FRESH_READBACK',retainedTarget='load',missingChildIndex=1)
    verify_local_invalid_load_input(readback_fresh,drag);tests+=1
    readback_bads=[]
    for key in READBACK_NULL_CHILD_FLAGS:
        bad=deepcopy(readback_complete);bad['readbackNullChildDiscard'][key]=False;readback_bads.append(bad)
        bad=deepcopy(readback_complete);del bad['readbackNullChildDiscard'][key];readback_bads.append(bad)
    for key,value in [('mode','CORRECTION_501_TO_14'),('discardAt','FOCUS'),('discardAt','ARMED'),('retainedTarget','root'),
        ('retainedTarget','unknown'),('priorInventoryCount',257),('priorInventoryCount',1),('ascendedDepth',40),('ascendedDepth',-1),
        ('parentChildCount',0),('parentChildCount',2049),('priorChildIndex',4),('missingChildIndex',-1),('missingChildIndex',4),
        ('discardElapsedMs',100),('discardElapsedMs',-1),('completedPairElapsedMs',101),('completedPairElapsedMs',5001),
        ('ascendedDepth',True),('unexpected',True)]:
        bad=deepcopy(readback_complete);bad['readbackNullChildDiscard'][key]=value;readback_bads.append(bad)
    for value in (None,[],[readback_null,readback_null]):
        bad=deepcopy(readback_complete);bad['readbackNullChildDiscard']=value;readback_bads.append(bad)
    for bad in readback_bads:
        try:verify_local_invalid_load_input(bad,drag)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Incomplete, repeated or out-of-scope readback null-child discard accepted')
    # Post-action actual passive rebound and two independently complete
    # exact readback scans; one shared discard budget with direct-null.
    readback_passive={**dict.fromkeys(READBACK_PASSIVE_FLAGS,True),'mode':'INITIAL_INVALID_501_POST_ACTION','discardAt':'READBACK',
        'priorInventoryCount':32,'parentChildCount':4,'childIndex':2,'depth':7,'discardElapsedMs':10,'completedPairElapsedMs':100,
        'providerProof':{**dict.fromkeys(READBACK_PASSIVE_PROVIDER_FLAGS,True),'depth':7,'refreshReturned':False,
            'mode':'INITIAL_INVALID_501_POST_ACTION','readbackCategory':'EXACT_PASSIVE_REBOUND'}}
    passive_readback=deepcopy(invalid);passive_readback['readbackPassiveDiscard']=readback_passive
    verify_local_invalid_load_input(passive_readback,drag);tests+=1
    fresh_passive=deepcopy(passive_readback);fresh_passive['readbackPassiveDiscard']['discardAt']='FRESH_READBACK'
    verify_local_invalid_load_input(fresh_passive,drag);tests+=1
    passive_readback_bads=[]
    for key in READBACK_PASSIVE_FLAGS:
        bad=deepcopy(passive_readback);bad['readbackPassiveDiscard'][key]=False;passive_readback_bads.append(bad)
        bad=deepcopy(passive_readback);del bad['readbackPassiveDiscard'][key];passive_readback_bads.append(bad)
    for key in READBACK_PASSIVE_PROVIDER_FLAGS:
        bad=deepcopy(passive_readback);bad['readbackPassiveDiscard']['providerProof'][key]=False;passive_readback_bads.append(bad)
    for key,value in [('mode','CORRECTION_501_TO_14'),('discardAt','FOCUS'),('discardAt','ARMED'),('priorInventoryCount',257),
        ('parentChildCount',0),('parentChildCount',2049),('childIndex',-1),('childIndex',4),('depth',0),('depth',41),
        ('discardElapsedMs',100),('completedPairElapsedMs',101),('completedPairElapsedMs',5001),('unexpected',True)]:
        bad=deepcopy(passive_readback);bad['readbackPassiveDiscard'][key]=value;passive_readback_bads.append(bad)
    for key,value in [('refreshReturned',True),('refreshReturned',None),('depth',8),('mode','OTHER'),('readbackCategory','UNKNOWN_PRIOR_SOURCE'),
        ('readbackCategory','SECOND_DISCARD_FORBIDDEN'),('readbackCategory','PROTECTED_OR_UNKNOWN_CHAIN'),('readbackCategory','FOREIGN_OR_OWNERSHIP_CHANGED'),
        ('readbackCategory','IDENTITY_OR_REFRESH_MISMATCH'),('readbackCategory','PARENT_CHILD_REPROOF_FAILED')]:
        bad=deepcopy(passive_readback);bad['readbackPassiveDiscard']['providerProof'][key]=value;passive_readback_bads.append(bad)
    for value in (None,[],[readback_passive,readback_passive]):
        bad=deepcopy(passive_readback);bad['readbackPassiveDiscard']=value;passive_readback_bads.append(bad)
    mixed=deepcopy(passive_readback);mixed['readbackNullChildDiscard']=readback_null;passive_readback_bads.append(mixed)
    for bad in passive_readback_bads:
        try:verify_local_invalid_load_input(bad,drag)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Unknown, protected, repeated or unproved post-action passive readback accepted')
    refresh_flags={'entireIncompleteEnumerationDiscarded','sameCriticalRetainedRootListLoad','sameActualAppRoot',
        'allSixActualCriticalEndpointsExact','samePriorCurrentActualChainMembership','failedActualSourceAndParentReproved',
        'sameExactLoadLabel','sameActualRepsTenAndLabel','sameActualFocus','sameNativeActivity','sameActualBoundIme',
        'sameActualHigherProof','exactWholeRawVmScope','finalNativeImeReproved','allowed','noSetTextAttempted',
        'stabilityReset','exactPreviouslyProvenKeyRequired','nextCompleteActualTreeAgreed',
        'nextCompleteFailedSourceAndParentExact','nextCompleteEndpointSourcesAndChainsExact'}
    refresh_node_flags={'ownedBefore','sameActualSource','ownedAfter','knownPriorSource','actualSamePriorParent',
        'freshParentExactPriorRolePayloadGeometry','uniqueCurrentReciprocalIndex','independentChildRefreshTrue',
        'samePriorCurrentSourceRolePayloadGeometry','actualChildParentReciprocal','finalFreshParentExact','finalFreshSourceExact','eligibleReadOnlyDiscard'}
    role_suffixes={'Editable','Clickable','ActionClick','Scrollable','Dismissable','Focused','LongClickable','InputFocusable'}
    endpoint_keys={'root','list','load','loadLabel','reps','repsLabel'}
    node_roles={prefix+k:k in ('Clickable','ActionClick') for prefix in ('prior','current') for k in role_suffixes}
    generic_membership=dict.fromkeys(endpoint_keys,False)
    focus_node={**dict.fromkeys(refresh_node_flags,True),**node_roles,'priorChildCount':2,'currentChildCount':2,
        'priorActionCount':3,'currentActionCount':3,'depth':7,'refreshReturned':False,'priorBroadCritical':True,
        'priorActualProtectedChain':False,'actualPriorEndpointChains':generic_membership}
    focus_refresh={**dict.fromkeys(refresh_flags,True),'focusNode':focus_node,'currentActualEndpointChains':generic_membership,
        'priorReadyElapsedMs':150,'elapsedMs':300,'nextCoherentElapsedMs':400}
    refresh_ready=deepcopy(invalid);refresh_ready.update(focusRefreshRecoveryCount=1,focusRefreshRecoveries=[focus_refresh])
    verify_local_invalid_load_input(refresh_ready,drag);tests+=1
    protected=deepcopy(refresh_ready);pn=protected['focusRefreshRecoveries'][0]['focusNode']
    members=dict.fromkeys(endpoint_keys,False);members['load']=True;members['loadLabel']=True
    pn.update(priorActualProtectedChain=True,actualPriorEndpointChains=members,priorEditable=True,currentEditable=True,priorFocused=True,currentFocused=True)
    protected['focusRefreshRecoveries'][0]['currentActualEndpointChains']=members
    verify_local_invalid_load_input(protected,drag);tests+=1
    passive_other=deepcopy(refresh_ready);pn=passive_other['focusRefreshRecoveries'][0]['focusNode']
    pn.update(priorBroadCritical=False,priorClickable=False,currentClickable=False,priorActionClick=False,currentActionClick=False)
    verify_local_invalid_load_input(passive_other,drag);tests+=1
    for key in refresh_flags:
        bad=deepcopy(refresh_ready);bad['focusRefreshRecoveries'][0][key]=False
        try:verify_local_invalid_load_input(bad,drag)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Incomplete actual critical source reproof accepted: '+key)
    for key,val in [(k,False) for k in refresh_node_flags]+[('refreshReturned',True),('refreshReturned',None),
        ('priorActualProtectedChain',True),('depth',0),('depth',41),('currentEditable',True),('currentActionCount',2),
        ('currentFocused',True),('currentChildCount',3),('currentInputFocusable',True),('priorChildCount',True),
        ('actualPriorEndpointChains',{}),('unknown',True)]:
        bad=deepcopy(refresh_ready);bad['focusRefreshRecoveries'][0]['focusNode'][key]=val
        try:verify_local_invalid_load_input(bad,drag)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Unproven same actual independent FOCUS refresh accepted: '+key)
    for target in (protected,refresh_ready):
        bad=deepcopy(target);bad['focusRefreshRecoveries'][0]['currentActualEndpointChains']={**target['focusRefreshRecoveries'][0]['currentActualEndpointChains'],
            'reps':True}
        try:verify_local_invalid_load_input(bad,drag)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Changed actual protected ancestry accepted')
    for key,val in [('priorReadyElapsedMs',300),('nextCoherentElapsedMs',300),('nextCoherentElapsedMs',799),
        ('elapsedMs',400),('currentActualEndpointChains',{}),('nextCompleteActualTreeAgreed',False)]:
        bad=deepcopy(refresh_ready);bad['focusRefreshRecoveries'][0][key]=val
        try:verify_local_invalid_load_input(bad,drag)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Unbounded or incomplete fresh FOCUS enumeration')
    for val in (0,2,4,True):
        bad=deepcopy(refresh_ready);bad['focusRefreshRecoveryCount']=val
        try:verify_local_invalid_load_input(bad,drag)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Invalid FOCUS refresh recovery count')

    discard_flags={'priorCompleteReadyKey','sameRetainedSources','completeReciprocalCurrentTree','sameResolvedList','exactCurrentRootBounds',
        'sameRootNongeometry','sameLoadNongeometry','sameListNongeometryExceptProvenCount','sameExactPriorLabelSourceRole',
        'fullGeometryInPriorDirectAndCurrentViews','sameActualFocusAndValue','sameNativeIme','sameKnownHandle',
        'allOtherPredicatesPositive','exactWholeRawVmScope','finalNativeImeReproved','positiveViewportChange','mismatchFullyExplained',
        'allowed','entireIncoherentObservationDiscarded','noSetTextAttempted','stabilityReset','nextCoherentKeyLocked','nextCoherentRootBoundsExact'}
    newer_viewport=[vp[0],vp[1],vp[2],root[3]]
    discard={**dict.fromkeys(discard_flags,True),'rootGeometryChanged':False,'listGeometryChanged':True,'fieldGeometryChanged':False,
        'listChildCountChanged':True,'oldDirectListExactlyPrior':True,'priorListChildCount':5,'directListChildCount':5,
        'currentListChildCount':6,'traversedListChildCount':6,'priorViewport':vp,'directViewport':vp,'currentViewport':newer_viewport,
        'priorRoot':root,'directRoot':root,'currentRoot':root,'directField':new,'currentField':new,
        'nextCoherentViewport':newer_viewport,'nextCoherentRoot':root,'nextCoherentField':new,
        'priorReadyElapsedMs':150,'elapsedMs':300,'nextCoherentElapsedMs':400}
    discarded=deepcopy(invalid);discarded.update(focusViewportDiscardCount=1,focusViewportDiscards=[discard],
        armedListBounds=newer_viewport,readbackListBounds=newer_viewport)
    verify_local_invalid_load_input(discarded,drag);tests+=1
    both_initial=deepcopy(discarded);both_initial.update(focusRefreshRecoveryCount=1,focusRefreshRecoveries=[focus_refresh])
    try:verify_local_invalid_load_input(both_initial,drag)
    except (AssertionError,KeyError,TypeError):tests+=1
    else:raise AssertionError('Mixed initial recovery after actual locked FOCUS key accepted')
    # Separate positive disappearance receipt and adversarial mutations;
    # all old exact-rebound and viewport fixtures stay unchanged.
    dismissal_flags={'knownOwnSameSourceRefreshFalse','priorDismissOnlyRole','oneKnownPassiveChild','outsideAllSixPriorChains',
        'sameActualRefreshedParent','soleExactChildCountDecrement','freshReciprocalOrderedSurvivorsExact','finalParentReprovedExact',
        'entireIncompleteEnumerationDiscarded','exactWholeRawVmScopeBeforeDiscard','noSetTextAttempted','stabilityReset',
        'exactPreviouslyProvenKeyRequired','nextCompleteActualTreeAgreed','allSubsequentCompletePreActionScansExcludedSources'}
    dismissal_proof_flags={'completeFreshInventory','bothPriorSourcesPositivelyAbsent','allSurvivingSourcesParentLinksRolesPayloadGeometryExact',
        'freshParentAndSurvivorsReproved','allSixEndpointSourcesExact','allSixActualEndpointChainsExact','samePriorReadyKey',
        'originalReadyAndSiblingClear','freshNativeImeHigherFocusExact','exactWholeRawVmScopeAfter','allowed'}
    dismissal={**dict.fromkeys(dismissal_flags,True),'priorChildCount':4,'currentChildCount':3,
        'priorReadyElapsedMs':150,'elapsedMs':300,'nextCoherentElapsedMs':400,
        'completeProof':{**dict.fromkeys(dismissal_proof_flags,True),'priorInventoryCount':32,'currentInventoryCount':30}}
    disappeared=deepcopy(invalid);disappeared.update(focusDismissalDiscardCount=1,focusDismissalDiscards=[dismissal])
    verify_local_invalid_load_input(disappeared,drag);tests+=1
    bads=[]
    for k in dismissal_flags:
        bad=deepcopy(disappeared);bad['focusDismissalDiscards'][0][k]=False;bads.append(bad)
    for k in dismissal_proof_flags:
        bad=deepcopy(disappeared);bad['focusDismissalDiscards'][0]['completeProof'][k]=False;bads.append(bad)
    for k,v in [('priorChildCount',True),('priorChildCount',0),('currentChildCount',4),('currentChildCount',2),
        ('priorReadyElapsedMs',300),('elapsedMs',400),('nextCoherentElapsedMs',650),('completeProof',None),('unexpected',True)]:
        bad=deepcopy(disappeared);bad['focusDismissalDiscards'][0][k]=v;bads.append(bad)
    for k,v in [('priorInventoryCount',257),('priorInventoryCount',True),('currentInventoryCount',31),
        ('currentInventoryCount',29),('currentInventoryCount',True),('unresolvedForeignOverlay',True)]:
        bad=deepcopy(disappeared);bad['focusDismissalDiscards'][0]['completeProof'][k]=v;bads.append(bad)
    for count in (0,2,3,True):
        bad=deepcopy(disappeared);bad['focusDismissalDiscardCount']=count;bads.append(bad)
    for key in ('focusDismissalDiscardCount','focusDismissalDiscards'):
        bad=deepcopy(disappeared);del bad[key];bads.append(bad)
    for target in (refresh_ready,discarded):
        bad=deepcopy(target);bad.update(focusDismissalDiscardCount=1,focusDismissalDiscards=[dismissal]);bads.append(bad)
    for bad in bads:
        try:verify_local_invalid_load_input(bad,drag)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Incomplete, mixed or non-exact dismissible disappearance accepted')
    final_shared=deepcopy(discard)
    final_only={**dict.fromkeys(FINAL_VIEWPORT_FLAGS,True),'sharedViewportProof':final_shared,'discardAt':'FINAL','priorReadyStage':'FOCUS',
        'actualImeBounds':[0,new[3],root[2],root[3]+100],'priorTraversedListChildCount':5,
        'currentInventoryListChildCount':6,'priorInventoryCount':32,'currentInventoryCount':33,'completeLockChecks':4}
    final_ready=deepcopy(invalid);final_ready.update(finalViewportDiscardCount=1,finalViewportDiscard=final_only,
        armedListBounds=newer_viewport,readbackListBounds=newer_viewport)
    verify_local_invalid_load_input(final_ready,drag);tests+=1
    armed_pair=deepcopy(final_ready);armed_pair['finalViewportDiscard'].update(discardAt='ARMED',priorReadyStage='FINAL')
    verify_local_invalid_load_input(armed_pair,drag);tests+=1
    unchanged_count=deepcopy(final_ready);unchanged_count['finalViewportDiscard']['sharedViewportProof'].update(
        listChildCountChanged=False,currentListChildCount=5,traversedListChildCount=5)
    unchanged_count['finalViewportDiscard']['currentInventoryListChildCount']=5
    verify_local_invalid_load_input(unchanged_count,drag);tests+=1
    final_bads=[]
    for stage in (None,True,'FOCUS','FINAL','ARMED','FINAL_COMPOUND','READBACK','FRESH_READBACK','REARM_POSITIVE_CURRENT','unknown','armed'):
        for prior in (None,True,'FOCUS','FINAL','ARMED','READBACK','unknown','focus'):
            if (stage,prior) in (('FINAL','FOCUS'),('ARMED','FINAL')):continue
            bad=deepcopy(final_ready);bad['finalViewportDiscard'].update(discardAt=stage,priorReadyStage=prior);final_bads.append(bad)
    for k in FINAL_VIEWPORT_FLAGS:
        bad=deepcopy(final_ready);bad['finalViewportDiscard'][k]=False;final_bads.append(bad)
    for k in FINAL_VIEWPORT_NUMBERS:
        bad=deepcopy(final_ready);bad['finalViewportDiscard'][k]=True;final_bads.append(bad)
    for k in final_only:
        bad=deepcopy(final_ready);del bad['finalViewportDiscard'][k];final_bads.append(bad)
    for k,val in [('actualImeBounds',new),('actualImeBounds',[0,new[3]-1,root[2],root[3]+100]),
        ('actualImeBounds',[0,new[3],root[2],new[3]]),('priorTraversedListChildCount',4),('currentInventoryListChildCount',5),
        ('priorInventoryCount',257),('currentInventoryCount',6),('completeLockChecks',3),('completeLockChecks',257),
        ('unknown',True),('sharedViewportProof',None)]:
        bad=deepcopy(final_ready);bad['finalViewportDiscard'][k]=val;final_bads.append(bad)
    for k,val in [('oldDirectListExactlyPrior',False),('rootGeometryChanged',True),('fieldGeometryChanged',True),
        ('listGeometryChanged',False),('directListChildCount',4),('currentListChildCount',5),
        ('directViewport',[vp[0]+1,vp[1],vp[2],vp[3]]),('currentViewport',[vp[0]+1,vp[1],vp[2],newer_viewport[3]]),
        ('currentViewport',[vp[0],vp[1]+1,vp[2],newer_viewport[3]]),('currentViewport',[vp[0],vp[1],vp[2]-1,newer_viewport[3]]),
        ('currentViewport',vp),('nextCoherentViewport',vp),('directField',[new[0]+1,new[1],new[2],new[3]]),
        ('nextCoherentField',[new[0]+1,new[1],new[2],new[3]]),('sameNativeIme',False),('sameKnownHandle',False),
        ('exactWholeRawVmScope',False),('sameExactPriorLabelSourceRole',False),('nextCoherentElapsedMs',780),
        ('sameListNongeometryExceptProvenCount',False)]:
        bad=deepcopy(final_ready);bad['finalViewportDiscard']['sharedViewportProof'][k]=val;final_bads.append(bad)
    for count in (0,2,3,True):
        bad=deepcopy(final_ready);bad['finalViewportDiscardCount']=count;final_bads.append(bad)
    for key in ('finalViewportDiscardCount','finalViewportDiscard'):
        bad=deepcopy(final_ready);del bad[key];final_bads.append(bad)
    for target in (discarded,refresh_ready,disappeared):
        bad=deepcopy(target);bad.update(finalViewportDiscardCount=1,finalViewportDiscard=final_only);final_bads.append(bad)
    for k in ('preActionRearmCount','peripheralRefreshRecoveryCount'):
        bad=deepcopy(final_ready);bad[k]=1;final_bads.append(bad)
    for bad in final_bads:
        try:verify_local_invalid_load_input(bad,drag)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Incomplete, mixed, non-bottom or unlocked FINAL viewport proof accepted')
    diagnostic={**dict.fromkeys(FINAL_VIEWPORT_DIAGNOSTIC_FLAGS,False),**dict.fromkeys(FINAL_VIEWPORT_DIAGNOSTIC_OPTIONAL_FLAGS,None),
        'diagnosticOnly':True,'discardAt':'ARMED','priorReadyStage':None,'priorListCount':None,'directListCount':5,'currentListCount':6,
        'priorViewport':None,'directViewport':vp,'currentViewport':newer_viewport}
    verify_final_viewport_diagnostic(diagnostic);tests+=1
    armed_eligible=deepcopy(diagnostic);armed_eligible.update(eligiblePairedInitialPreAction=True,priorReadyStage='FINAL')
    verify_final_viewport_diagnostic(armed_eligible);tests+=1
    final_eligible=deepcopy(armed_eligible);final_eligible.update(discardAt='FINAL',priorReadyStage='FOCUS')
    verify_final_viewport_diagnostic(final_eligible);tests+=1
    for k,val in [('unknown','private text'),('diagnosticOnly',False),('eligiblePairedInitialPreAction',1),
        ('eligiblePairedInitialPreAction',True),('discardAt','READBACK'),('priorReadyStage','unknown'),
        ('priorListCount',2049),('directListCount',True),('currentListCount',-1),('currentViewport',None),
        ('directViewport',[0,0,320,'unknown']),('sameWindowMetadataAndHandle','unknown')]:
        bad=deepcopy(diagnostic);bad[k]=val
        try:verify_final_viewport_diagnostic(bad)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Malformed FINAL viewport diagnostic accepted')
    bad=deepcopy(final_ready);bad['finalViewportDiagnostic']=diagnostic
    try:verify_local_invalid_load_input(bad,drag)
    except (AssertionError,KeyError,TypeError):tests+=1
    else:raise AssertionError('Failure-only FINAL viewport diagnostic accepted as input success')
    no_count=deepcopy(discarded);no_count['focusViewportDiscards'][0].update(listChildCountChanged=False,currentListChildCount=5,traversedListChildCount=5)
    verify_local_invalid_load_input(no_count,drag);tests+=1
    two_discards=deepcopy(discarded);two_discards['focusViewportDiscardCount']=2
    two_discards['focusViewportDiscards'].append({**discard,'elapsedMs':350})
    verify_local_invalid_load_input(two_discards,drag);tests+=1
    for key,val in [(k,False) for k in discard_flags]+[('oldDirectListExactlyPrior',False),('listChildCountChanged',False),
        ('currentListChildCount',5),('directListChildCount',4),('traversedListChildCount',7),('rootGeometryChanged',None),
        ('priorViewport',newer_viewport),('currentViewport',vp),('directField',[34,188,155,258]),('nextCoherentField',[34,188,155,258]),
        ('priorReadyElapsedMs',300),('nextCoherentElapsedMs',799),
        ('elapsedMs',400),('nextCoherentViewport',vp),('nextCoherentRoot',[0,0,320,483]),('unknown',True)]:
        bad=deepcopy(discarded);bad['focusViewportDiscards'][0][key]=val
        try:verify_local_invalid_load_input(bad,drag)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Unproven focus viewport discard admitted: '+key)
    for val in (0,2,4,True):
        bad=deepcopy(discarded);bad['focusViewportDiscardCount']=val
        try:verify_local_invalid_load_input(bad,drag)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Invalid focus viewport discard count')

    returned_at_deadline={**invalid,'physicalTapElapsedMs':5000}
    verify_local_invalid_load_input(returned_at_deadline,drag);tests+=1
    direct_input=deepcopy(invalid);direct_input.update(armedLabelMode='direct',readbackLabelMode='direct',armedPassiveLabelActions=None,
        readbackPassiveLabelActions=None,higherBeforeSetText=region,higherReadback=region)
    direct_input['finalPreActionClauses'].update(labelMode='direct',oldHigherCount=0,currentHigherCount=0)
    verify_local_invalid_load_input(direct_input,drag);tests+=1
    rearm_flags={'sameRetainedSourcesAndRoles','exactCurrentPositive','sameActualFocus','sameNativeAndIme','exactWholeScope',
        'sameObservedDirectCurrentKey','sameObservedWindowSet','knownHandleTransition','onlyAllowedWindowMetadata','failureExplained',
        'noSetTextAttempted','readOnlyRearmAllowed','stabilityReset','exactRearmKeyRequiredForRestabilization'}
    old_compound={**final_compound,'allClauses':False,'exactHigherWindowMetadata':False,'currentHigherCount':0}
    gone={**dict.fromkeys(rearm_flags,True),'geometryChanged':False,'labelGeometryChanged':False,'handleChanged':True,
        'priorHandlePresent':True,'currentHandlePresent':False,'priorNativeHandleAbsent':True,'priorFinalClauses':old_compound,'elapsedMs':400}
    handle_gone=deepcopy(invalid);handle_gone.update(preActionRearmCount=1,preActionRearms=[gone],
        higherBeforeSetText=region,higherReadback=region)
    handle_gone['finalPreActionClauses'].update(oldHigherCount=0,currentHigherCount=0)
    verify_local_invalid_load_input(handle_gone,drag);tests+=1
    moved=deepcopy(invalid);moved_item={**gone,'geometryChanged':True,'labelGeometryChanged':True,'handleChanged':False,
        'currentHandlePresent':True,'priorNativeHandleAbsent':None,'priorFinalClauses':{**final_compound,'allClauses':False,'exactFieldKey':False}}
    moved.update(preActionRearmCount=1,preActionRearms=[moved_item])
    verify_local_invalid_load_input(moved,drag);tests+=1
    # Every re-arm is preceded by a new >=200ms stable key interval,
    # not just the final admitted one. After the handle disappeared,
    # only positive same-source geometry changes here.
    geometry_only={**gone,'geometryChanged':True,'labelGeometryChanged':False,'handleChanged':False,
        'priorHandlePresent':False,'currentHandlePresent':False,'priorNativeHandleAbsent':None,
        'priorFinalClauses':{**handle_gone['finalPreActionClauses'],'allClauses':False,'exactFieldKey':False},'elapsedMs':650}
    twice=deepcopy(handle_gone);twice.update(elapsedMs=1000,preActionRearmCount=2,preActionRearms=[deepcopy(gone),geometry_only])
    verify_local_invalid_load_input(twice,drag);tests+=1
    thrice=deepcopy(twice);thrice.update(elapsedMs=1250,preActionRearmCount=3)
    thrice['preActionRearms'].append({**geometry_only,'elapsedMs':900})
    verify_local_invalid_load_input(thrice,drag);tests+=1
    exact_spacing=deepcopy(thrice);exact_spacing['preActionRearms'][1]['elapsedMs']=600;exact_spacing['preActionRearms'][2]['elapsedMs']=800
    exact_spacing.update(elapsedMs=1000,stableMs=200)
    verify_local_invalid_load_input(exact_spacing,drag);tests+=1
    bad_variants=[]
    bad=deepcopy(twice);bad['preActionRearms'][1]['elapsedMs']=599;bad_variants.append(bad)
    bad=deepcopy(thrice);bad['preActionRearms'][2]['elapsedMs']=849;bad_variants.append(bad)
    bad=deepcopy(twice);bad['stableMs']=351;bad_variants.append(bad)
    bad=deepcopy(thrice);bad['stableMs']=351;bad_variants.append(bad)
    bad=deepcopy(exact_spacing);bad['stableMs']=201;bad_variants.append(bad)
    bad=deepcopy(twice);bad['preActionRearms'][0]['elapsedMs']=199;bad_variants.append(bad)
    for bad in bad_variants:
        try:verify_local_invalid_load_input(bad,drag)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Compressed re-arm stability interval accepted')
    for k,v in [(k,False) for k in rearm_flags]+[('handleChanged',False),('priorHandlePresent',False),
        ('elapsedMs',601),('elapsedMs',800),('elapsedMs',True),('geometryChanged',True),('labelGeometryChanged',True),('priorNativeHandleAbsent',False),('priorNativeHandleAbsent',None),('unknown',True)]:
        # geometryChanged=True is valid with the prior higher change,
        # but label geometry cannot change without geometry.
        if k=='geometryChanged':continue
        bad=deepcopy(handle_gone);bad['preActionRearms'][0][k]=v
        try:verify_local_invalid_load_input(bad,drag)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Unsafe pre-action re-arm accepted')
    for k in ('sameRootSource','sameListSource','sameEditableSource','exactCurrentLabelSourceAndRole','sameActualInputFocus','sameNativeDecorToken','sameActivityWindow',
              'actualImeWindowBound','actualImeWindowShown','actualImeInsetsShown','uniqueWindowMetadata'):
        bad=deepcopy(handle_gone);bad['preActionRearms'][0]['priorFinalClauses'][k]=False
        try:verify_local_invalid_load_input(bad,drag)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Unknown or contradictory pre-action hard fact accepted')
    for k in compound_flags:
        bad=deepcopy(invalid);bad['finalPreActionClauses'][k]=False
        try:verify_local_invalid_load_input(bad,drag)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Invalid final pre-action clause accepted')
    for k,v in [('labelMode','direct'),('oldHigherCount',0),('oldHigherCount',2)]:
        bad=deepcopy(handle_gone);bad['preActionRearms'][0]['priorFinalClauses'][k]=v
        try:verify_local_invalid_load_input(bad,drag)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Wrong prior re-arm label mode or proven single handle count accepted')
    bad=deepcopy(moved);bad['preActionRearms'][0]['priorFinalClauses']['exactCurrentLabelSourceAndRole']=False
    try:verify_local_invalid_load_input(bad,drag)
    except (AssertionError,KeyError,TypeError):tests+=1
    else:raise AssertionError('Unexplained label change accepted despite later positive label geometry')
    bad=deepcopy(handle_gone);bad['preActionRearms'][0].update(priorHandlePresent=False,currentHandlePresent=True)
    try:verify_local_invalid_load_input(bad,drag)
    except (AssertionError,KeyError,TypeError):tests+=1
    else:raise AssertionError('New handle replacement accepted')
    for count in (-1,0,2,4,True):
        bad=deepcopy(handle_gone);bad['preActionRearmCount']=count
        try:verify_local_invalid_load_input(bad,drag)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Wrong re-arm count accepted')

    reflow=deepcopy(invalid);reflow.update(currentPathChangedFromPhysicalTap=True,currentRectChangedFromPhysicalTap=True,
        armedBounds=[34,235,155,305],readbackBounds=[34,235,155,305],higherReadback=region_handle)
    verify_local_invalid_load_input(reflow,drag);tests+=1
    for k,v in [(k,False) for k in invalid_flags]+[
        ('stableMs',199),('elapsedMs',5001),('readbackElapsedMs',5001),('elapsedMs',199),('stableMs',True),
        ('physicalTapElapsedMs',5001),('physicalTapElapsedMs',-1),('physicalTapElapsedMs',True),
        ('physicalTapBounds',[34,188,155,258]),('armedBounds',[34,188,155,258]),('readbackBounds',[34,231,155,270]),
        ('readbackListBounds',[0,232,320,483]),('armedRootBounds',[0,208,300,483]),
        ('currentRectChangedFromPhysicalTap',True),('armedLabelMode','unknown'),('armedPassiveLabelActions',None),
        ('readbackPassiveLabelActions',{**selection_proof,'unexpectedActionCount':1}),('unknown',True)]:
        bad=deepcopy(invalid);bad[k]=v
        try:verify_local_invalid_load_input(bad,drag)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Invalid local addressed input proof accepted')
    for before,after in ((region,region_handle),(region_handle,{**region_handle,'higherClear':False})):
        bad={**invalid,'higherBeforeSetText':before,'higherReadback':after}
        try:verify_local_invalid_load_input(bad,drag)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('New or unverified higher window accepted at readback')
    # Peripheral miss is not an admitted partial tree. Original source,
    # role, parent, all exact critical sources and full scope re-proved.
    peripheral_flags={'entireIncompleteEnumerationDiscarded','sameCriticalRetainedRootListLoad','currentCriticalChainsExcludeMissedSource',
        'sameExactLoadLabel','sameActualRepsTenAndLabel','sameActualFocus','sameNativeActivity','sameActualBoundIme',
        'sameActualHigherProof','exactWholeRawVmScope','finalNativeImeReproved','allowed','noSetTextAttempted','stabilityReset',
        'exactPreviouslyProvenKeyRequired'}
    peripheral_node_flags={'ownedBefore','sameActualSource','ownedAfter','knownPriorSource','sameKnownPassiveLeafRole',
        'outsidePriorCriticalChains','freshParentReciprocalChild','currentParentNonAction','independentChildRefreshTrue','uniqueActualChildIndex','eligibleReadOnlyDiscard'}
    peripheral_node={**dict.fromkeys(peripheral_node_flags,True),'depth':7,'refreshReturned':False}
    recovery={**dict.fromkeys(peripheral_flags,True),'peripheralNode':peripheral_node,'elapsedMs':400}
    recovered=deepcopy(invalid);recovered.update(elapsedMs=900,peripheralRefreshRecoveryCount=1,peripheralRefreshRecoveries=[recovery])
    verify_local_invalid_load_input(recovered,drag);tests+=1
    combined=deepcopy(handle_gone);combined.update(elapsedMs=1100,peripheralRefreshRecoveryCount=1,
        peripheralRefreshRecoveries=[{**recovery,'elapsedMs':650}])
    verify_local_invalid_load_input(combined,drag);tests+=1
    for key,value in [(key,False) for key in peripheral_flags]+[('elapsedMs',199),('elapsedMs',701),('elapsedMs',True),('unknown',True)]:
        bad=deepcopy(recovered);bad['peripheralRefreshRecoveries'][0][key]=value
        try:verify_local_invalid_load_input(bad,drag)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Incomplete or unproved peripheral discard accepted')
    for key,value in [(key,False) for key in peripheral_node_flags]+[('refreshReturned',True),('refreshReturned',None),('depth',0),('depth',41),('depth',True)]:
        bad=deepcopy(recovered);bad['peripheralRefreshRecoveries'][0]['peripheralNode'][key]=value
        try:verify_local_invalid_load_input(bad,drag)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Critical/unknown/non-false actual refresh accepted')
    bad=deepcopy(combined);bad['peripheralRefreshRecoveries'][0]['elapsedMs']=599
    try:verify_local_invalid_load_input(bad,drag)
    except (AssertionError,KeyError,TypeError):tests+=1
    else:raise AssertionError('Compressed combined rearm interval accepted')
    too_many_dismissals=deepcopy(thrice);too_many_dismissals.update(focusDismissalDiscardCount=1,focusDismissalDiscards=[dismissal])
    try:verify_local_invalid_load_input(too_many_dismissals,drag)
    except (AssertionError,KeyError,TypeError):tests+=1
    else:raise AssertionError('FOCUS dismissal used separate recovery budget')
    too_many_refresh=deepcopy(thrice);too_many_refresh.update(focusRefreshRecoveryCount=1,focusRefreshRecoveries=[focus_refresh])
    try:verify_local_invalid_load_input(too_many_refresh,drag)
    except (AssertionError,KeyError,TypeError):tests+=1
    else:raise AssertionError('FOCUS refresh used separate recovery budget')
    excessive=deepcopy(thrice);excessive.update(focusViewportDiscardCount=1,focusViewportDiscards=[discard])
    try:verify_local_invalid_load_input(excessive,drag)
    except (AssertionError,KeyError,TypeError):tests+=1
    else:raise AssertionError('Focus viewport discarded beyond shared recovery budget')
    bad=deepcopy(thrice);bad.update(peripheralRefreshRecoveryCount=1,peripheralRefreshRecoveries=[recovery])
    try:verify_local_invalid_load_input(bad,drag)
    except (AssertionError,KeyError,TypeError):tests+=1
    else:raise AssertionError('Separate peripheral recovery budget accepted')
    for count in (-1,0,2,4,True):
        bad=deepcopy(recovered);bad['peripheralRefreshRecoveryCount']=count
        try:verify_local_invalid_load_input(bad,drag)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Wrong peripheral recovery count accepted')
    # The focused cancel can settle only in the same old wait, with hard
    # data and positively same native owner/popup transition on every read.
    cancel_hard={'sameOwnerGeneration','originalSessionUnchanged','routinesUnchanged','queueEmpty','rawDefaultTen','sameBoot',
        'rawRowsAndExpectedDraft','rawTimerExpectedOrNull','vmOwnerGeneration','vmRowsExact','vmExpectedDraft',
        'vmTimerExpectedOrNull','vmDefaultTen','sameNativeActivityRoot','knownOwnedPopupOrAbsent','knownOwnedFocusTransition',
        'actualImeClear','hardPredicates','expiryDraftConsistent','vmFinalCandidateConsistent','rawExpiryMonotonic','vmExpiryMonotonic'}
    cancel_terminal={'rawTimerNull','rawExactThirdMeasurement','vmTimerNull','vmDraftMatchesRaw','actualOwnFocused',
        'knownPopupAbsent','finalDraftFrozen','vmDraftMatchesFrozen'}
    cancel_bracket={'rawTimerBeforePersistedNull','rawTimerAfterPersistedNull','rawTimerBeforeNull','rawLocalBeforeNull',
        'rawTimerAfterNull','rawLocalAfterNull'}
    cancel_pending={**dict.fromkeys(cancel_hard,True),**dict.fromkeys(cancel_terminal|cancel_bracket,False),
        'rawDraftOriginal':True,'rawDraftMatchesKnownExpiry':False,'rawExpiryProvedNow':False,'knownExactExpiryDraft':False,
        'vmDraftOriginal':True,'vmDraftMatchesKnownExpiry':False,'vmExactFinalMeasurement':False,'vmPublicationPhase':0,
        'expiryPreviouslyKnown':False,'rawTimerBeforeDueOrNull':False,'rawLocalBeforeDueOrNull':False,
        'rawTimerAfterDueOrNull':False,'rawLocalAfterDueOrNull':False,'knownExpirySeconds':None,'rawMeasurementSeconds':None,
        'vmMeasurementSeconds':None,'vmDraftMatchesRaw':True,'simultaneouslyVerified':False,'elapsedMs':50}
    cancel_settled={**dict.fromkeys(cancel_hard|cancel_terminal|cancel_bracket,True),
        'rawDraftOriginal':False,'rawDraftMatchesKnownExpiry':False,'rawExpiryProvedNow':False,'knownExactExpiryDraft':False,
        'vmDraftOriginal':False,'vmDraftMatchesKnownExpiry':False,'vmExactFinalMeasurement':True,'vmPublicationPhase':3,
        'expiryPreviouslyKnown':False,'rawTimerBeforeDueOrNull':True,'rawLocalBeforeDueOrNull':True,
        'rawTimerAfterDueOrNull':True,'rawLocalAfterDueOrNull':True,'knownExpirySeconds':None,'rawMeasurementSeconds':12,
        'vmMeasurementSeconds':12,'simultaneouslyVerified':True,'elapsedMs':250}
    cancel_top={'oneOriginalCancelTap','sameExistingWait','sameFinalFreshCancelTarget','originalPreTapDeadlineMet','sameBoundNativePopupBeforeTap',
        'finalRawTimerNullBracket','finalFrozenRawVmDraftExact','finalHardScopeReproved'}
    cancel={**dict.fromkeys(cancel_top,True),'elapsedMs':251,'samples':2,
        'final':cancel_settled,'observations':[cancel_pending,cancel_settled]}
    # Raw atomic cancellation can fall between the two independent
    # state/local/draft reads. A measured draft is NOT frozen until both
    # actual persisted-state-null brackets are positive.
    mid={**cancel_pending,'elapsedMs':100,'rawTimerAfterNull':True,'rawLocalAfterNull':True,
        'rawTimerAfterPersistedNull':True,'rawExactThirdMeasurement':True,'rawDraftOriginal':False,'vmDraftMatchesRaw':False,
        'rawTimerAfterDueOrNull':True,'rawLocalAfterDueOrNull':True,'rawMeasurementSeconds':12}
    bridged=deepcopy(cancel);bridged['observations'].insert(1,mid);bridged['samples']=3
    verify_focused_cancel(bridged);tests+=1
    verify_focused_cancel(cancel);tests+=1
    candidate={**mid,'vmDraftOriginal':False,'vmExactFinalMeasurement':True,'vmPublicationPhase':2,'vmDraftMatchesRaw':True,'vmMeasurementSeconds':12}
    candidate_wait={**cancel,'samples':3,'observations':[cancel_pending,candidate,cancel_settled]}
    verify_focused_cancel(candidate_wait);tests+=1
    frozen_old={**cancel_settled,'elapsedMs':175,'vmDraftOriginal':True,'vmExactFinalMeasurement':False,
        'vmPublicationPhase':0,'vmDraftMatchesRaw':False,'vmDraftMatchesFrozen':False,'simultaneouslyVerified':False,'vmMeasurementSeconds':None}
    publication_wait={**cancel,'samples':3,'observations':[cancel_pending,frozen_old,cancel_settled]}
    verify_focused_cancel(publication_wait);tests+=1
    due={**cancel_pending,'elapsedMs':75,'rawDraftOriginal':False,'rawDraftMatchesKnownExpiry':True,
        'rawExpiryProvedNow':True,'knownExactExpiryDraft':True,'vmDraftOriginal':False,
        'vmDraftMatchesKnownExpiry':True,'vmPublicationPhase':1,'vmDraftMatchesRaw':True,'knownExpirySeconds':10,
        'rawTimerAfterDueOrNull':True,'rawLocalAfterDueOrNull':True,'rawMeasurementSeconds':10,'vmMeasurementSeconds':10}
    due_frozen={**frozen_old,'knownExactExpiryDraft':True,'expiryPreviouslyKnown':True,'knownExpirySeconds':10,
        'vmDraftOriginal':False,'vmDraftMatchesKnownExpiry':True,'vmPublicationPhase':1,'vmMeasurementSeconds':10}
    due_final={**cancel_settled,'knownExactExpiryDraft':True,'expiryPreviouslyKnown':True,'knownExpirySeconds':10}
    due_wait={**cancel,'samples':4,'final':due_final,'observations':[cancel_pending,due,due_frozen,due_final]}
    verify_focused_cancel(due_wait);tests+=1
    # Both exact final and original can actually be the same canonical
    # measured 00:00; exact equality still counts as frozen publication.
    same_original={**cancel_settled,'rawDraftOriginal':True,'vmDraftOriginal':True,'rawMeasurementSeconds':0,'vmMeasurementSeconds':0}
    verify_focused_cancel({**cancel,'final':same_original,'observations':[cancel_pending,same_original]});tests+=1
    same_due={**due_final,'rawDraftMatchesKnownExpiry':True,'vmDraftMatchesKnownExpiry':True,'rawMeasurementSeconds':10,'vmMeasurementSeconds':10}
    same_due_wait={**due_wait,'samples':3,'final':same_due,'observations':[cancel_pending,due,same_due]}
    verify_focused_cancel(same_due_wait);tests+=1
    # First due observation can straddle pre-expiry flags; following
    # same-timer observations cannot regress either actual or persisted.
    due_repeat={**due,'elapsedMs':125,'expiryPreviouslyKnown':True,
        'rawTimerBeforeDueOrNull':True,'rawLocalBeforeDueOrNull':True}
    verify_focused_cancel({**due_wait,'samples':5,'observations':[cancel_pending,due,due_repeat,due_frozen,due_final]});tests+=1
    due_pending={**mid,'elapsedMs':125,'knownExactExpiryDraft':True,'expiryPreviouslyKnown':True,
        'knownExpirySeconds':10,'rawTimerBeforeDueOrNull':True,'rawLocalBeforeDueOrNull':True,
        'vmDraftOriginal':False,'vmDraftMatchesKnownExpiry':False,'vmExactFinalMeasurement':True,
        'vmPublicationPhase':2,'vmMeasurementSeconds':12,'vmDraftMatchesRaw':True}
    verify_focused_cancel({**due_wait,'samples':4,'observations':[cancel_pending,due,due_pending,due_final]});tests+=1
    # Exact old VM publication is legal while raw moves into the due
    # state; it cannot subsequently regress after expiry is published.
    due_vm_old={**due,'vmDraftOriginal':True,'vmDraftMatchesKnownExpiry':False,'vmPublicationPhase':0,
        'vmMeasurementSeconds':None,'vmDraftMatchesRaw':False}
    verify_focused_cancel({**due_wait,'observations':[cancel_pending,due_vm_old,due_frozen,due_final]});tests+=1
    for altered in [
        {**due_repeat,'rawTimerBeforeDueOrNull':False},
        {**due_repeat,'rawLocalBeforeDueOrNull':False},
        {**due_repeat,'rawTimerAfterDueOrNull':False},
        {**due_repeat,'rawLocalAfterDueOrNull':False},
        {**due_repeat,'rawDraftOriginal':True,'rawDraftMatchesKnownExpiry':False,'rawExpiryProvedNow':False,
            'rawMeasurementSeconds':None,'vmDraftMatchesRaw':False},
        {**due_repeat,'knownExpirySeconds':9,'rawMeasurementSeconds':9,'vmMeasurementSeconds':9},
        {**due_pending,'rawMeasurementSeconds':9,'vmMeasurementSeconds':9},
        {**due_pending,'vmMeasurementSeconds':9,'vmDraftMatchesRaw':False},
        {**due_pending,'vmMeasurementSeconds':13,'vmDraftMatchesRaw':False},
        {**due_pending,'expiryPreviouslyKnown':False},
        {**due_pending,'rawMeasurementSeconds':True}]:
        bad={**due_wait,'samples':4,'observations':[cancel_pending,due,altered,due_final]}
        try:verify_focused_cancel(bad)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Post-expiry state or measurement regression admitted')
    lowered={**due_final,'rawMeasurementSeconds':9,'vmMeasurementSeconds':9}
    bad={**due_wait,'final':lowered,'observations':[cancel_pending,due,due_frozen,lowered]}
    try:verify_focused_cancel(bad)
    except (AssertionError,KeyError,TypeError):tests+=1
    else:raise AssertionError('Final measured rest below proven expiry admitted')
    frozen_unfocused={**cancel_settled,'elapsedMs':200,'actualOwnFocused':False,'simultaneouslyVerified':False}
    verify_focused_cancel({**cancel,'samples':3,'observations':[cancel_pending,frozen_unfocused,cancel_settled]});tests+=1
    for record,ix,changes in [
        (publication_wait,1,{'rawExactThirdMeasurement':False,'finalDraftFrozen':False}),
        (candidate_wait,1,{'vmFinalCandidateConsistent':False}),
        (candidate_wait,2,{'vmFinalCandidateConsistent':False}),
        (publication_wait,1,{'vmDraftOriginal':False,'vmExactFinalMeasurement':True,'vmPublicationPhase':2}),
        (due_wait,1,{'rawExpiryProvedNow':False}),
        (due_wait,1,{'rawDraftMatchesKnownExpiry':False}),
        (due_wait,1,{'knownExactExpiryDraft':False}),
        (due_wait,1,{'expiryDraftConsistent':False}),
        (due_wait,2,{'vmDraftMatchesKnownExpiry':False,'vmExactFinalMeasurement':True,'vmPublicationPhase':2}),
        (due_wait,2,{'knownExactExpiryDraft':False}),
        (due_wait,2,{'rawExpiryProvedNow':True}),
        (cancel,0,{'rawDraftOriginal':False,'rawExactThirdMeasurement':True,'vmDraftMatchesRaw':False}),
        (publication_wait,1,{'vmDraftMatchesFrozen':True}),
        (publication_wait,1,{'vmPublicationPhase':True}),
        (cancel,0,{'vmDraftMatchesRaw':False})]:
        bad=deepcopy(record);bad['observations'][ix].update(changes)
        try:verify_focused_cancel(bad)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Contradictory focused Cancel expiry/publication accepted')
    for sequence in [
        [cancel_pending,candidate,{**frozen_old,'elapsedMs':200},cancel_settled],
        [cancel_pending,due,{**cancel_pending,'elapsedMs':100,'knownExactExpiryDraft':True},due_final],
        [cancel_pending,frozen_unfocused,{**frozen_old,'elapsedMs':225},cancel_settled],
        [cancel_pending,due,{**same_due,'elapsedMs':200,'actualOwnFocused':False,'simultaneouslyVerified':False},due_final]]:
        bad={**cancel,'samples':len(sequence),'final':sequence[-1],'observations':sequence}
        try:verify_focused_cancel(bad)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Focused Cancel VM publication or frozen draft regressed')
    bad={**cancel,'samples':129,'observations':[cancel_pending]*128+[cancel_settled]}
    try:verify_focused_cancel(bad)
    except (AssertionError,KeyError,TypeError):tests+=1
    else:raise AssertionError('Unbounded focused Cancel receipt accepted')
    for key in cancel_hard:
        bad=deepcopy(cancel);bad['observations'][0][key]=False
        try:verify_focused_cancel(bad)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Changed focused cancel hard predicate polled')
    for key in cancel_terminal:
        bad=deepcopy(cancel);bad['final'][key]=False
        try:verify_focused_cancel(bad)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Focused cancel not simultaneously verified')
    for key,value in [(key,False) for key in cancel_top]+[('elapsedMs',5001),('elapsedMs',249),('samples',1),('unknown',True)]:
        bad=deepcopy(cancel);bad[key]=value
        try:verify_focused_cancel(bad)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Invalid focused cancel receipt accepted')
    for key,value in [('rawTimerBeforeNull',True),('rawTimerAfterNull',True),('rawTimerBeforePersistedNull',True),
        ('rawTimerAfterPersistedNull',True),('rawLocalBeforeNull',True),('rawTimerNull',True),('finalDraftFrozen',True)]:
        bad=deepcopy(cancel);bad['observations'][0][key]=value
        try:verify_focused_cancel(bad)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Malformed or contradictory raw timer bracket/freeze accepted')
    bad=deepcopy(bridged);bad['observations'][1]['finalDraftFrozen']=True
    try:verify_focused_cancel(bad)
    except (AssertionError,KeyError,TypeError):tests+=1
    else:raise AssertionError('Measured draft frozen from unbracketed sample')
    stale=deepcopy(cancel_settled);stale.update(elapsedMs=25,simultaneouslyVerified=False,actualOwnFocused=False)
    bad=deepcopy(cancel);bad['samples']=3;bad['observations'].insert(0,stale)
    try:verify_focused_cancel(bad)
    except (AssertionError,KeyError,TypeError):tests+=1
    else:raise AssertionError('Frozen null-bracketed draft regressed')
    bad=deepcopy(bridged);bad['observations'][1].update(rawTimerAfterNull=False,rawLocalAfterNull=False,rawTimerAfterPersistedNull=False)
    # Build a clear-after-local transition followed by an earlier raw
    # expected timer, which must be rejected rather than polled.
    earlier={**cancel_pending,'elapsedMs':125}
    bad=deepcopy(bridged);bad['observations'].insert(2,earlier);bad['samples']=4
    try:verify_focused_cancel(bad)
    except (AssertionError,KeyError,TypeError):tests+=1
    else:raise AssertionError('Actual local timer reappeared after clear observation')
    bad=deepcopy(cancel);bad['samples']=3;intermediate=deepcopy(cancel_pending);intermediate.update(rawTimerNull=True,elapsedMs=25)
    bad['observations'].insert(0,intermediate)
    try:verify_focused_cancel(bad)
    except (AssertionError,KeyError,TypeError):tests+=1
    else:raise AssertionError('Raw timer reappeared after null')
    bad=deepcopy(cancel);bad['samples']=3;intermediate=deepcopy(cancel_pending);intermediate.update(vmTimerNull=True,elapsedMs=25)
    bad['observations'].insert(0,intermediate)
    try:verify_focused_cancel(bad)
    except (AssertionError,KeyError,TypeError):tests+=1
    else:raise AssertionError('VM timer reappeared after null')
    # Ordinary scoped typed fields must observe stable actual clear,
    # not a synchronous old false/false while the keyboard request is queued.
    typed_flags={'sameActedEditableAndRoot','sameNativeActivityRootTokenWindow','preActionWholeRawVmOriginAndSource','exactWholeRawVmEditOnly',
        'sameOwnerCaptureTimelineDefaultQueue','strictOriginalFieldPathGeometryRole','actualUniqueInputFocusOrAbsent',
        'freshActualImeWindowInsetsMetadata','finalClearKeyReproved','oneBackMaximum','noAdditionalNavigation'}
    typed={**dict.fromkeys(typed_flags,True),'beforeFocusOnActedField':True,'afterFocusOnActedField':True,
        'beforeBoundImeShown':True,'beforeNoInputFocus':False,'afterNoInputFocus':False,'beforeImeWindowCount':1,'beforeImeIdPresent':True,
        'afterImeWindowCount':0,'afterImeIdPresent':False,'afterImeWindowShown':False,'afterImeInsetsShown':False,
        'stableClearMs':500,'stableClearObservations':3,'elapsedMs':800}
    typed_ime={'ordinaryTypedImeStability':typed,'elapsedMs':800,'stage':'verified','mode':'one-back-key',
        'beforeImeWindow':True,'beforeImeInsets':True,'keyAttempted':True,'keyInjected':True,
        **dict.fromkeys(('imeWindowAbsent','imeInsetsAbsent','sameOwnedWindowAndTimer','exactVisibleValueAfter','exactDraftValueBeforeAndAfter'),True)}
    verify_ordinary_typed_ime(typed_ime);tests+=1
    clear_typed=deepcopy(typed_ime);clear_typed.update(mode='already-clear',beforeImeWindow=False,beforeImeInsets=False,keyAttempted=False,keyInjected=None)
    clear_typed['ordinaryTypedImeStability'].update(beforeFocusOnActedField=False,afterFocusOnActedField=False,beforeBoundImeShown=False,
        beforeNoInputFocus=True,afterNoInputFocus=True,beforeImeWindowCount=0,beforeImeIdPresent=False)
    verify_ordinary_typed_ime(clear_typed);tests+=1
    back_no_focus=deepcopy(typed_ime);back_no_focus['ordinaryTypedImeStability'].update(afterFocusOnActedField=False,afterNoInputFocus=True)
    verify_ordinary_typed_ime(back_no_focus);tests+=1
    for k,v in [(k,False) for k in typed_flags]+[('stableClearMs',24),('stableClearMs',499),('stableClearMs',801),('stableClearMs',True),
        ('stableClearObservations',1),('stableClearObservations',2),('stableClearObservations',129),
        ('elapsedMs',5001),('elapsedMs',799),('beforeBoundImeShown',False),('beforeFocusOnActedField',False),('afterFocusOnActedField',None),
        ('beforeNoInputFocus',True),('afterNoInputFocus',True),('beforeImeWindowCount',0),('beforeImeWindowCount',2),('beforeImeWindowCount',True),
        ('beforeImeIdPresent',False),('afterImeWindowCount',1),('afterImeWindowCount',False),('afterImeIdPresent',True),
        ('afterImeWindowShown',True),('afterImeInsetsShown',True),('unknown',True)]:
        bad=deepcopy(typed_ime);bad['ordinaryTypedImeStability'][k]=v
        try:verify_ordinary_typed_ime(bad)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Incorrect ordinary bound typed IME proof accepted')
    for k,v in [('afterFocusOnActedField',True),('beforeFocusOnActedField',True),('beforeBoundImeShown',True),('beforeNoInputFocus',False),('afterNoInputFocus',False),
        ('beforeImeWindowCount',1),('beforeImeIdPresent',True),('stableClearMs',24)]:
        bad=deepcopy(clear_typed);bad['ordinaryTypedImeStability'][k]=v
        try:verify_ordinary_typed_ime(bad)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Premature focused ordinary IME clear accepted')
    for k,v in [('keyInjected',None),('keyAttempted',False),('beforeImeInsets',False),('beforeImeWindow',False),('mode','already-clear'),('imeWindowAbsent',False)]:
        bad=deepcopy(typed_ime);bad[k]=v
        try:verify_ordinary_typed_ime(bad)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Ordinary typed IME action mismatch accepted')
    relocated=[new[0],new[1]-10,new[2],new[3]-10]
    viewport_geometry={'rootBounds':root,'listBounds':[0,vp[1],320,350],'fieldBounds':relocated,'labelBounds':relocated,
        'pinBounds':[100,100,180,150],'marginPx':4,'imeBounds':[0,354,320,root[3]]}
    shown_geometry={**viewport_geometry,**dict.fromkeys(('bothImeShown','sameBoundNative','uniqueOwnedImeAndWindow','higherClear'),True),
        'nativeBounds':root,'ownBounds':root,'elapsedMs':400}
    # The current exact ROW1 navigation can succeed without any swipe, or
    # via up to three real safe gestures under the separate actual deadline.
    row_geometry={'present':True,'edge':'INTERIOR','labelBounds':[34,400,286,504],
        'actionBounds':[34,400,286,504],'listBounds':[0,208,320,616],'marginPx':4,'stableMs':300}
    owned_attempt={**dict.fromkeys(('sameOwner','sameCapture','screenSession','resumed','focused','decorReady'),True),
        'lifecycle':'RESUMED','decorBounds':[0,0,320,640],'localSecondRowBudgetMs':10000}
    reached={**owned_attempt,'slot':1,'kind':'ROW_REACHED','elapsedMs':400,'swipes':0,'row':row_geometry}
    settling={**owned_attempt,'slot':0,'kind':'ROW_SETTLING','elapsedMs':50,'swipes':0,'row':{**row_geometry,'stableMs':0}}
    zero_nav={'mode':'LOCAL_PHYSICAL_SECOND_ROW_NAVIGATION','navigationOnly':True,'expectedRow':1,'budgetMs':10000,
        'maxSlots':7,'maxSwipes':3,'reserveMsPerStep':80,'startElapsedMs':1000,'deadlineElapsedMs':11000,'finishElapsedMs':1450,
        'elapsedMs':450,'density':1,'actualSwipes':0,'interiorSwipes':0,'readinessSlots':1,'reached':True,
        'attempts':[settling,reached]}
    verify_local_second_row_navigation(zero_nav);tests+=1
    reverse={'mode':'LOCAL_PHYSICAL_ADD_AFTER_REMOVE_TERMINAL_REVERSE',
        **dict.fromkeys(('sameCompleteFreshOwnedRootList','sameActualBackwardOnlyInBoth','sameFreshTerminalMarkers',
        'exactTargetAbsentInBoth','sameRemovalTimerAndRawVmTwoRows','actualOwnerGenerationAndImeClear','actualOneReverseGesture',
        'actualFullUniqueTargetAfterReverse','actualMovementAndStable','noFurtherInputAfterReverse'),True),
        'saveAction':[34,400,286,480],'saveLabel':[50,420,260,460],'discardLabel':[34,500,286,550],
        'listBounds':[0,208,320,616],'safeBounds':[54,232,266,584],'density':1,'slot':1,'actualX':160,'fromY':302,'toY':513,
        'steps':24,'minimumTravelPx':96,'reserveMs':960,'budgetMs':5000,'maxSlots':7,'actualGestureMs':650,
        'gestureEndedElapsedMs':1400,'swipesAtReverse':2,'physicalRevealCountAtReverse':8,'physicalRevealCountAtCompletion':8,
        'swipesAtCompletion':2,'targetBounds':[34,280,155,340],'labelBounds':[48,295,140,325],'stableMs':300,'completedElapsedMs':2200}
    reverse_ob={'slot':2,'elapsedMs':1750,'sameActualRootListNativeScope':True,'knownMarkersMovedDown':False,
        'targetAppeared':True,'positiveMovement':True,'targetBounds':reverse['targetBounds'],'labelBounds':reverse['labelBounds'],
        'fullTarget':True,'stableMs':0}
    reverse['observations']=[reverse_ob,{**reverse_ob,'slot':3,'elapsedMs':2100,'stableMs':300}]
    reverse_buttons=[{'kind':'REMOVE_LAST',**dict.fromkeys(('physicalTap','viewportRequired','min48Required','sameFreshPathsAndGeometry'),True)},
        {'kind':'ADD_SET',**dict.fromkeys(('physicalTap','viewportRequired','min48Required','sameFreshPathsAndGeometry'),True),
        'actionBounds':reverse['targetBounds'],'labelBounds':reverse['labelBounds']}]
    verify_physical_terminal_add_reverse(reverse,reverse_buttons);tests+=1
    reverse_bads=[]
    for key in ('sameCompleteFreshOwnedRootList','sameActualBackwardOnlyInBoth','sameFreshTerminalMarkers','exactTargetAbsentInBoth',
        'sameRemovalTimerAndRawVmTwoRows','actualOwnerGenerationAndImeClear','actualOneReverseGesture','actualFullUniqueTargetAfterReverse',
        'actualMovementAndStable','noFurtherInputAfterReverse'):
        bad=deepcopy(reverse);bad[key]=False;reverse_bads.append((bad,reverse_buttons))
    for key,value in [('mode','ACCESSIBILITY'),('fromY',513),('toY',302),('steps',32),('budgetMs',10000),('maxSlots',8),
        ('reserveMs',900),('swipesAtCompletion',3),('physicalRevealCountAtCompletion',9),('completedElapsedMs',5000),
        ('actualGestureMs',0),('slot',5),('saveAction',[34,400,286,630]),('discardLabel',[34,300,286,350]),('stableMs',199),
        ('targetBounds',[34,190,155,250]),('unknown',True)]:
        bad=deepcopy(reverse);bad[key]=value;reverse_bads.append((bad,reverse_buttons))
    for key,value in [('fullTarget',False),('positiveMovement',False),('targetAppeared',False),('sameActualRootListNativeScope',False),
        ('stableMs',199),('elapsedMs',1900),('slot',2),('targetBounds',[34,279,155,340])]:
        bad=deepcopy(reverse);bad['observations'][-1][key]=value;reverse_bads.append((bad,reverse_buttons))
    for key in ('sameActualBackwardOnlyInBoth','observations','physicalRevealCountAtCompletion','actualOneReverseGesture'):
        bad=deepcopy(reverse);del bad[key];reverse_bads.append((bad,reverse_buttons))
    bad_buttons=deepcopy(reverse_buttons);bad_buttons[1]['physicalTap']=False;reverse_bads.append((reverse,bad_buttons))
    bad_buttons=deepcopy(reverse_buttons);bad_buttons[1]['actionBounds']=[34,284,155,344];reverse_bads.append((reverse,bad_buttons))
    reverse_bads.append((reverse,[reverse_buttons[1],reverse_buttons[0]]))
    for bad,buttons in reverse_bads:
        try:verify_physical_terminal_add_reverse(bad,buttons)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Physical terminal reverse accepted without exact actual route/stability/tap')
    swipe={**owned_attempt,**dict.fromkeys(('startEndClear','higherWindowClear','dismissibleOverlayClear','sameFreshWindowAndGeometry'),True),
        'slot':0,'kind':'SWIPE_CANDIDATE','elapsedMs':100,'swipes':0,'derivedGap':False,'steps':32,
        'nominalGestureMs':160,'measuredReserveMs':2560,'remainingBeforeGestureMs':9900,'actualGestureMs':2310,
        'actualX':160,'fromY':496,'toY':337,'travelPx':159,'minimumTravelPx':96,
        'safeBounds':[54,232,266,584],'listBounds':[0,208,320,616]}
    three_nav=deepcopy(zero_nav);three_nav.update(finishElapsedMs=8100,elapsedMs=7100,actualSwipes=3,interiorSwipes=3,readinessSlots=1,
        attempts=[swipe,{**swipe,'slot':1,'elapsedMs':2800,'swipes':1,'remainingBeforeGestureMs':7200,'actualGestureMs':1442},
            {**swipe,'slot':2,'elapsedMs':5000,'swipes':2,'remainingBeforeGestureMs':5000,'steps':16,'nominalGestureMs':80,
             'measuredReserveMs':1280,'actualGestureMs':900,'fromY':468,'toY':420,'travelPx':48,'minimumTravelPx':48},
            {**settling,'slot':3,'elapsedMs':6500,'swipes':3},{**reached,'slot':4,'elapsedMs':6900,'swipes':3}])
    verify_local_second_row_navigation(three_nav);tests+=1
    nav_bads=[]
    for key,value in [('expectedRow',0),('expectedRow',2),('budgetMs',5000),('budgetMs',10001),('maxSlots',8),('maxSwipes',4),
        ('reserveMsPerStep',60),('elapsedMs',10000),('finishElapsedMs',11000),('deadlineElapsedMs',12000),('actualSwipes',4),
        ('interiorSwipes',2),('readinessSlots',2),('reached',False),('navigationOnly',False),('mode','OTHER'),('unknown',True)]:
        bad=deepcopy(three_nav);bad[key]=value;nav_bads.append(bad)
    for key in zero_nav:
        bad=deepcopy(zero_nav);del bad[key];nav_bads.append(bad)
    for key,value in [('localSecondRowBudgetMs',5000),('swipes',1),('kind','ACCESSIBILITY_CANDIDATE'),('derivedGap',True),('steps',48),
        ('measuredReserveMs',1280),('remainingBeforeGestureMs',2859),('actualGestureMs',None),('actualGestureMs',2600),
        ('higherWindowClear',False),('startEndClear',False),('sameOwner',False),('sameCapture',False),('focused',False),
        ('travelPx',1),('actualX',320),('fromY',640)]:
        bad=deepcopy(three_nav);bad['attempts'][0][key]=value;nav_bads.append(bad)
    for key,value in [('stableMs',199),('edge','BOTTOM'),('marginPx',3),('present',False),
        ('actionBounds',[34,519,286,630]),('labelBounds',[34,400,286,615])]:
        bad=deepcopy(three_nav);bad['attempts'][-1]['row'][key]=value;nav_bads.append(bad)
    bad=deepcopy(three_nav);bad['attempts'][3]['row']['actionBounds']=[34,401,286,505];nav_bads.append(bad)
    bad=deepcopy(three_nav);del bad['attempts'][3]['row'];nav_bads.append(bad)
    bad=deepcopy(three_nav);bad['attempts'][3]['row']['stableMs']=301;nav_bads.append(bad)
    for path,key,value in [(1,'slot',0),(1,'elapsedMs',2600),(4,'elapsedMs',6501),(4,'kind','ROW_SETTLING'),(4,'focused',False)]:
        bad=deepcopy(three_nav);bad['attempts'][path][key]=value;nav_bads.append(bad)
    # A rejected candidate with no real injection cannot masquerade as
    # an actual successful swipe, nor grant a fourth gesture.
    bad=deepcopy(three_nav);del bad['attempts'][0]['actualGestureMs'];nav_bads.append(bad)
    bad=deepcopy(three_nav);bad['attempts'].insert(3,{**swipe,'slot':3,'swipes':3});bad.update(actualSwipes=4,interiorSwipes=4);nav_bads.append(bad)
    for bad in nav_bads:
        try:verify_local_second_row_navigation(bad)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Physical second-row navigation accepted without original bounded actual proof')
    physical_input={**dict.fromkeys(PHYSICAL_FIRST_INPUT_FLAGS,True),'field':'THIRD_LOAD','mode':'immediate-passive-child',
        'parentRect':relocated,'labelRect':relocated,'physicalFirstLoadBinding':{**dict.fromkeys(PHYSICAL_FIRST_BINDING_FLAGS,True),
            'mode':'PHYSICAL_FIRST_LOAD14','physicalTapElapsedMs':400,'density':1,'preTapRootBounds':root,'preTapListBounds':vp,
            'preTapFieldBounds':new,'readbackFieldBounds':relocated,'readbackLabelBounds':relocated,'readbackMode':'immediate-passive-child',
            'focusReadyGeometry':shown_geometry,'armedGeometry':{**shown_geometry,'elapsedMs':900},
            'armedLabelMode':'immediate-passive-child','armedPassiveActions':selection_proof,
            'readbackElapsedMs':400,'readbackGeometry':viewport_geometry,
            'readbackPassiveActions':selection_proof,'priorLoad14Verified':False}}
    physical_ime=deepcopy(typed_ime);pm=physical_ime['ordinaryTypedImeStability']
    pm['sameRetainedOriginalFieldPathAndCurrentGeometryRole']=pm.pop('strictOriginalFieldPathGeometryRole')
    pm['physicalImeViewport']={'before':deepcopy(viewport_geometry),'after':{**viewport_geometry,'listBounds':vp,'imeBounds':None}}
    physical_back={**dict.fromkeys(PHYSICAL_FIRST_BACK_FLAGS,True),'mode':'PHYSICAL_FIRST_LOAD14','imeDismissal':physical_ime}
    verify_physical_first_load(physical_input,physical_back);tests+=1
    direct_physical=deepcopy(physical_input);direct_physical['mode']='same-node';direct_physical['physicalFirstLoadBinding'].update(
        readbackMode='same-node',readbackPassiveActions=None,armedLabelMode='same-node',armedPassiveActions=None)
    verify_physical_first_load(direct_physical,physical_back);tests+=1
    reps_physical=deepcopy(physical_input);reps_physical['field']='THIRD_REPS'
    reps_binding=reps_physical.pop('physicalFirstLoadBinding');reps_physical['physicalFirstRepsBinding']=reps_binding
    reps_binding['exactVisible10AndWholeRawVmEditReadback']=reps_binding.pop('exactVisible14AndWholeRawVmEditReadback')
    reps_binding.update(mode='PHYSICAL_FIRST_REPS10',priorLoad14Verified=True)
    reps_back={**deepcopy(physical_back),'mode':'PHYSICAL_FIRST_REPS10'}
    verify_physical_first_load(reps_physical,reps_back,reps=True);tests+=1
    for candidate,back_candidate,reps in [(reps_physical,physical_back,True),(physical_input,reps_back,False),
        (physical_input,physical_back,True),(reps_physical,reps_back,False)]:
        try:verify_physical_first_load(candidate,back_candidate,reps=reps)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Cross-mode physical numeric proof accepted')
    for key,value in [('priorLoad14Verified',False),('exactVisible10AndWholeRawVmEditReadback',False),('mode','PHYSICAL_FIRST_LOAD14')]:
        bad=deepcopy(reps_physical);bad['physicalFirstRepsBinding'][key]=value
        try:verify_physical_first_load(bad,reps_back,reps=True)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Physical reps accepted without exact prior load and scoped edit')
    physical_bads=[]
    for key in PHYSICAL_FIRST_INPUT_FLAGS:
        bad=deepcopy(physical_input);bad[key]=False;physical_bads.append((bad,physical_back))
    for key in PHYSICAL_FIRST_BINDING_FLAGS:
        bad=deepcopy(physical_input);bad['physicalFirstLoadBinding'][key]=False;physical_bads.append((bad,physical_back))
    for key,value in [('mode','CORRECTION_501_TO_14'),('physicalTapElapsedMs',5001),('density',0),('preTapListBounds',[0,0,1,1]),
        ('readbackLabelBounds',[new[0]+1,new[1],new[2],new[3]]),('readbackMode','unknown'),('readbackPassiveActions',None),
        ('readbackElapsedMs',5001),('readbackGeometry',{'rootBounds':root,'listBounds':vp,'imeBounds':new}),
        ('focusReadyGeometry',None),('armedGeometry',None),('armedLabelMode','same-node'),('armedPassiveActions',None),('unexpected',True)]:
        bad=deepcopy(physical_input);bad['physicalFirstLoadBinding'][key]=value;physical_bads.append((bad,physical_back))
    for phase in ('focusReadyGeometry','armedGeometry'):
        for key,value in [('bothImeShown',False),('sameBoundNative',False),('uniqueOwnedImeAndWindow',False),('higherClear',False),
            ('nativeBounds',[0,0,1,1]),('ownBounds',[0,0,1,1]),('listBounds',[0,0,1,1]),('imeBounds',new),
            ('fieldBounds',[new[0]+1,new[1],new[2],new[3]]),('labelBounds',[new[0],new[1],new[2]-1,new[3]]),
            ('elapsedMs',5000),('elapsedMs',True),('unexpected',True)]:
            bad=deepcopy(physical_input);bad['physicalFirstLoadBinding'][phase][key]=value;physical_bads.append((bad,physical_back))
    late_ready=deepcopy(physical_input);late_ready['physicalFirstLoadBinding']['focusReadyGeometry']['elapsedMs']=901;physical_bads.append((late_ready,physical_back))
    # No actual IME overlap, no changed horizontal/size, no pin hidden,
    # no false 4dp margin or receipt-only assertions of geometry.
    for phase in ('focusReadyGeometry','armedGeometry','readbackGeometry'):
        for key,value in [('marginPx',3),('marginPx',True),('pinBounds',[100,350,180,390]),('pinBounds',[100,100,100,150]),
            ('listBounds',[0,vp[1],320,351]),('imeBounds',[0,352,320,root[3]]),
            ('fieldBounds',[relocated[0],relocated[1],relocated[2],relocated[3]-1])]:
            bad=deepcopy(physical_input);bad['physicalFirstLoadBinding'][phase][key]=value;physical_bads.append((bad,physical_back))
        bad=deepcopy(physical_input);del bad['physicalFirstLoadBinding'][phase]['pinBounds'];physical_bads.append((bad,physical_back))
    for phase in ('before','after'):
        for key,value in [('marginPx',3),('pinBounds',[100,350,180,390]),('fieldBounds',[relocated[0]-1,relocated[1],relocated[2]-1,relocated[3]])]:
            bad=deepcopy(physical_back);bad['imeDismissal']['ordinaryTypedImeStability']['physicalImeViewport'][phase][key]=value;physical_bads.append((physical_input,bad))
    bad=deepcopy(physical_back);bad['imeDismissal']['ordinaryTypedImeStability']['physicalImeViewport']['after']['imeBounds']=viewport_geometry['imeBounds'];physical_bads.append((physical_input,bad))
    bad=deepcopy(physical_back);del bad['imeDismissal']['ordinaryTypedImeStability']['physicalImeViewport'];physical_bads.append((physical_input,bad))
    bad=deepcopy(physical_back);bad['imeDismissal']['ordinaryTypedImeStability']['sameRetainedOriginalFieldPathAndCurrentGeometryRole']=False;physical_bads.append((physical_input,bad))
    bad=deepcopy(physical_input);bad['physicalFirstLoadBinding']['priorLoad14Verified']=True;physical_bads.append((bad,physical_back))
    for key in PHYSICAL_FIRST_BACK_FLAGS:
        bad=deepcopy(physical_back);bad[key]=False;physical_bads.append((physical_input,bad))
    for key,value in [('mode','INITIAL_INVALID_501'),('imeDismissal',None),('unknown',True)]:
        bad=deepcopy(physical_back);bad[key]=value;physical_bads.append((physical_input,bad))
    bad=deepcopy(physical_input);bad['field']='THIRD_REPS';physical_bads.append((bad,physical_back))
    bad=deepcopy(physical_input);del bad['physicalFirstLoadBinding'];physical_bads.append((bad,physical_back))
    for bad_input,bad_back in physical_bads:
        try:verify_physical_first_load(bad_input,bad_back)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Physical first14 accepted without exact bound input/readback/Back scope')
    # The scoped Back consumes the same retained 501 source. No extra
    # key in already-clear mode; no handle exception in the clear phase.
    back_flags={'sameRetainedSourceBeforeAndAfter','currentReciprocalOwnedPaths','exact501AndWholeRawVmDraftQueue',
        'sameNativeActivityAnd45Timeline','inputFocusRequiredWhenShown','noAlternateInputFocusAfter','exactCurrentLabelSource',
        'strictClearAfterNoHigherException','sameAcceptedReadbackHandleOrAbsentBefore','oneBackMaximum',
        'afterImeClear','clearAfterHigherWindowAbsent','wholeFinalKeyRefreshedAfterHigher','finalScopeAndNativeImeWindowsReproved'}
    back={**dict.fromkeys(back_flags,True),'beforeImeShown':True,'beforeFocusPresent':True,'afterFocusPresent':False,
        'keyAttempted':True,'keyInjected':True,'elapsedMs':600,'beforeBounds':new,'beforeListBounds':vp,'beforeRootBounds':root,
        'afterBounds':new,'afterListBounds':vp,'afterRootBounds':root,'beforePathChangedFromTap':False,
        'afterPathChangedFromTap':False,'higherBeforeBack':region}
    ime_back={'elapsedMs':600,'keyAttempted':True,'keyInjected':True,'beforeImeWindow':True,'beforeImeInsets':True,'mode':'one-back-key'}
    verify_local_invalid_load_back(back,invalid,drag,ime_back);tests+=1
    handle_back={**back,'higherBeforeBack':region_handle,'beforePathChangedFromTap':True,'afterPathChangedFromTap':True}
    verify_local_invalid_load_back(handle_back,reflow,drag,ime_back);tests+=1
    already_clear={**back,'beforeImeShown':False,'beforeFocusPresent':False,'keyAttempted':False,'keyInjected':None,'higherBeforeBack':None}
    ime_clear={**ime_back,'keyAttempted':False,'keyInjected':None,'beforeImeWindow':False,'beforeImeInsets':False,'mode':'already-clear'}
    verify_local_invalid_load_back(already_clear,invalid,drag,ime_clear);tests+=1
    for k,v in [(k,False) for k in back_flags]+[
        ('beforeFocusPresent',False),('keyAttempted',False),('keyInjected',None),('elapsedMs',5001),
        ('beforeBounds',[34,188,155,258]),('afterBounds',[34,231,155,270]),('afterListBounds',[0,232,320,483]),
        ('beforeRootBounds',[0,208,300,483]),('higherBeforeBack',None),('higherBeforeBack',region_handle),('unknown',True)]:
        bad=deepcopy(back);bad[k]=v
        try:verify_local_invalid_load_back(bad,invalid,drag,ime_back)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Incorrect retained local Back accepted')
    for k,v in [('keyAttempted',True),('keyInjected',True),('higherBeforeBack',region),('beforeImeShown',True)]:
        bad=deepcopy(already_clear);bad[k]=v
        try:verify_local_invalid_load_back(bad,invalid,drag,ime_clear)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Extra Back or clear-IME popup allowance accepted')
    correction=deepcopy(invalid);correction['exact14SourceReadback']=correction.pop('exact501SourceReadback')
    del correction['focusViewportDiscardCount'];del correction['focusViewportDiscards']
    del correction['focusRefreshRecoveryCount'];del correction['focusRefreshRecoveries']
    stale_proof=dict.fromkeys(CORRECTION_STALE_READBACK_PROOF,True)
    stale_receipt={**dict.fromkeys(CORRECTION_STALE_READBACK_FLAGS,True),'mode':'CORRECTION_501_TO_14_POST_ACTION',
        'discardAt':'READBACK','priorReadyStage':'ARMED','proof':stale_proof,'discardElapsedMs':40,
        'completedPairElapsedMs':correction['readbackElapsedMs']}
    stale_correction={**deepcopy(correction),'correctionStaleReadbackDiscard':stale_receipt}
    verify_local_invalid_load_input(stale_correction,drag,correction=True);tests+=1
    fresh_stale=deepcopy(stale_correction);fresh_stale['correctionStaleReadbackDiscard']['discardAt']='FRESH_READBACK'
    verify_local_invalid_load_input(fresh_stale,drag,correction=True);tests+=1
    stale_bads=[]
    for key in CORRECTION_STALE_READBACK_PROOF:
        for value in (False,1,None):
            bad=deepcopy(stale_correction);bad['correctionStaleReadbackDiscard']['proof'][key]=value;stale_bads.append(bad)
        bad=deepcopy(stale_correction);del bad['correctionStaleReadbackDiscard']['proof'][key];stale_bads.append(bad)
    for key in CORRECTION_STALE_READBACK_FLAGS:
        for value in (False,1,None):
            bad=deepcopy(stale_correction);bad['correctionStaleReadbackDiscard'][key]=value;stale_bads.append(bad)
        bad=deepcopy(stale_correction);del bad['correctionStaleReadbackDiscard'][key];stale_bads.append(bad)
    for key,value in [('mode','INITIAL_INVALID_501_POST_ACTION'),('discardAt','ARMED'),('discardAt','FINAL'),
        ('discardAt','FOCUS'),('discardAt',None),('priorReadyStage','FOCUS'),('priorReadyStage','FINAL'),('priorReadyStage',None),
        ('proof',{}),('proof',None),('discardElapsedMs',-1),('discardElapsedMs',True),('discardElapsedMs',100),('discardElapsedMs',5000),
        ('completedPairElapsedMs',99),('completedPairElapsedMs',5001),('completedPairElapsedMs',True),('unknown',True)]:
        bad=deepcopy(stale_correction);bad['correctionStaleReadbackDiscard'][key]=value;stale_bads.append(bad)
    for key in ('mode','discardAt','priorReadyStage','proof','discardElapsedMs','completedPairElapsedMs'):
        bad=deepcopy(stale_correction);del bad['correctionStaleReadbackDiscard'][key];stale_bads.append(bad)
    bad=deepcopy(stale_correction);bad['correctionStaleReadbackDiscard']['proof']['unknown']=True;stale_bads.append(bad)
    for key,value in [('readbackNullChildDiscard',readback_null),('readbackPassiveDiscard',readback_passive),
        ('exact14SourceReadback',False),('oneActualSetText',False),('noAdditionalNavigation',False),('readbackElapsedMs',5001)]:
        bad=deepcopy(stale_correction);bad[key]=value;stale_bads.append(bad)
    for value in (None,[],{},[stale_receipt,stale_receipt]):
        bad=deepcopy(stale_correction);bad['correctionStaleReadbackDiscard']=value;stale_bads.append(bad)
    for bad in stale_bads:
        try:verify_local_invalid_load_input(bad,drag,correction=True)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Correction stale readback accepted without exact sole text mismatch and completed pair')
    wrong_stale_initial={**deepcopy(invalid),'correctionStaleReadbackDiscard':stale_receipt}
    try:verify_local_invalid_load_input(wrong_stale_initial,drag)
    except (AssertionError,KeyError,TypeError):tests+=1
    else:raise AssertionError('Correction stale readback discard accepted for initial501')
    bad_correction=deepcopy(correction)
    wrong_passive_correction=deepcopy(correction);wrong_passive_correction['readbackPassiveDiscard']=readback_passive
    try:verify_local_invalid_load_input(wrong_passive_correction,drag,correction=True)
    except (AssertionError,KeyError,TypeError):tests+=1
    else:raise AssertionError('Initial501 passive readback discard accepted for correction input')
    wrong_readback_correction=deepcopy(correction);wrong_readback_correction['readbackNullChildDiscard']=readback_null
    try:verify_local_invalid_load_input(wrong_readback_correction,drag,correction=True)
    except (AssertionError,KeyError,TypeError):tests+=1
    else:raise AssertionError('Initial501 readback discard accepted for correction input')
    wrong_final_correction=deepcopy(correction)
    wrong_final_correction.update(finalViewportDiscardCount=1,finalViewportDiscard=final_only)
    try:verify_local_invalid_load_input(wrong_final_correction,drag,correction=True)
    except (AssertionError,KeyError,TypeError):tests+=1
    else:raise AssertionError('Initial FINAL viewport proof accepted for correction input')
    bad_correction.update(focusDismissalDiscardCount=1,focusDismissalDiscards=[dismissal])
    try:verify_local_invalid_load_input(bad_correction,drag,correction=True)
    except (AssertionError,KeyError,TypeError):tests+=1
    else:raise AssertionError('Initial INVALID dismissal extension accepted in correction input')
    correction_back=deepcopy(back);correction_back['exact14AndWholeRawVmDraftQueue']=correction_back.pop('exact501AndWholeRawVmDraftQueue')
    correction_back.update(stableClearMs=500,stableClearObservations=3,noKeyRequiresActualNoFocus=True,actualBothImeClearFinal=True)
    refusal_keys={'actualRefusalAndErrorDismissed','priorPhysical501InputAndBack','exactUnsubmittedRawVm501AndRepsTen',
        'sameOwnerCaptureTimeline45','rawVmDefaultTenAndEmptyQueue'}
    physical_flags={'onePhysicalTap','sameFreshCurrentRootListField','actualRefusalBeforeTap','exact501PreTapWholeRawVm',
        'actualBothImeClear','strictFullHigherClear','physicalDeadlineMet','noExtraPhysicalReveal'}
    correction_report={'localInvalidRefusal':dict.fromkeys(refusal_keys,True),'localLoadCorrectionPhysical':{
        **dict.fromkeys(physical_flags,True),'elapsedMs':correction['physicalTapElapsedMs'],'density':drag['density'],
        'rootBounds':root,'listBounds':vp,'fieldBounds':new,'physicalRevealCountBefore':1,'physicalRevealCountAtTap':1,
        'accessibilityCountBeforeOrdinaryReveal':7,'accessibilityCountAtTap':8},
        'localInvalidLoadReveal':drag,'localPhysicalRevealCount':1,'localAccessibilityActionCount':9,
        'localInvalidLoadInput':invalid,'localInvalidLoadBack':back,'localLoadCorrectionInput':correction,
        'localLoadCorrectionBack':correction_back}
    correction_field={'parentRect':new,'imeDismissal':ime_back}
    verify_local_load_correction(correction_report,correction_field);tests+=1
    passive_physical={**dict.fromkeys(PASSIVE_CORRECTION_PHYSICAL_FLAGS,True),'mode':'CORRECTION_501_TO_14',
        'labelBounds':new,'parentBounds':new,'passiveActions':deepcopy(selection_proof)}
    continuity={**dict.fromkeys(PASSIVE_CORRECTION_INPUT_FLAGS,True),'mode':'CORRECTION_501_TO_14',
        'firstObservedLabelMode':'passive','armedLabelMode':correction['armedLabelMode'],'readbackLabelMode':correction['readbackLabelMode']}
    passive_report=deepcopy(correction_report)
    passive_report['localLoadCorrectionPhysical']['passiveCorrectionPreTap']=passive_physical
    passive_report['localLoadCorrectionInput']['correctionPassiveLabelContinuity']=continuity
    verify_local_load_correction(passive_report,correction_field);tests+=1
    natural_transition=deepcopy(passive_report)
    natural_transition['localLoadCorrectionInput']['correctionPassiveLabelContinuity']['firstObservedLabelMode']='direct'
    verify_local_load_correction(natural_transition,correction_field);tests+=1
    passive_bads=[]
    for k in PASSIVE_CORRECTION_PHYSICAL_FLAGS:
        bad=deepcopy(passive_report);bad['localLoadCorrectionPhysical']['passiveCorrectionPreTap'][k]=False;passive_bads.append(bad)
    for k in PASSIVE_CORRECTION_INPUT_FLAGS:
        bad=deepcopy(passive_report);bad['localLoadCorrectionInput']['correctionPassiveLabelContinuity'][k]=False;passive_bads.append(bad)
    for k,val in [('mode','INVALID'),('labelBounds',[new[0]+1,new[1],new[2],new[3]]),('parentBounds',[new[0],new[1],new[2]-1,new[3]]),
        ('passiveActions',None),('unexpected',True)]:
        bad=deepcopy(passive_report);bad['localLoadCorrectionPhysical']['passiveCorrectionPreTap'][k]=val;passive_bads.append(bad)
    for k,val in [('mode','INVALID'),('firstObservedLabelMode','unknown'),('armedLabelMode','direct' if continuity['armedLabelMode']=='passive' else 'passive'),
        ('readbackLabelMode','direct' if continuity['readbackLabelMode']=='passive' else 'passive'),('unexpected',True)]:
        bad=deepcopy(passive_report);bad['localLoadCorrectionInput']['correctionPassiveLabelContinuity'][k]=val;passive_bads.append(bad)
    for k,val in [('exactDescriptionOnly',False),('fakeDescriptionClass',False),('leaf',False),('inputFocusable',True),
        ('inputFocusActionAdvertised',True),('unexpectedActionCount',1),('forbiddenSetText',True),('forbiddenClickOrLongClick',True),
        ('forbiddenClipboard',True),('forbiddenDismiss',True),('forbiddenScroll',True),('uniqueActionIds',False)]:
        bad=deepcopy(passive_report);bad['localLoadCorrectionPhysical']['passiveCorrectionPreTap']['passiveActions'][k]=val;passive_bads.append(bad)
    for receipt,key in [('localLoadCorrectionPhysical','passiveCorrectionPreTap'),('localLoadCorrectionInput','correctionPassiveLabelContinuity')]:
        bad=deepcopy(passive_report);del bad[receipt][key];passive_bads.append(bad)
        bad=deepcopy(passive_report);bad[receipt][key]=None;passive_bads.append(bad)
    for bad in passive_bads:
        try:verify_local_load_correction(bad,correction_field)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Incomplete/cross-mode passive correction identity or continuity accepted')
    wrong_mode=deepcopy(invalid);wrong_mode['correctionPassiveLabelContinuity']=continuity
    try:verify_local_invalid_load_input(wrong_mode,drag)
    except (AssertionError,KeyError,TypeError):tests+=1
    else:raise AssertionError('Initial INVALID input accepted correction-only passive proof')
    correction_clear=deepcopy(correction_report);correction_clear['localLoadCorrectionBack'].update(
        beforeImeShown=False,beforeFocusPresent=False,afterFocusPresent=False,keyAttempted=False,keyInjected=None,higherBeforeBack=None)
    verify_local_load_correction(correction_clear,{**correction_field,'imeDismissal':ime_clear});tests+=1
    for key in refusal_keys:
        bad=deepcopy(correction_report);bad['localInvalidRefusal'][key]=False
        try:verify_local_load_correction(bad,correction_field)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Correction without actual refusal accepted')
    for key,val in [(k,False) for k in physical_flags]+[('elapsedMs',3001),('elapsedMs',5001),('density',True),
        ('fieldBounds',[34,188,155,258]),('physicalRevealCountAtTap',2),('physicalRevealCountBefore',0),
        ('accessibilityCountAtTap',6),('accessibilityCountAtTap',10),('unknown',True)]:
        bad=deepcopy(correction_report);bad['localLoadCorrectionPhysical'][key]=val
        try:verify_local_load_correction(bad,correction_field)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Incorrect correction physical target or navigation accepted')
    for key,val in [('localLoadCorrectionInput',invalid),('localLoadCorrectionBack',back),('localInvalidRefusal',{}),
        ('localInvalidLoadInput',correction),('localInvalidLoadBack',correction_back)]:
        bad=deepcopy(correction_report);bad[key]=val
        try:verify_local_load_correction(bad,correction_field)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Borrowed or missing correction/refusal receipt accepted')
    for key,val in [('stableClearMs',499),('stableClearMs',601),('stableClearMs',True),('stableClearObservations',1),
        ('stableClearObservations',129),('noKeyRequiresActualNoFocus',False),('actualBothImeClearFinal',False)]:
        bad=deepcopy(correction_report);bad['localLoadCorrectionBack'][key]=val
        try:verify_local_load_correction(bad,correction_field)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Correction stable clear proof bypass accepted')
    for key in ('beforeFocusPresent','afterFocusPresent'):
        bad=deepcopy(correction_clear);bad['localLoadCorrectionBack'][key]=True
        try:verify_local_load_correction(bad,{**correction_field,'imeDismissal':ime_clear})
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Correction no-key accepted with existing actual focus')
    natural={**drag,'mode':'already-interior','elapsedMs':400,'preStableMs':200,'postStableMs':200,'slotsUsed':2,
        'physicalAttempted':False,'physicalInjected':None,'physicalRevealCount':0,'beforeTarget':drag['afterTarget'],
        'deficitPx':0,'opposingSlackPx':178,'travelPx':0,'lane':None,'safeBounds':None,'steps':0,'gestureMs':None,
        'passiveStartBounds':None,'ownedUpControl':None,'upControlBounds':None,'actualTouchDelivery':None,'postDragReadbacks':[],'gestureSlot':None,'ordinaryExactSourceAgreed':None,'fullFinalRetainedKeyAgreed':None,'preArmedRetainedKeyAgreed':None,'preGestureLabelMode':None,'preArmPassiveLabelActions':None}
    verify_local_invalid_load_reveal(natural,0);tests+=1
    for k,v in [('ordinaryExactSourceAgreed',True),('fullFinalRetainedKeyAgreed',True),('preArmedRetainedKeyAgreed',True),('preGestureLabelMode','retained-direct'),('preArmPassiveLabelActions',selection_proof),('physicalAttempted',True),('physicalInjected',True),('physicalRevealCount',1),('travelPx',48),('steps',32),('gestureMs',500),('lane',[160,300,348]),('beforeTarget',drag['beforeTarget'])]:
        bad=deepcopy(natural);bad[k]=v
        try:verify_local_invalid_load_reveal(bad,0)
        except (AssertionError,KeyError):tests+=1
        else:raise AssertionError('Natural reveal receipt negative accepted')
    post_flags={'boundCurrentActivityRoot','sameSemanticRepsField','freshPreActionScopeAndIme','sameOwnedTimeline','defaultTenUnchanged',
        'exactLoadAndRepsPreserved','sameBoundRootAndToken','priorActualThirdInputs','phaseAwareClippedReadOnlyFields','bothImeAbsent'}
    for mode,shown in [('one-back-key',True),('already-clear',False)]:
        source={**dict.fromkeys(post_flags,True),'stage':'verified','mode':mode,'elapsedMs':400,
            'beforeImeWindow':shown,'beforeImeInsets':shown,'keyAttempted':shown,'keyInjected':True if shown else None}
        verify_post_return_ime(source);tests+=1
        for key,val in [(k,False) for k in post_flags]+[('mode','unknown'),('stage','unverified'),('elapsedMs',5001),
            ('elapsedMs',True),('beforeImeWindow',not shown),('beforeImeInsets',None),('keyAttempted',not shown),
            ('keyInjected',False),('unknown',True)]:
            bad=deepcopy(source);bad[key]=val
            try:verify_post_return_ime(bad)
            except (AssertionError,KeyError):tests+=1
            else:raise AssertionError('Post-return IME receipt negative accepted')
    print(f'Local keyboard evidence self-test: {tests} cases passed')
elif mode=='modal-self-test':
    from copy import deepcopy
    valid_flags=['onePhysicalTap','sameFreshIdentity','exactInput','defaultBeforeVerified','sameTimelineBeforeTap','windowVerified',
        'separateNativeDialog','exactContentAndCancel','sameBoundNativeRootAndToken','imeClear']
    geometry_flags=['separateNativeDialog','uniqueComposeDialogProvider','rootContainedInNativeWindow','titleFieldButtonsContained','distinctControls',
        'higherWindowClear','dismissibleSiblingClear','active','focused','uniqueActiveFocusedApplicationWindow','applicationWindow',
        'containedInRoot','widthAtLeast48Dp','heightAtLeast48Dp']
    ime_flags=['postSameBoundRoot','postSameBoundToken','dialogRootNonActivity','dialogRootAttached','dialogRootShown','dialogRootFocused','dialogInsetsAvailable',
        'sameDialogAndExactInput','bothImeAbsent','sameOwnedTimeline','beforeImeWindow','beforeDialogImeInsets','keyAttempted','keyInjected']
    tests=0
    for scenario in ('DEFAULT_SAVE','OVERRIDE'):
        m={'mode':scenario,'elapsedMs':500,'stableMs':200,'candidateChanges':1,'rootBounds':[0,0,320,400],
            'labelRect':[40,50,280,80],'actionRect':[28,40,292,88],
            **dict.fromkeys(valid_flags,True),'geometry':{'modalAncestor':False,'density':1.0,'actionWidthPx':264,'actionHeightPx':48,
            **dict.fromkeys(geometry_flags,True)}}
        if scenario=='DEFAULT_SAVE':m.update(inputExactlyTen=True,defaultBeforeTwelve=True)
        base={'modal':m,'ime':{'stage':'verified','elapsedMs':800,'dialogRootCount':1,'postImeWindow':False,
            'postDialogImeInsets':False,'mode':'one-back-key',**dict.fromkeys(ime_flags,True)}}
        verify_local_modal(base,scenario,'modal','ime');tests+=1
        if scenario=='DEFAULT_SAVE':
            post_true={'activeRootPresent','activeRootIsApp','activeTreeAvailable','activeActionAbsent','owned','dbDefaultTen',
                'authOwnerMatches','authGenerationMatches','dbOwnerMatches','dbCaptureMatches','dbTimelineContinuous',
                'actualOwnedActiveActivityTree','actualModalContentAbsent','rawDraftStillSameSample','rawThirdLoadAndRepsExact','queueEmpty'}
            post_false={'modalWindowPresent','boundModalTreeAvailable','modalConfirmPresent','modalTitlePresent','modalExactTenPresent','modalValidationErrorPresent'}
            vm_true={'lifecycleResumed','activityFocused','screenSession','vmOwnerMatches','vmOwnerGenerationMatches','vmCaptureMatches',
                'vmDefaultTen','vmTimelineContinuous','vmExactCurrentRawUnsubmittedDraft'}
            vm_false={'vmBusy','vmMessagePresent'}
            final_post={**dict.fromkeys(post_true,True),**dict.fromkeys(post_false,False),'appRootCount':1,
                'elapsedMs':180,'vm':{**dict.fromkeys(vm_true,True),**dict.fromkeys(vm_false,False)}}
            core_flags={'onePhysicalFieldTap','oneActualSetText','sameNativeDialogAndToken','sameSemanticField',
                'exactFreshPreTapDialog','postFocusGeometryStable','allFinalNodePredicates','sameOwnedTimeline','exactTenReadback',
                'sameSemanticNativeReadback','phaseAwareNonActionMarkers','positiveOwnedFieldIntersection','sameSelectionHandleOrNaturallyAbsentReadback'}
            region={'expectedBoundingOverlapCount':0,'freshBoundingOverlapCount':0,'coherentWindowSet':True,'higherClear':True,'candidates':[]}
            core={**dict.fromkeys(core_flags,True),'elapsedMs':330,'stableMs':200,'readbackElapsedMs':250,'preTapElapsedMs':200,
                'higherWindowRegionBeforeSetText':region,'higherWindowRegionReadback':deepcopy(region)}
            integrated_flags={'integratedOnly','genuineDualImeBeforeSetText','genuineDualImeAtReadback','sameReadbackNativeRootAndToken'}
            scope_flags={'sameFrozenRawDraft','sameFrozenVmDraft','sameRawVmDraft','exactThirdLoad14Reps10','queueEmpty',
                'navigationUnchanged','rawOwnerDefaultTimelineAndVmScope'}
            hand_flags={'priorInputGenuineDualImeShown','sameInputRootAndTokenAtArm','sameInputRootAndTokenAfterHide','bothImeAbsent'}
            integrated={'integratedDefaultModal':deepcopy(m),'defaultModalIme':deepcopy(base['ime']),
                'integratedDefaultInput':{**dict.fromkeys(integrated_flags,True),'mode':'DEFAULT_SAVE','input':core,'scope':dict.fromkeys(scope_flags,True)},
                'integratedDefaultImeHandoff':{**dict.fromkeys(hand_flags,True),'oneBackAttempted':True,'naturallyAlreadyClear':False},
                'defaultPostConfirm':{'originalPredicatePassed':True,'focusedRequiresDefaults':True,'elapsedMs':200,'samples':[final_post],
                    'sameCompleteActualSampleAndOriginalPredicate':True,'integratedFinalSample':final_post}}
            verify_integrated_default_modal(integrated);tests+=1
            natural=deepcopy(integrated)
            natural['defaultModalIme'].update(mode='already-clear',beforeImeWindow=False,beforeDialogImeInsets=False,keyAttempted=False,keyInjected=None)
            natural['integratedDefaultImeHandoff'].update(oneBackAttempted=False,naturallyAlreadyClear=True)
            verify_integrated_default_modal(natural);tests+=1
            # The integrated report must prove BOTH distinct modes and two
            # different exact input readbacks; neither may borrow the other.
            override_modal=deepcopy(m);override_modal['mode']='OVERRIDE'
            del override_modal['inputExactlyTen'];del override_modal['defaultBeforeTwelve']
            override_core=deepcopy(core);override_core['exactFortyFiveReadback']=override_core.pop('exactTenReadback')
            both=deepcopy(integrated);both.update(overrideModal=override_modal,overrideModalIme=deepcopy(base['ime']),
                integratedOverrideInput={**dict.fromkeys(integrated_flags,True),'mode':'OVERRIDE','input':override_core,'scope':dict.fromkeys(scope_flags,True)},
                integratedOverrideImeHandoff={**dict.fromkeys(hand_flags,True),'oneBackAttempted':True,'naturallyAlreadyClear':False})
            verify_integrated_default_modal(both);verify_integrated_override_modal(both);tests+=2
            for expiry_mode,prefix,set_index,duration in (('DEFAULT_SAVE','integratedDefault',1,12),('OVERRIDE','integratedOverride',2,10)):
                expiry_key=prefix+'ExpiryDraftTransition'
                expiry_check=verify_integrated_default_modal if expiry_mode=='DEFAULT_SAVE' else verify_integrated_override_modal
                for late in (0,99,999,1000,4999,5000):
                    for measured in (duration-1,duration+late//1000):
                        valid={**dict.fromkeys(EXPIRY_TRANSITION_FLAGS,True),'mode':expiry_mode,
                            'setIndex':set_index,'durationSeconds':duration,'differentFieldCount':1,
                            'observerLateMs':late,'bracketLateMs':late,'alertLateMs':min(late,5000),'lowerMeasuredSeconds':duration-1,
                            'upperMeasuredSeconds':duration+late//1000,'candidateCount':2+late//1000,
                            'matchingCandidateCount':1,'measuredSeconds':measured,'subsequentLockedScopeChecks':0}
                        actual=deepcopy(both);actual[expiry_key]=valid;expiry_check(actual);tests+=1
                crossing=deepcopy(valid);crossing.update(observerLateMs=900,bracketLateMs=1100,
                    alertLateMs=100,upperMeasuredSeconds=duration,candidateCount=2,measuredSeconds=duration)
                cross_report=deepcopy(both);cross_report[expiry_key]=crossing;expiry_check(cross_report);tests+=1
                too_late=deepcopy(cross_report);too_late[expiry_key].update(
                    upperMeasuredSeconds=duration+1,candidateCount=3,measuredSeconds=duration+1)
                try:expiry_check(too_late)
                except (AssertionError,KeyError,TypeError):tests+=1
                else:raise AssertionError('Later bracket enlarged first raw draft measurement bound')
                valid=deepcopy(valid);valid['subsequentLockedScopeChecks']=255
                actual=deepcopy(both);actual[expiry_key]=valid;expiry_check(actual);tests+=1
                negatives=[(k,False) for k in EXPIRY_TRANSITION_FLAGS]+[(k,True) for k in EXPIRY_TRANSITION_NUMBERS]+[
                    ('mode','OVERRIDE' if expiry_mode=='DEFAULT_SAVE' else 'DEFAULT_SAVE'),('setIndex',3-set_index),
                    ('durationSeconds',10 if duration==12 else 12),('differentFieldCount',0),('differentFieldCount',2),
                    ('observerLateMs',-1),('observerLateMs',5001),('bracketLateMs',-1),('bracketLateMs',4999),('bracketLateMs',5001),('alertLateMs',-1),('alertLateMs',5001),
                    ('lowerMeasuredSeconds',duration-2),('upperMeasuredSeconds',duration+6),('candidateCount',8),
                    ('candidateCount',0),('matchingCandidateCount',0),('matchingCandidateCount',2),
                    ('measuredSeconds',duration-2),('measuredSeconds',duration+6),('subsequentLockedScopeChecks',-1),
                    ('subsequentLockedScopeChecks',256),('unknown',True)]
                for k,v in negatives:
                    bad=deepcopy(actual);bad[expiry_key][k]=v
                    try:expiry_check(bad)
                    except (AssertionError,KeyError,TypeError):tests+=1
                    else:raise AssertionError('Invalid expiry draft transition accepted')
                for k in valid:
                    bad=deepcopy(actual);del bad[expiry_key][k]
                    try:expiry_check(bad)
                    except (AssertionError,KeyError,TypeError):tests+=1
                    else:raise AssertionError('Missing expiry draft transition field accepted')
                bad=deepcopy(actual);bad[prefix+'ExpiryDraftDiagnostic']={}
                try:expiry_check(bad)
                except (AssertionError,KeyError,TypeError):tests+=1
                else:raise AssertionError('Diagnostic accepted as positive expiry proof')
                bad=deepcopy(actual);bad[expiry_key]=None
                try:expiry_check(bad)
                except (AssertionError,KeyError,TypeError):tests+=1
                else:raise AssertionError('Null transition accepted')
                diagnostic={**dict.fromkeys(EXPIRY_DIAGNOSTIC_FLAGS,False),
                    'diagnosticOnly':True,'mode':expiry_mode,'differentFieldCountCappedAt8':8,
                    'ownAlertCountCappedAt2':2,'observerLateMs':5001,'bracketLateMs':5001,'candidateCount':0,'matchingCandidateCount':0,'alertLateMs':None}
                verify_integrated_expiry_diagnostic(diagnostic);tests+=1
                for k,v in [('unknown','private text'),('diagnosticOnly',False),('mode','unknown'),
                    ('differentFieldCountCappedAt8',9),('ownAlertCountCappedAt2',3),('observerLateMs',5002),
                    ('bracketLateMs',5002),('alertLateMs',-2),('alertLateMs',True),('candidateCount',8),('matchingCandidateCount',1),
                    ('sameBoot',1),('rawVmQueueEmpty',None)]:
                    bad=deepcopy(diagnostic);bad[k]=v
                    try:verify_integrated_expiry_diagnostic(bad)
                    except (AssertionError,KeyError,TypeError):tests+=1
                    else:raise AssertionError('Expiry diagnostic schema negative accepted')
            both_expiry=deepcopy(both)
            for expiry_mode,prefix,set_index,duration in (('DEFAULT_SAVE','integratedDefault',1,12),('OVERRIDE','integratedOverride',2,10)):
                both_expiry[prefix+'ExpiryDraftTransition']={**dict.fromkeys(EXPIRY_TRANSITION_FLAGS,True),'mode':expiry_mode,
                    'setIndex':set_index,'durationSeconds':duration,'differentFieldCount':1,'observerLateMs':1200,'bracketLateMs':1300,
                    'alertLateMs':100,'lowerMeasuredSeconds':duration-1,'upperMeasuredSeconds':duration+1,
                    'candidateCount':3,'matchingCandidateCount':1,'measuredSeconds':duration,'subsequentLockedScopeChecks':3}
            verify_integrated_default_modal(both_expiry);verify_integrated_override_modal(both_expiry);tests+=2
            orphan=deepcopy(integrated);orphan['integratedOverrideExpiryDraftTransition']=both_expiry['integratedOverrideExpiryDraftTransition']
            try:verify_integrated_default_modal(orphan)
            except (AssertionError,KeyError,TypeError):tests+=1
            else:raise AssertionError('Orphan cross-mode transition accepted')
            override_natural=deepcopy(both)
            override_natural['overrideModalIme'].update(mode='already-clear',beforeImeWindow=False,beforeDialogImeInsets=False,keyAttempted=False,keyInjected=None)
            override_natural['integratedOverrideImeHandoff'].update(oneBackAttempted=False,naturallyAlreadyClear=True)
            verify_integrated_override_modal(override_natural);tests+=1
            override_bads=[]
            for key in integrated_flags:
                bad=deepcopy(both);bad['integratedOverrideInput'][key]=False;override_bads.append(bad)
            for key in scope_flags:
                bad=deepcopy(both);bad['integratedOverrideInput']['scope'][key]=False;override_bads.append(bad)
            for key in hand_flags:
                bad=deepcopy(both);bad['integratedOverrideImeHandoff'][key]=False;override_bads.append(bad)
            for key,val in [('mode','DEFAULT_SAVE'),('unknown',True),('scope',None),('input',deepcopy(core))]:
                bad=deepcopy(both);bad['integratedOverrideInput'][key]=val;override_bads.append(bad)
            for key in (*(core_flags-{'exactTenReadback'}),'exactFortyFiveReadback'):
                bad=deepcopy(both);bad['integratedOverrideInput']['input'][key]=False;override_bads.append(bad)
            for key,val in [('exactTenReadback',True),('elapsedMs',5001),('stableMs',199),('readbackElapsedMs',5001),('preTapElapsedMs',5001),
                            ('higherWindowRegionReadback',None)]:
                bad=deepcopy(both);bad['integratedOverrideInput']['input'][key]=val;override_bads.append(bad)
            for key,val in [('oneBackAttempted',False),('oneBackAttempted',1),('naturallyAlreadyClear',True),('unknown',True)]:
                bad=deepcopy(both);bad['integratedOverrideImeHandoff'][key]=val;override_bads.append(bad)
            bad=deepcopy(override_natural);bad['integratedOverrideInput']['genuineDualImeBeforeSetText']=False;override_bads.append(bad)
            bad=deepcopy(both);bad['integratedOverrideInput']=deepcopy(integrated['integratedDefaultInput']);override_bads.append(bad)
            bad=deepcopy(both);bad['integratedOverrideInput']['mode']='DEFAULT_SAVE';override_bads.append(bad)
            bad=deepcopy(both);bad['overrideModal']['mode']='DEFAULT_SAVE';override_bads.append(bad)
            for key in ('integratedOverrideInput','integratedOverrideImeHandoff','overrideModal','overrideModalIme'):
                bad=deepcopy(both);del bad[key];override_bads.append(bad)
            for key in ('integratedOverrideInputFailure','integratedOverridePreTapFailure','overrideModalFailure','focusedDefaultInput'):
                bad=deepcopy(both);bad[key]={};override_bads.append(bad)
            for bad in override_bads:
                try:verify_integrated_override_modal(bad)
                except (AssertionError,KeyError,TypeError):tests+=1
                else:raise AssertionError('Incomplete/cross-mode integrated physical OVERRIDE input or bound hide accepted')
            input_bads=[]
            for key in integrated_flags:
                bad=deepcopy(integrated);bad['integratedDefaultInput'][key]=False;input_bads.append(bad)
            for key in scope_flags:
                bad=deepcopy(integrated);bad['integratedDefaultInput']['scope'][key]=False;input_bads.append(bad)
            for key,val in [('mode','OVERRIDE'),('unknown',True),('scope',None),('input',None)]:
                bad=deepcopy(integrated);bad['integratedDefaultInput'][key]=val;input_bads.append(bad)
            for key in core_flags:
                bad=deepcopy(integrated);bad['integratedDefaultInput']['input'][key]=False;input_bads.append(bad)
            for key,val in [('stableMs',199),('elapsedMs',5001),('readbackElapsedMs',5001),('preTapElapsedMs',5001),
                            ('higherWindowRegionReadback',None)]:
                bad=deepcopy(integrated);bad['integratedDefaultInput']['input'][key]=val;input_bads.append(bad)
            for key in hand_flags:
                bad=deepcopy(integrated);bad['integratedDefaultImeHandoff'][key]=False;input_bads.append(bad)
            for key,val in [('oneBackAttempted',False),('oneBackAttempted',1),('naturallyAlreadyClear',True),('unknown',True)]:
                bad=deepcopy(integrated);bad['integratedDefaultImeHandoff'][key]=val;input_bads.append(bad)
            bad=deepcopy(natural);bad['integratedDefaultInput']['genuineDualImeAtReadback']=False;input_bads.append(bad)
            for key in ('focusedDefaultInput','integratedDefaultInputFailure','focusedDefaultInputFailure','integratedDefaultPreTapFailure','focusedDefaultPreTapFailure'):
                bad=deepcopy(integrated);bad[key]=deepcopy(core);input_bads.append(bad)
            for key in ('integratedDefaultInput','integratedDefaultImeHandoff'):
                bad=deepcopy(integrated);del bad[key];input_bads.append(bad)
            for bad in input_bads:
                try:verify_integrated_default_modal(bad)
                except (AssertionError,KeyError,TypeError):tests+=1
                else:raise AssertionError('Incomplete integrated physical DEFAULT_SAVE input or bound hide accepted')
            diagnostic_flags={'rootPresent','tokenPresent','dialogRootOwned','dialogRootNonActivity','dialogRootAttached','dialogRootShown',
                'dialogRootFocused','dialogInsetsAvailable','rootReady','sameBoundView','sameBoundToken','sameBoundIdentity','originalGuardBlocked'}
            unknown={**dict.fromkeys(diagnostic_flags,False),'originalGuardBlocked':True,'dialogRootCount':0,'dialogImeInsetsShown':None,'elapsedMs':1}
            shown={**dict.fromkeys(diagnostic_flags,True),'dialogRootCount':1,'dialogImeInsetsShown':True,'elapsedMs':100}
            clear={**shown,'dialogImeInsetsShown':False,'originalGuardBlocked':False,'elapsedMs':200}
            diagnostic={'diagnosticOnly':True,'observations':3,'states':[unknown,shown,clear]}
            verify_integrated_default_native_diagnostic(diagnostic);tests+=1
            verify_integrated_default_native_diagnostic({'diagnosticOnly':True,'observations':0,'states':[]});tests+=1
            diagnostic_bads=[]
            for key,val in [('rootReady',False),('dialogInsetsAvailable',False),('dialogImeInsetsShown',None),('sameBoundIdentity',False),
                            ('sameBoundToken',False),('dialogRootCount',2),('originalGuardBlocked',False),('dialogRootOwned',False),
                            ('elapsedMs',0),('foreignText','private')]:
                bad=deepcopy(diagnostic);bad['states'][1][key]=val;diagnostic_bads.append(bad)
            for key in ('rootPresent','tokenPresent','dialogRootOwned','dialogRootFocused','dialogRootAttached'):
                bad=deepcopy(diagnostic);bad['states'][0][key]=True;diagnostic_bads.append(bad)
            for key,val in [('diagnosticOnly',False),('observations',2),('observations',True),('states',[])]:
                bad=deepcopy(diagnostic);bad[key]=val;diagnostic_bads.append(bad)
            for bad in diagnostic_bads:
                try:verify_integrated_default_native_diagnostic(bad)
                except (AssertionError,KeyError,TypeError):tests+=1
                else:raise AssertionError('Malformed integrated native readiness diagnostic accepted')
            earlier={**final_post,'modalWindowPresent':True,'activeRootPresent':False,'activeRootIsApp':False,
                'activeTreeAvailable':False,'activeActionAbsent':None,'appRootCount':0,'elapsedMs':100,
                'modalConfirmPresent':None,'modalTitlePresent':None,'modalExactTenPresent':None,'modalValidationErrorPresent':None,
                'actualOwnedActiveActivityTree':None,'actualModalContentAbsent':None}
            transient=deepcopy(integrated);transient['defaultPostConfirm']['samples']=[earlier,final_post]
            verify_integrated_default_modal(transient);tests+=1
            unavailable={**earlier,'modalWindowPresent':None,'appRootCount':None,'activeRootPresent':None,'activeRootIsApp':None,
                'vm':None,'elapsedMs':20,'rawDraftStillSameSample':None}
            transient['defaultPostConfirm']['samples']=[unavailable,earlier,final_post]
            verify_integrated_default_modal(transient);tests+=1
            for prior in ({},{**earlier,'elapsedMs':181},{**earlier,'elapsedMs':201},{**earlier,'elapsedMs':-1},
                          {**earlier,'elapsedMs':True},{**earlier,'activeTreeAvailable':None},{**earlier,'modalConfirmPresent':False},
                          {**earlier,'modalWindowPresent':None},{**earlier,'vm':{}},{**earlier,'unexpected':True}):
                bad=deepcopy(integrated);bad['defaultPostConfirm']['samples']=[prior,final_post]
                try:verify_integrated_default_modal(bad)
                except (AssertionError,KeyError,TypeError):tests+=1
                else:raise AssertionError('Malformed or out-of-order earlier post-confirm sample accepted')
            for key,val in [(k,False) for k in post_true]+[(k,True) for k in post_false]+[('appRootCount',0),('appRootCount',True),('elapsedMs',201),('vm',None)]:
                bad=deepcopy(integrated);bad['defaultPostConfirm']['integratedFinalSample'][key]=val
                try:verify_integrated_default_modal(bad)
                except (AssertionError,KeyError,TypeError):tests+=1
                else:raise AssertionError('Incomplete actual default post-confirm sample accepted: '+key)
            for key,val in [(k,False) for k in vm_true]+[(k,True) for k in vm_false]+[('unknown',True)]:
                bad=deepcopy(integrated);bad['defaultPostConfirm']['integratedFinalSample']['vm'][key]=val
                try:verify_integrated_default_modal(bad)
                except (AssertionError,KeyError,TypeError):tests+=1
                else:raise AssertionError('Incomplete actual default VM post-confirm sample accepted: '+key)
            for sample in ({},earlier):
                bad=deepcopy(integrated);bad['defaultPostConfirm']['samples']=[sample]
                try:verify_integrated_default_modal(bad)
                except (AssertionError,KeyError,TypeError):tests+=1
                else:raise AssertionError('Unmatched or incomplete final sample accepted')
            for key,val in [('focusedModal',deepcopy(m)),('integratedDefaultModalFailure',{}),
                ('integratedDefaultModal',None),('defaultModalIme',None),('defaultPostConfirm',None)]:
                bad=deepcopy(integrated);bad[key]=val
                try:verify_integrated_default_modal(bad)
                except (AssertionError,KeyError,TypeError):tests+=1
                else:raise AssertionError('Wrong or competing integrated default receipt accepted')
            for key in ('integratedDefaultModal','defaultModalIme','defaultPostConfirm'):
                bad=deepcopy(integrated);del bad[key]
                try:verify_integrated_default_modal(bad)
                except (AssertionError,KeyError,TypeError):tests+=1
                else:raise AssertionError('Missing integrated default receipt accepted')
            for key,val in [('originalPredicatePassed',False),('focusedRequiresDefaults',False),('elapsedMs',True),('elapsedMs',5001),
                ('sameCompleteActualSampleAndOriginalPredicate',False),('samples',[]),('unknown',True)]:
                bad=deepcopy(integrated);bad['defaultPostConfirm'][key]=val
                try:verify_integrated_default_modal(bad)
                except (AssertionError,KeyError,TypeError):tests+=1
                else:raise AssertionError('Integrated default postcondition proof bypass accepted')
            for key,val in [('mode','OVERRIDE'),('stableMs',199),('onePhysicalTap',False),('sameBoundNativeRootAndToken',False)]:
                bad=deepcopy(integrated);bad['integratedDefaultModal'][key]=val
                try:verify_integrated_default_modal(bad)
                except (AssertionError,KeyError,TypeError):tests+=1
                else:raise AssertionError('Wrong integrated native default tap accepted')
        for path,val in [(('modal','mode'),'WRONG'),(('modal','elapsedMs'),5001),(('modal','stableMs'),199),
            (('modal','candidateChanges'),0),(('modal','unknown'),True),(('modal','sameBoundNativeRootAndToken'),False),
            (('modal','exactContentAndCancel'),False),(('modal','sameTimelineBeforeTap'),False),
            (('modal','geometry','uniqueComposeDialogProvider'),False),(('modal','geometry','rootContainedInNativeWindow'),False),
            (('modal','geometry','active'),False),(('modal','geometry','focused'),False),
            (('modal','geometry','higherWindowClear'),False),(('modal','geometry','dismissibleSiblingClear'),False),
            (('modal','geometry','actionHeightPx'),47),(('modal','labelRect'),[0,0,320,400]),
            (('ime','postSameBoundToken'),False),(('ime','postImeWindow'),True),(('ime','keyInjected'),False)]:
            bad=deepcopy(base);target=bad
            for item in path[:-1]:target=target[item]
            target[path[-1]]=val
            try:verify_local_modal(bad,scenario,'modal','ime')
            except (AssertionError,KeyError):tests+=1
            else:raise AssertionError('Local modal receipt negative accepted')
    print(f'Local modal evidence self-test: {tests} cases passed')
elif mode=='layout':
    import json,pathlib,sys
    root=pathlib.Path(sys.argv[1]);a=json.loads((root/'native-live-qa-timer-multi.json').read_text())
    assert a['stage']=='layout-verified'
    for key in ['originalSessionVerified','longCounterTextFit','longActiveRowTextFit','activeRowCounterWidthStable','counterWidthKeepsControlsStable','defaultEditDidNotChangeActiveRest','layoutOnlyCapturePreserved','preparatoryTimerCancelled']:
        assert a[key] is True,key
    assert (root/'native-live-qa-timer-long.png').stat().st_size>0
elif mode=='integrated-default-diagnostic':
    # Optional offline review of an existing failed raw integrated report;
    # neither a successful shape nor empty samples establish acceptance.
    report=json.loads(Path(sys.argv[1]).read_text())
    verify_integrated_default_native_diagnostic(report['integratedDefaultModalFailure']['nativeReadiness'])
    print('Integrated DEFAULT_SAVE native readiness diagnostic shape verified (not acceptance)')
elif mode=='default-focused':
    root=Path(sys.argv[1])
    a=json.loads((root/'native-local-default-focused.json').read_text())
    b=json.loads((root/'native-local-default-persistence.json').read_text())
    assert a['stage']=='focused-default-actions-verified' and a['focusedLocalOnly'] is True and a['notIntegratedAcceptance'] is True
    assert a['screenWidthDp']==320 and a['fontScale']==1.5
    assert all(a[k] is True for k in ['threePhysicalStarts','timelineUnchangedDuringDefault','nextOnlyTen','exactPriorMeasured',
        'realCancelVerified','noSessionSubmitted','forceStopPersistencePending','interactiveWindowFlagsRestored','networkRestored'])
    pins=a['directStartPins']
    assert len(pins)==3 and [x['set'] for x in pins]==[1,2,3] and [x['duration'] for x in pins]==[12,12,10]
    assert all(x['sameGeneration'] is True and 0<=x['afterRawVmToPinMs']<=1000 for x in pins)
    # At most one short drag for each later row that was already partly visible.
    assert type(a.get('localFocusedPartialRowDrags',0)) is int and 0<=a.get('localFocusedPartialRowDrags',0)<=2
    verify_keyboard_input(a['focusedDefaultInput'])
    verify_focused_cancel(a['focusedCancelSettling'])
    assert not any(k in a for k in ('integratedDefaultModal','integratedDefaultInput','integratedDefaultImeHandoff',
            'integratedOverrideInput','integratedOverrideImeHandoff','integratedDefaultExpiryDraftTransition','integratedOverrideExpiryDraftTransition',
            'integratedDefaultExpiryDraftDiagnostic','integratedOverrideExpiryDraftDiagnostic'))
    assert not any(k in a for k in ('localInvalidRefusal','localLoadCorrectionPhysical','localLoadCorrectionInput','localLoadCorrectionBack','localSecondRowNavigation','localPhysicalTerminalAddReverse'))
    verify_local_modal(a,'DEFAULT_SAVE','focusedModal','defaultModalIme')
    modal=a['focusedModal']
    assert 200<=modal['stableMs'] and 0<=modal['elapsedMs']<=5000
    assert all(modal[k] is True for k in ['onePhysicalTap','sameFreshIdentity','inputExactlyTen','defaultBeforeTwelve','sameTimelineBeforeTap','windowVerified'])
    assert all(b[k] is True for k in ['forceStopNotNormalKill','differentActualProcess','sameActualOwner','currentScopeMatchesVm',
        'defaultTenPersisted','exactDraftAndMeasurementsPersisted','fixtureRestored','restoredAfterOnline','rawVmTimerAbsent','originalRoutineQueueUntouched'])
    assert len(a['handoffElapsedMs'])==len(a['handoffMeasuredSeconds'])==2
    assert all(ms>0 and ms//1000==seconds and seconds>0 for ms,seconds in zip(a['handoffElapsedMs'],a['handoffMeasuredSeconds']))
    assert modal['candidateChanges']>=1
    rows=a['rowButtonProofs']
    assert len(rows)==3 and [x['set'] for x in rows]==[0,1,2]
    for row in rows:
        assert row['kind']=='ROW' and row['mode'] in ('same-node','immediate-parent')
        assert all(row[k] is True for k in ['physicalTap','sameFreshPathsAndGeometry','viewportRequired','min48Required'])
        action,label=row['actionBounds'],row['labelBounds']
        assert action[0]<=label[0]<label[2]<=action[2] and action[1]<=label[1]<label[3]<=action[3]
        assert action[2]-action[0]>=48 and action[3]-action[1]>=48
    for key in ['rootBounds','labelRect','actionRect']:
        rect=modal[key];assert len(rect)==4 and rect[0]<rect[2] and rect[1]<rect[3]
    for method in ['verifyTimerDefaultFocused','verifyTimerDefaultFocusedPersistence']:
        assert json.loads((root/(method+'-status.json')).read_text())['oneTestPassed'] is True
    assert json.loads((root/'local-original-after.json').read_text())==json.loads((root/'local-original-read.json').read_text())
elif mode=='normal':
    import json,pathlib,sys
    root=pathlib.Path(sys.argv[1]);exit_code=int(sys.argv[2])
    a=json.loads((root/'native-live-qa-timer-normal-probe.json').read_text())
    layout=json.loads((root/'native-live-qa-timer-multi.json').read_text())
    assert a['normalDiagnostic'] is True and a['screenWidthDp']==411 and a['fontScale']==1
    assert not any(k in a for k in ('localInvalidRefusal','localLoadCorrectionPhysical','localLoadCorrectionInput','localLoadCorrectionBack','localSecondRowNavigation','localPhysicalTerminalAddReverse'))
    assert a['testProcess']==layout['testProcess'] and a['realTestProcess']!=layout['testProcess'] and layout['stage']=='layout-verified'
    for key in ['cleanupVerified','preparedHashRestored','serializedDraftRestored','originalFilesRoutineQueueUnchanged','ownerSettingsRestored','rawVmAbsentAndDraftRestored','interactiveWindowFlagsRestored','networkRestored']:
        assert a[key] is True,key
    if exit_code==0:
        assert a['stage']=='normal-probe-verified' and a['normalProbePassed'] is True
        for key in ['ordinaryRecomposerVenue','samePreparedCapture','homeResumePhysicalTap','noScrollToBanner','realCancelVerified']:
            assert a[key] is True,key
        assert a['distinctVisibleSeconds']>=5 and len(set(x['visibleRemaining'] for x in a['sampledSeconds']))>=5
        assert a['noPostStartTestSwipe'] is True
        anchor=a['anchorAfterStart'];assert all(anchor[k] is True for k in ['sameOwnedGeneration','sameListGeometry','actualFullRow','minimalShiftMatches','withoutTestSwipe'])
        assert 0<=anchor['elapsedMs']<=5000 and abs(anchor['observedCorrectionPx']-anchor['minimalCorrectionPx'])<=2
        verify_actual_anchor_trace(a,anchor)
        assert len(a['directStartPins'])==1
        pin=a['directStartPins'][0]
        assert pin['set']==1 and pin['duration']==12 and pin['sameGeneration'] is True and 0<=pin['afterRawVmToPinMs']<=1000
        previous=None; last_change=None
        for sample in a['sampledSeconds']:
            assert max(0,sample['expectedMin']-1)<=sample['visibleRemaining']<=sample['expectedMax']+1
            assert abs(sample['visibleActiveRowRemaining']-sample['visibleRemaining'])<=1
            assert sample['visibleRemaining']>0 and all(sample[k] is True for k in ['rawGenerationMatches','rawOwnerCaptureMatches','vmGenerationMatches','resumedOwnedWorkout'])
            tick=sample['highElapsedMs']; shown=sample['visibleRemaining']
            if previous is None:last_change=tick
            else:
                assert 0<=previous[0]-shown<=1 and 0<=tick-previous[1]<=1500
                if shown!=previous[0]:last_change=tick
                else:assert tick-last_change<=1500
            previous=(shown,tick)
        assert 'running' in a['committedRealFrames'] and (root/'native-live-qa-timer-normal-probe-running.png').stat().st_size>0
    else:
        assert a['stage']=='normal-probe-failed-clean' and a['normalProbePassed'] is False
elif mode in ('compact','compact-accessibility'):
    import json,pathlib,sys
    root=pathlib.Path(sys.argv[1]);a=json.loads((root/'native-live-qa-timer-multi.json').read_text())
    assert a['stage']=='verified' and a['screenWidthDp']==320 and a['fontScale']==1.5
    normal=json.loads((root/'native-live-qa-timer-normal-probe.json').read_text())
    assert a['normalDiagnostic'] is False and a['realTestProcess']!=normal['realTestProcess']
    for key in ['originalSessionVerified','longCounterTextFit','longActiveRowTextFit','activeRowCounterWidthStable','counterWidthKeepsControlsStable','defaultEditDidNotChangeActiveRest','layoutOnlyCapturePreserved','preparatoryTimerCancelled','ordinaryRecomposerVenue','samePreparedCapture','noScrollToBanner','oneObservedAlert','threeDistinctSetStarts','sameDefaultTwoStarts','changedDefaultAppliedNextOnly','previousMeasuredRetained','unrelatedRemovalPreservedTimer','lockLauncherReentry','imeCounterVisible','invalidSavePreservedTimer','overrideDidNotChangeDefault','actualMultiSetSave','originalHashUnchanged','newSessionQueueEmpty']:
        assert a[key] is True,key
    assert a['distinctVisibleSeconds']>=5 and len(set(x['visibleRemaining'] for x in a['sampledSeconds']))>=5
    assert a['noPostStartTestSwipe'] is True
    anchor=a['anchorAfterStart'];assert all(anchor[k] is True for k in ['sameOwnedGeneration','sameListGeometry','actualFullRow','minimalShiftMatches','withoutTestSwipe'])
    if mode=='compact':
        assert anchor['minimalCorrectionPx']>0 and 0<=anchor['elapsedMs']<=5000 and abs(anchor['observedCorrectionPx']-anchor['minimalCorrectionPx'])<=2
        assert 'localNavigationVenue' not in a and 'localInvalidLoadReveal' not in a and 'localInvalidLoadInput' not in a and 'localInvalidLoadBack' not in a
        assert not any(k in a for k in ('integratedDefaultModal','integratedDefaultInput','integratedDefaultImeHandoff',
            'integratedOverrideInput','integratedOverrideImeHandoff','integratedDefaultExpiryDraftTransition','integratedOverrideExpiryDraftTransition',
            'integratedDefaultExpiryDraftDiagnostic','integratedOverrideExpiryDraftDiagnostic'))
        assert not any(k in a for k in ('localInvalidRefusal','localLoadCorrectionPhysical','localLoadCorrectionInput','localLoadCorrectionBack','localWorkoutFieldProofs'))
        verify_local_second_row_navigation(a['localSecondRowNavigation'])
        if 'localPhysicalTerminalAddReverse' in a:verify_physical_terminal_add_reverse(a['localPhysicalTerminalAddReverse'],a['buttonProofs'])
        verify_physical_first_load(a['physicalFirstLoadInput'],a['physicalFirstLoadBack'])
        verify_physical_first_load(a['physicalFirstRepsInput'],a['physicalFirstRepsBack'],reps=True)
        assert not any(k in a for k in ('pendingPhysicalFirstLoadInput','pendingPhysicalFirstRepsInput'))
    else:
        assert not any(k in a for k in ('physicalFirstLoadInput','physicalFirstLoadBack','pendingPhysicalFirstLoadInput',
            'physicalFirstRepsInput','physicalFirstRepsBack','pendingPhysicalFirstRepsInput','localSecondRowNavigation','localPhysicalTerminalAddReverse'))
        assert json.loads((root/'local-navigation-mode.json').read_text())=={'mode':'accessibility-page','alternateLocalOnly':True}
        assert a['localNavigationVenue']=='platform-accessibility-page'
        verify_local_invalid_load_reveal(a['localInvalidLoadReveal'],a['localPhysicalRevealCount'])
        verify_local_invalid_load_input(a['localInvalidLoadInput'],a['localInvalidLoadReveal'])
        verify_integrated_default_modal(a)
        verify_integrated_override_modal(a)
        verify_post_return_ime(a['postReturnIme'])
        assert a['noPostStartTestNavigation'] is True and a['noTestNavigationFirstStartThroughSamples'] is True
        assert 0<=a['navigationAtFirstTap']==a['navigationAfterAnchor']==a['navigationAfterInitialSamples']<=a['localAccessibilityActionCount']
        assert 0<a['localAccessibilityActionCount']<=84 and len(a['localAccessibilityProofs'])==a['localAccessibilityActionCount']
        for proof in a['localAccessibilityProofs']:
            assert proof['action'] in ('FORWARD','BACKWARD','UP','DOWN')
            assert (proof['action'] in ('FORWARD','DOWN'))==proof['forward']
            assert all(proof[k] is True for k in ['sameAppWindowList','sameOwnerGeneration','sameCapture','imeClear','actionAccepted','actualMovement'])
            assert proof['crossedOppositeEdge'] is False and proof['passedVisibleTarget'] is False and proof['wrongDirection'] is False
            assert proof['settled'] is True and proof['stableMs']>=200 and (proof['targetProgress'] or proof['movedKnownMarkers']>0)
            assert 0<=proof['actualActionMs']<=5000
            assert proof['oppositeKnownMarkers']==0
            polls=proof['observations'];assert 2<=len(polls)<=7
            assert all(0<=p['slot']<=6 and p['passedVisibleTarget'] is False and p['crossedOppositeEdge'] is False and p['wrongDirection'] is False and p['oppositeKnownMarkers']==0 for p in polls)
            assert all(b['slot']==a['slot']+1 and b['elapsedAfterActionMs']>=a['elapsedAfterActionMs'] for a,b in zip(polls,polls[1:]))
            assert all(p['settled'] is False for p in polls[:-1])
            assert polls[-1]['actualMovement'] is True and polls[-1]['settled'] is True and polls[-1]['stableMs']>=200
            assert polls[-2]['actualMovement'] is True
            assert polls[-1]['elapsedAfterActionMs']-polls[-2]['elapsedAfterActionMs']>=200
            assert 200<=polls[-1]['stableMs']<=polls[-1]['elapsedAfterActionMs']-polls[0]['elapsedAfterActionMs']
            for key in ['actualMovement','settled','stableMs','targetProgress','movedKnownMarkers','oppositeKnownMarkers','passedVisibleTarget','crossedOppositeEdge','wrongDirection']:
                assert proof[key]==polls[-1][key]
            assert proof['targetAfter']==polls[-1]['targetBounds']
            assert 0<=polls[-1]['elapsedAfterActionMs']<=5000
            if 'terminalAddReverse' in proof:
                terminal=proof['terminalAddReverse']
                assert proof['forward'] is False and proof['targetBefore'] is None
                assert terminal['reason']=='ADD_AFTER_REMOVE_TERMINAL_MARKERS'
                assert all(terminal[k] is True for k in ['sameFreshMarkers','sameRemovalTimerAndDraft','advertisedReverseOnly'])
                viewport=proof['listBounds'];save=terminal['saveAction'];label=terminal['saveLabel'];discard=terminal['discardLabel']
                assert all(viewport[0]<=r[0]<r[2]<=viewport[2] and viewport[1]<=r[1]<r[3]<=viewport[3] for r in [save,label,discard])
                assert save[0]<=label[0]<label[2]<=save[2] and save[1]<=label[1]<label[3]<=save[3]<=discard[1]
        assert sum('terminalAddReverse' in p for p in a['localAccessibilityProofs'])<=1
        fields=a['localWorkoutFieldProofs']
        assert [f['field'] for f in fields]==['THIRD_LOAD','THIRD_REPS','THIRD_LOAD','THIRD_LOAD']
        assert fields[2]['parentRect']==a['localInvalidLoadInput']['readbackBounds']
        verify_local_invalid_load_back(a['localInvalidLoadBack'],a['localInvalidLoadInput'],a['localInvalidLoadReveal'],fields[2]['imeDismissal'])
        for index,field in enumerate(fields):
            if index==2:
                assert 'ordinaryTypedImeStability' not in field['imeDismissal'] and 'preActionWholeRawVmOriginAndSource' not in field
            elif index==3:
                verify_local_load_correction(a,field)
            else:
                assert field['preActionWholeRawVmOriginAndSource'] is True
                verify_ordinary_typed_ime(field['imeDismissal'])
            assert field['mode'] in ('same-node','immediate-passive-child')
            assert all(field[k] is True for k in ['physicalTap','sameFreshPreTap','sameFocusedPreTapParent','sameFreshFocusAndLabel','actualSetText','exactVisibleValue','exactDraftValue'])
            assert field['parentRect']==field['labelRect'] and field['parentRect'][0]<field['parentRect'][2] and field['parentRect'][1]<field['parentRect'][3]
            ime=field['imeDismissal']
            assert ime['stage']=='verified' and 0<=ime['elapsedMs']<=5000
            assert all(ime[k] is True for k in ['imeWindowAbsent','imeInsetsAbsent','sameOwnedWindowAndTimer','exactVisibleValueAfter','exactDraftValueBeforeAndAfter'])
            if ime['mode']=='one-back-key':
                assert all(ime[k] is True for k in ['beforeImeWindow','beforeImeInsets','keyAttempted','keyInjected'])
            else:
                assert ime['mode']=='already-clear'
                assert all(ime[k] is False for k in ['beforeImeWindow','beforeImeInsets','keyAttempted']) and ime['keyInjected'] is None
        buttons=a['buttonProofs']
        assert all(x['physicalTap'] is True for x in buttons)
        assert {0,1,2}<={x['set'] for x in buttons if x['kind']=='ROW' and x['viewportRequired'] and x['min48Required'] and x['sameFreshPathsAndGeometry']}
        assert any(x['kind']=='SAVE_WORKOUT' and x['viewportRequired'] and x['min48Required'] for x in buttons)
        assert anchor['minimalCorrectionPx']>=0 and 0<=anchor['elapsedMs']<=5000 and abs(anchor['observedCorrectionPx']-anchor['minimalCorrectionPx'])<=2
        assert a['localAnchorEvidenceKind']==('positive-correction' if anchor['minimalCorrectionPx']>0 else 'interior-already-visible')
    verify_actual_anchor_trace(a,anchor)
    assert [x['set'] for x in a['directStartPins']]==[1,2,3]
    assert [x['duration'] for x in a['directStartPins']]==[12,12,10]
    for pin in a['directStartPins']:
        assert pin['sameGeneration'] is True and 0<=pin['afterRawVmToPinMs']<=1000
        assert pin['startToPinMs']>=pin['afterRawVmToPinMs']
    assert a['committedRealFrames']==['running','paused','expired','resumed']
    assert a['pauseStableRealMs']>=2200 and a['expiryRemaining']==0 and a['measuredOverrunSeconds']>12 and 0<=a['alertLateMs']<=5000
    assert len(a['savedMeasuredRests'])==3
    for sample in a['sampledSeconds']:
        assert max(0,sample['expectedMin']-1)<=sample['visibleRemaining']<=sample['expectedMax']+1
        assert abs(sample['visibleActiveRowRemaining']-sample['visibleRemaining'])<=1
    for suffix in ['long','running','paused','expired','resumed']:
        assert (root/('native-live-qa-timer-'+suffix+'.png')).stat().st_size>0,suffix
    entry=a['sessionEntryViewport']
    assert entry['sameFocusedOwnedWorkout'] is True and entry['actualOverlayClear'] is True and entry['fullViewport'] is True
    assert entry['titleVisible'] is True and entry['stableMs']>=200 and entry['elapsedMs']<=5000
elif mode=='cleanup':
    import json,pathlib,sys
    root=pathlib.Path(sys.argv[1]);a=json.loads((root/'native-live-qa-timer-cleanup.json').read_text())
    assert a['stage']=='verified'
    for key in ['newProcessDefaultVisible','onlyAddedSessionDeleted','originalHashAndRoutineUnchanged','queueEmpty','defaultRestored']:
        assert a[key] is True,key
    assert json.loads((root/'web-timer-absent.json').read_text())=={'absent':True}
else:
    raise SystemExit("Unknown local evidence gate")
