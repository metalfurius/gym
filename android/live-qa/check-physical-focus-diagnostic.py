#!/usr/bin/env python3
"""Validate only the closed read-only focus diagnostic, never timer acceptance.

Synthetic self-tests establish schema/privacy/source placement only. The real
physical journey stays mandatory. The exact local physical first-load route
keeps the original predicate as diagnostic only and requires separate strict
focused-field and actual shown-IME admission. Other generic paths are unchanged.
"""
from copy import deepcopy
import json
from pathlib import Path
import sys

ROOT_KEYS = {'activeRootPresent','activeRootIsApp','activeExpectedWindowMatches','fallbackRequested',
             'expectedApplicationWindows','fallbackAppRoots'}
NODE_FLAGS = {'visible','enabled','editable','focused','clickable','actionClick','scrollable','exactText',
              'exactDescription','exactHint','containsLiteralText','containsLiteralDescription','containsLiteralHint',
              'samePreTapPath','samePreTapBounds'}
NODE_KEYS = NODE_FLAGS | {'depth','rect'}
CLAUSES = {'treeAvailable','expectedTreeWindow','exactLiteralPresent','visibleExactLiteralPresent',
           'visibleEditableExactLiteralPresent','visibleFocusedEditableExactLiteralPresent'}
SHAPE_FLAGS = {'treeAvailable','expectedTreeWindow','preTapWindowMatches','predicateReady','singleExactAndFocused',
               'focusedAndLabelBoundsEqual','labelImmediatePassiveChild','focusedSamePreTapPath','focusedSamePreTapBounds'}
COUNTS = {'nodeCount','imeWindowCount','predicateMatchCount','visibleEditableMatchCount',
          'visibleFocusedEditableMatchCount','visibleFocusedEditableCount','relatedCandidateCount'}
SHAPE_KEYS = SHAPE_FLAGS | COUNTS | {'category','root','rootBounds','expectedAppWindow','imeWindows','candidates',
                                    'clauses','failedClauses','listBounds','focusRelation','elapsedMs'}
SCOPE_FLAGS = {'authOwnerMatches','authGenerationSame','rawDraftMatchesPreTap','rawDraftOwnedUnsubmitted','rawThreeRows',
               'rawQueueEmpty','rawDefaultTwelve','rawTimerSameTimeline','rawTimerSecondTwelve','vmOwnerMatches',
               'vmOwnerGenerationMatches','vmDraftMatchesCurrentRaw','vmDraftMatchesPreTap','vmDefaultTwelve',
               'vmTimerSameTimeline','lifecycleResumed','activityFocused','screenSession','vmBusy','vmMessagePresent',
               'sameNativeWindow','sameNativeDecor','sameNativeToken','nativeAttached','nativeShown','nativeFocused','nativeExpectedWindow'}
SCOPE_KEYS = SCOPE_FLAGS | {'nativeImeShown','nativeRootBounds'}
RECEIPT_KEYS = {'field','mode','diagnosticOnly','originalPredicatePassed','originalWaitBudgetMs','actualPhysicalTapReturned',
                'preTapExpectedWindow','preTap','polls','diagnosticErrors','elapsedMs','scopeBeforeTap','scopeAfterWait','states'}
CATEGORIES = {'exact-focus-not-ready','exact-focus-ready','active-root-unavailable','security',
              'expected-app-window-not-unique','tree-bound','tree-or-focus-error'}
RELATIONS = {'UNAVAILABLE','AMBIGUOUS','DIRECT','IMMEDIATE_CHILD','DESCENDANT','DISJOINT'}

def integer(v, low=0, high=2**31-1):
    assert type(v) is int and low <= v <= high

def rect(v, nullable=False):
    if nullable and v is None:return
    assert type(v) is list and len(v)==4
    for n in v:integer(n, -100000, 100000)
    assert v[0]<=v[2] and v[1]<=v[3]

def boolean_fields(d, names):
    for key in names:assert type(d[key]) is bool, key

def node(d, ancestor=False, candidate=False):
    assert type(d) is dict
    extras=({'containsNodeBounds'} if ancestor else set()) | ({'ancestors'} if candidate else set())
    assert set(d)==NODE_KEYS|extras
    integer(d['depth'],0,40);rect(d['rect']);boolean_fields(d,NODE_FLAGS)
    if ancestor:assert type(d['containsNodeBounds']) is bool
    if candidate:
        assert type(d['ancestors']) is list and len(d['ancestors'])<=6
        for x in d['ancestors']:node(x,ancestor=True)

def scope(d):
    if d is None:return
    assert type(d) is dict and set(d)==SCOPE_KEYS
    boolean_fields(d,SCOPE_FLAGS)
    assert d['nativeImeShown'] is None or type(d['nativeImeShown']) is bool
    rect(d['nativeRootBounds'])

