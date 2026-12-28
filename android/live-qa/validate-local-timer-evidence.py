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

mode=sys.argv.pop(1)
if mode=='layout':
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
