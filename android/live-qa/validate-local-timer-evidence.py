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

def verify_keyboard_input(m):
    flags={'onePhysicalFieldTap','oneActualSetText','sameNativeDialogAndToken','sameSemanticField',
        'exactFreshPreTapDialog','postFocusGeometryStable','allFinalNodePredicates','sameOwnedTimeline','exactTenReadback','sameSemanticNativeReadback','phaseAwareNonActionMarkers','positiveOwnedFieldIntersection'}
    assert set(m)==flags|{'elapsedMs','stableMs','readbackElapsedMs','preTapElapsedMs'}
    assert all(m[k] is True for k in flags)
    assert all(type(m[k]) is int for k in ('elapsedMs','stableMs','readbackElapsedMs','preTapElapsedMs'))
    assert 200<=m['stableMs']<=m['elapsedMs']<=5000 and 0<=m['readbackElapsedMs']<=5000 and 0<=m['preTapElapsedMs']<=5000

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
        'exactFreshPreTapDialog','postFocusGeometryStable','allFinalNodePredicates','sameOwnedTimeline','exactTenReadback','sameSemanticNativeReadback','phaseAwareNonActionMarkers','positiveOwnedFieldIntersection'}
    source={**dict.fromkeys(flags,True),'elapsedMs':400,'stableMs':200,'readbackElapsedMs':100,'preTapElapsedMs':400}
    tests=0
    verify_keyboard_input(source);tests+=1
    for key,val in [(k,False) for k in flags]+[('elapsedMs',5001),('elapsedMs',True),('stableMs',199),
        ('stableMs',401),('readbackElapsedMs',5001),('readbackElapsedMs',-1),('preTapElapsedMs',5001),('unknown',True)]:
        bad=deepcopy(source);bad[key]=val
        try:verify_keyboard_input(bad)
        except (AssertionError,KeyError):tests+=1
        else:raise AssertionError('Keyboard input receipt negative accepted')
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
    verify_keyboard_input(a['focusedDefaultInput'])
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
        assert 'localNavigationVenue' not in a
    else:
        assert json.loads((root/'local-navigation-mode.json').read_text())=={'mode':'accessibility-page','alternateLocalOnly':True}
        assert a['localNavigationVenue']=='platform-accessibility-page' and a['localPhysicalRevealCount']==0
        verify_local_modal(a,'OVERRIDE','overrideModal','overrideModalIme')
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
        for field in fields:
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