def shape(d):
    assert type(d) is dict and set(d)==SHAPE_KEYS
    boolean_fields(d,SHAPE_FLAGS)
    for key in COUNTS:integer(d[key],0,2048)
    integer(d['elapsedMs']);assert d['category'] in CATEGORIES and d['focusRelation'] in RELATIONS
    rect(d['rootBounds'],True);rect(d['listBounds'],True)
    root=d['root']
    assert root is None or (type(root) is dict and set(root)==ROOT_KEYS)
    if root is not None:
        boolean_fields(root,ROOT_KEYS-{'expectedApplicationWindows','fallbackAppRoots'})
        for k in ('expectedApplicationWindows','fallbackAppRoots'):
            if root[k] is not None:integer(root[k],0,64)
    w=d['expectedAppWindow']
    if w is not None:
        assert type(w) is dict and set(w)=={'application','active','focused','rect'}
        boolean_fields(w,{'application','active','focused'});rect(w['rect'])
    assert type(d['imeWindows']) is list and len(d['imeWindows'])==min(4,d['imeWindowCount'])
    for w in d['imeWindows']:
        assert type(w) is dict and set(w)=={'rect','active','focused'}
        boolean_fields(w,{'active','focused'});rect(w['rect'])
    assert type(d['candidates']) is list and len(d['candidates'])==min(6,d['relatedCandidateCount'])
    for c in d['candidates']:node(c,candidate=True)
    clauses=d['clauses'];assert type(clauses) is dict and set(clauses)==CLAUSES
    boolean_fields(clauses,CLAUSES)
    assert type(d['failedClauses']) is list and len(set(d['failedClauses']))==len(d['failedClauses'])
    assert set(d['failedClauses'])=={k for k,v in clauses.items() if not v}
    assert clauses['treeAvailable']==d['treeAvailable'] and clauses['expectedTreeWindow']==d['expectedTreeWindow']
    assert clauses['exactLiteralPresent']==(d['predicateMatchCount']>0)
    assert clauses['visibleEditableExactLiteralPresent']==(d['visibleEditableMatchCount']>0)
    assert clauses['visibleFocusedEditableExactLiteralPresent']==(d['visibleFocusedEditableMatchCount']>0)
    if d['category'] in ('exact-focus-ready','exact-focus-not-ready'):
        assert d['predicateReady']==(d['visibleFocusedEditableMatchCount']>0)
        assert (d['category']=='exact-focus-ready')==d['predicateReady']
    else:assert not d['predicateReady']
    if not d['treeAvailable']:
        assert d['rootBounds'] is None and d['listBounds'] is None and d['focusRelation']=='UNAVAILABLE'
        assert not any(d[k] for k in COUNTS)

def verify(d):
    assert type(d) is dict and set(d)==RECEIPT_KEYS
    assert d['field']=='THIRD_LOAD' and d['mode']=='PHYSICAL_FIRST_LOAD'
    assert d['diagnosticOnly'] is True and d['actualPhysicalTapReturned'] is True
    assert type(d['originalPredicatePassed']) is bool and type(d['preTapExpectedWindow']) is bool
    assert type(d['originalWaitBudgetMs']) is int and d['originalWaitBudgetMs']==5000
    integer(d['polls'],1);integer(d['diagnosticErrors'],0,d['polls']);integer(d['elapsedMs'])
    if d['preTap'] is not None:node(d['preTap'])
    scope(d['scopeBeforeTap']);scope(d['scopeAfterWait'])
    states=d['states'];assert type(states) is list and len(states)<=8
    previous=-1
    for x in states:
        shape(x);assert previous<=x['elapsedMs']<=d['elapsedMs'];previous=x['elapsedMs']
    if d['originalPredicatePassed'] and states and d['diagnosticErrors']==0:assert states[-1]['predicateReady']
    # False/unknown scope or predicate facts are valid diagnostic evidence,
    # never promoted to an accepted input or a passed product gate here.

def source_contract():
    source=Path(__file__).parents[1]/'app/src/androidTest/java/es/codeoverdose/gym/NativeRealTimerJourneyTest.kt'
    s=source.read_text()
    actual=s
    from hashlib import sha256
    # Exact inverse of the partial row drag and installed venue first; older pins unchanged.
    partial_row_projection=(Path(__file__).parent/'focused-partial-row-source-projection.json').read_bytes()
    assert sha256(partial_row_projection).hexdigest()=='260cb6a021fa992169a627502b869022b6b6d3b5b1a3ddf648821997c264c8ec'
    for old,new,count in reversed(json.loads(partial_row_projection)['kotlin']):
        assert new and s.count(new)==count;s=s.replace(new,old)
    terminal_projection=(Path(__file__).parent/'physical-terminal-reverse-source-projection.json').read_bytes()
    assert sha256(terminal_projection).hexdigest()=='8d26d80e733463bc6408687be649fa7610b624646514cbe688e7662b8c4621f5'
    for old,new,count in reversed(json.loads(terminal_projection)['kotlin']):
        assert new and s.count(new)==count;s=s.replace(new,old)
    assert sha256(s.encode()).hexdigest()=='0de3d21e7b2ce43af6840df501333f5f22f5ebd6ac5ce214a17e833a7253b5e6'
    row_navigation_projection=(Path(__file__).parent/'second-row-navigation-source-projection.json').read_bytes()
    assert sha256(row_navigation_projection).hexdigest()=='7d263a8e92835f88b55e946fff1c3668679666a2a0471f13c11770c173d453e6'
    for old,new,count in reversed(json.loads(row_navigation_projection)['kotlin']):
        assert new and s.count(new)==count;s=s.replace(new,old)
    assert sha256(s.encode()).hexdigest()=='eace835a55b26994ebb45ea2ae5fd69e8031690030e647272f24812d86e092dd'
    projection=(Path(__file__).parent/'session-ime-source-projection.json').read_bytes()
    assert sha256(projection).hexdigest()=='0f92db16443f4a586c9ba5590d5de5d49be656d2ec23355da23a1ca37c3d855b'
    for old,new,count in reversed(json.loads(projection)['kotlin']):
        assert new and s.count(new)==count;s=s.replace(new,old)
    assert sha256(s.encode()).hexdigest()=='2d428a037008fed97e1206db57e80a4e3a9d0dd1eb9ce19dabc878ba0d13614a'
    assert s.count('tracePhysicalThirdLoad=!accessibilityNavigation')==1
    assert 'typed(2,true,"14",traceThirdLoad=accessibilityNavigation,tracePhysicalThirdLoad=!accessibilityNavigation,' in s
    assert 'physicalFirstExpected=if(BuildConfig.LOCAL_TIMER_QA && !accessibilityNavigation)two else null);typed(2,false,"10")' in s
    block=s.split('            if(tracePhysicalThirdLoad){',1)[1].split('            }else if(!traceThirdLoad)',1)[0]
    wait=block.split('                    waitReal{',1)[1].split('                }finally{',1)[0]
    assert wait.count('tree(true,originalWindow)')==1 and 'ready(snapshot)' in wait
    assert 'physicalFocusAdmission=coherent;strictOriginalPredicate=actualReady;physicalFocusDeadline=started+5000L' in wait
    assert 'if(physicalFirst){strictPassed=true;passed=strictOriginalPredicate}else passed=true' in wait and '}else actualReady' in wait and 'waitReal(' not in wait
    assert 'val snapshot=checkNotNull(observed)' in wait and 'snapshot.focusedWorkoutField(LocalWorkoutField.THIRD_LOAD,checkNotNull(tap))' in wait
    assert 'native.ime==true && ime.shown==true && ime.count==1' in wait and 'physical-third-load-strict-focus-ready' in block
    assert 'states.size<7' in wait and 'physicalThirdLoadFocusShape(observed,originalWindow,tap,category,actualReady)' in wait
    assert not any(x in wait for x in ('record(', 'writeText(', 'setFocusedText(', 'performAction(', 'click(', 'SystemClock.sleep('))
    assert 'observeFieldRoot=priorObserve;fieldRootReceipt=priorRootReceipt' in block
    assert block.count('record(')==1 and block.index('record(')>block.index('finally{')
    assert 'if(workoutField==null)return snapshot.nodes.any{it.visible && it.editable && it.focused && predicate(it)}' in s
    assert '}else if(!traceThirdLoad)waitReal{runCatching{ready(tree(true,originalWindow))}.getOrDefault(false)}' in s
    assert 'val focused=t.nodes.single{it.visible && it.editable && it.focused && predicate(it)}' in s
    assert 'setFocusedText(focused,value,t.windowId)' in s
    block=actual.split('            if(tracePhysicalThirdLoad){',1)[1].split('            }else if(physicalFirstReps)',1)[0]
    wait=block.split('                    waitReal{',1)[1].split('                }finally{',1)[0]
    assert wait.count('tree(true,originalWindow,postDragRoles=physicalFirst)')==1 and 'ready(snapshot)' in wait
    assert 'val coherent=observed?.let{physicalReady(it,started)}' in wait
    assert 'physicalThirdLoadFocusShape(observed,originalWindow,tap,category,actualReady)' in wait and 'states.size<7' in wait
    assert not any(x in wait for x in ('record(', 'writeText(', 'setFocusedText(', 'performAction(', 'click(', 'SystemClock.sleep('))
    assert block.count('record(')==1 and block.index('record(')>block.index('finally{')
    return 18

def self_test():
    shape_sample={k:False for k in SHAPE_FLAGS}
    shape_sample.update({k:0 for k in COUNTS})
    clauses={k:False for k in CLAUSES}
    shape_sample.update(category='expected-app-window-not-unique',root=None,rootBounds=None,expectedAppWindow=None,
                        imeWindows=[],candidates=[],clauses=clauses,failedClauses=sorted(CLAUSES),listBounds=None,
                        focusRelation='UNAVAILABLE',elapsedMs=5000)
    receipt=dict(field='THIRD_LOAD',mode='PHYSICAL_FIRST_LOAD',diagnosticOnly=True,originalPredicatePassed=False,
                 originalWaitBudgetMs=5000,actualPhysicalTapReturned=True,preTapExpectedWindow=False,preTap=None,
                 polls=20,diagnosticErrors=0,elapsedMs=5001,scopeBeforeTap=None,scopeAfterWait=None,states=[shape_sample])
    verify(receipt);tests=1
    known_node={k:False for k in NODE_FLAGS};known_node.update(depth=5,rect=[34,221,155,291])
    known_scope={k:False for k in SCOPE_FLAGS};known_scope.update(nativeImeShown=None,nativeRootBounds=[0,0,320,640])
    d=deepcopy(receipt);d.update(preTapExpectedWindow=True,preTap=known_node,scopeBeforeTap=known_scope,scopeAfterWait=known_scope)
    verify(d);tests+=1
    # A legitimate direct representation can be ready; a passive-label
    # representation is captured honestly but must remain predicate false.
    for direct in (True,False):
        d=deepcopy(receipt);x=d['states'][0]
        x.update(treeAvailable=True,expectedTreeWindow=True,preTapWindowMatches=True,rootBounds=[0,0,320,640],nodeCount=3,
                 predicateMatchCount=1,visibleEditableMatchCount=int(direct),visibleFocusedEditableMatchCount=int(direct),
                 visibleFocusedEditableCount=1,predicateReady=direct,focusRelation='DIRECT' if direct else 'IMMEDIATE_CHILD',
                 singleExactAndFocused=True,focusedAndLabelBoundsEqual=True,labelImmediatePassiveChild=not direct,
                 focusedSamePreTapPath=True,focusedSamePreTapBounds=True,category='exact-focus-ready' if direct else 'exact-focus-not-ready')
        x['clauses']={k:True for k in CLAUSES}
        x['clauses']['visibleEditableExactLiteralPresent']=direct;x['clauses']['visibleFocusedEditableExactLiteralPresent']=direct
        x['failedClauses']=[k for k,v in x['clauses'].items() if not v]
        d['originalPredicatePassed']=direct;verify(d);tests+=1
    invalid=[('diagnosticOnly',False),('field','THIRD_REPS'),('mode','ACCESSIBILITY'),('originalWaitBudgetMs',5001),
             ('actualPhysicalTapReturned',False),('polls',True),('diagnosticErrors',21),('elapsedMs',-1),('unknown','leak'),
             ('preTap',{'text':'secret'}),('scopeBeforeTap',{'uid':'secret'}),('states',[shape_sample]*9)]
    for key,value in invalid:
        d=deepcopy(receipt);d[key]=value
        try:verify(d)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Receipt negative accepted: '+key)
    for key,value in [('category','raw exception'),('root',{'package':'secret'}),('focusRelation','OTHER'),('predicateReady',True),
                      ('nodeCount',True),('elapsedMs',-1),('elapsedMs',5002),('failedClauses',[]),('candidates',[{'text':'secret'}]),
                      ('imeWindows',[{'title':'secret'}]),('clauses',{'visible':True}),('unknown','leak')]:
        d=deepcopy(receipt);d['states'][0][key]=value
        try:verify(d)
        except (AssertionError,KeyError,TypeError):tests+=1
        else:raise AssertionError('Shape negative accepted: '+key)
    d=deepcopy(receipt);d['scopeBeforeTap']=dict(known_scope,uid='secret')
    try:verify(d)
    except (AssertionError,KeyError,TypeError):tests+=1
    else:raise AssertionError('Scope leak accepted')
    tests+=source_contract()
    print(f'Physical focus diagnostic self-test: {tests} checks passed (no input/release acceptance)')

if __name__=='__main__':
    if sys.argv[1:] == ['--self-test']:self_test()
    elif len(sys.argv)==2:
        report=json.loads(Path(sys.argv[1]).read_text());verify(report['physicalThirdLoadFocusReadiness'])
        print('Physical focus diagnostic schema valid (not input/release acceptance)')
    else:raise SystemExit('Use --self-test or an actual timer report JSON')
