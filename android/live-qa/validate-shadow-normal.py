#!/usr/bin/env python3
"""Additional closed shadow provenance/action receipt; the original normal validator remains mandatory."""
import copy
import json
import math
import sys
from pathlib import Path

def exact(a, keys):
    assert isinstance(a,dict) and set(a)==set(keys)

def integer(x):
    assert type(x) is int
    return x

def rect(r):
    assert type(r) is list and len(r)==4 and all(type(x) is int for x in r)
    assert r[0]<r[2] and r[1]<r[3]
    return r

def inside(a,b):
    return b[0]<=a[0]<a[2]<=b[2] and b[1]<=a[1]<a[3]<=b[3]

def require_true(a,keys):
    assert all(a[k] is True for k in keys)

def remaining(start,t):
    return (max(0,12000-(t-start))+999)//1000

def verify(a,normal,layout):
    flags={"exactPreparedLayout","differentActualProcess","legacyNormalEvidenceComplete"}
    exact(a,flags|{"schemaVersion","scenario","producer","taps","preStartSwipes","postStartSwipes","swipeProofs","density","cancel","screenshot"})
    assert type(a["schemaVersion"]) is int and a["schemaVersion"]==1
    assert a["scenario"]=="normal-shadow" and a["producer"]=="NativeNormalShadowJourneyTest"
    require_true(a,flags)
    assert type(a["density"]) in (int,float) and 0<a["density"]<=10
    density=a["density"]
    assert normal["stage"]=="normal-probe-verified" and normal["normalProbePassed"] is True
    assert normal["testProcess"]==layout["testProcess"] and normal["realTestProcess"]!=layout["testProcess"]
    assert layout["stage"]=="layout-verified" and normal["screenWidthDp"]==411 and normal["fontScale"]==1
    require_true(normal,["noPostStartTestSwipe","realCancelVerified","cleanupVerified","preparedHashRestored","serializedDraftRestored",
        "originalFilesRoutineQueueUnchanged","ownerSettingsRestored","rawVmAbsentAndDraftRestored","interactiveWindowFlagsRestored","networkRestored"])
    taps=a["taps"]
    assert type(taps) is list and len(taps)==4 and [x["kind"] for x in taps]==["HOME","ROW","OPTIONS","CANCEL"]
    previous=0
    for i, t in enumerate(taps):
        exact(t,{"kind","lowElapsedMs","highElapsedMs","actualPhysicalTap","sameFreshSource","freshGapMs","nativePopup",
                 "labelBounds","actionBounds","rootBounds","listBounds","targetRefreshedReciprocal","searchStartMs",
                 "searchDeadlineMs","slot","firstFreshMs","secondFreshMs","targetRefreshMs"})
        require_true(t,["actualPhysicalTap","sameFreshSource","targetRefreshedReciprocal"])
        assert t["nativePopup"] is (i==3)
        low,high=integer(t["lowElapsedMs"]),integer(t["highElapsedMs"])
        search,end,slot,first,second,refreshed=map(integer,(t["searchStartMs"],t["searchDeadlineMs"],t["slot"],
            t["firstFreshMs"],t["secondFreshMs"],t["targetRefreshMs"]))
        assert 0<search and previous<=search<=first<=second<=refreshed<=low<=high<=end
        assert end-search==5000 and 0<=slot<7
        previous=high
        gap=integer(t["freshGapMs"])
        assert gap==second-first and 200<=gap<=5000
        label,action,root=map(rect,(t["labelBounds"],t["actionBounds"],t["rootBounds"]))
        assert inside(label,action) and inside(action,root)
        assert action[2]-action[0]>=48*density and action[3]-action[1]>=48*density
        if i<2:
            viewport=rect(t["listBounds"]);assert inside(action,viewport) and inside(viewport,root)
            if i==1:
                margin=math.ceil(4*density)
                assert viewport[1]+margin<=action[1] and action[3]<=viewport[3]-margin
        else:assert t["listBounds"] is None
    swipes=a["swipeProofs"]
    assert type(swipes) is list and integer(a["preStartSwipes"])==len(swipes) and len(swipes)<=3 and integer(a["postStartSwipes"])==0
    row_tap=taps[1]
    anchor=normal["anchorAfterStart"]
    assert row_tap["actionBounds"]==anchor["beforeRow"] and row_tap["listBounds"]==anchor["beforeList"]
    prior=taps[0]["highElapsedMs"];prior_slot=-1
    for s in swipes:
        exact(s,{"lowElapsedMs","highElapsedMs","x","fromY","toY","steps","pathBounds","listBounds","safeBounds","sameFreshListSource",
                 "settledMs","slot","searchStartMs","searchDeadlineMs"})
        assert s["sameFreshListSource"] is True and integer(s["steps"])==24
        low,high,settled,slot,search,end=map(integer,(s["lowElapsedMs"],s["highElapsedMs"],s["settledMs"],s["slot"],s["searchStartMs"],s["searchDeadlineMs"]))
        assert search==row_tap["searchStartMs"] and end==row_tap["searchDeadlineMs"]
        assert prior_slot<slot<row_tap["slot"] and 0<=slot<7
        assert search<=low and prior<=low<=high<=settled<=row_tap["firstFreshMs"] and high+300<=settled<=end
        assert end-low>=1740
        prior=settled;prior_slot=slot
        x,fy,ty=map(integer,(s["x"],s["fromY"],s["toY"]))
        assert abs(fy-ty)>=math.ceil(96*density)
        p,l,safe=map(rect,(s["pathBounds"],s["listBounds"],s["safeBounds"]))
        assert p==[x-1,min(fy,ty),x+2,max(fy,ty)+1] and inside(p,l) and inside(p,safe)
    cancel=a["cancel"]
    cf={"sameOwnedRawVmTimerNull","actualPopupGone","boundPopupViewTokenWindowAbsent","noReplacementPopup",
        "stillRunningBeforeRealCancel","exactMeasuredLeafOnly","notesAbsent"}
    exact(cancel,cf|{"startElapsedMs","cancelTapLowMs","cancelTapHighMs","rawNullObservedMs","measuredSeconds","measurementMin","measurementMax"})
    require_true(cancel,cf)
    start,lo,hi,observed,measured,lower,upper=map(integer,(cancel["startElapsedMs"],cancel["cancelTapLowMs"],
        cancel["cancelTapHighMs"],cancel["rawNullObservedMs"],cancel["measuredSeconds"],cancel["measurementMin"],cancel["measurementMax"]))
    assert start>=taps[1]["lowElapsedMs"] and lo==taps[3]["lowElapsedMs"] and hi==taps[3]["highElapsedMs"] and start<=lo<=hi<=observed
    assert lower==(lo-start)//1000 and upper==(observed-start)//1000 and lower<=measured<=upper and 0<=measured<12
    assert lo-start<12000
    values=normal["sampledSeconds"]
    assert type(values) is list and 5<=len(values)<=64
    distinct=set()
    previous=None;last_change=0
    for sample in values:
        assert integer(sample["durationSeconds"])==integer(sample["rawDuration"])==12
        assert integer(sample["accumulatedMs"])==integer(sample["rawAccumulatedMs"])==0
        assert integer(sample["startElapsedMs"])==integer(sample["rawStartElapsedMs"])==start
        require_true(sample,["rawGenerationMatches","rawOwnerCaptureMatches","vmGenerationMatches","sameBoot","rawRunning","rawScheduled","resumedOwnedWorkout"])
        assert sample["rawNotified"] is False
        low,high,rlo,rhi=map(integer,(sample["lowElapsedMs"],sample["highElapsedMs"],sample["rawSampleLow"],sample["rawSampleHigh"]))
        assert start<=low<=high<=rlo<=rhi<=taps[2]["lowElapsedMs"]
        assert integer(sample["sampleElapsedMs"])==high-start and high-start<12000
        assert integer(sample["expectedMin"])==remaining(start,high) and integer(sample["expectedMax"])==remaining(start,low)
        shown,row,measured_now,raw=map(integer,(sample["visibleRemaining"],sample["visibleActiveRowRemaining"],sample["visibleMeasured"],sample["rawRemainingSeconds"]))
        assert 0<shown<=12 and 0<row<=12 and max(0,remaining(start,high)-1)<=shown<=remaining(start,low)+1 and abs(shown-row)<=1
        assert remaining(start,rhi)<=raw<=remaining(start,rlo)
        assert max(0,(low-start)//1000-1)<=measured_now<=(high-start)//1000+1
        pin,row_bounds,list_bounds=map(rect,(sample["counterBounds"],sample["activeRowBounds"],sample["listBounds"]))
        assert pin[3]<=list_bounds[1] and inside(row_bounds,list_bounds)
        if previous is None:last_change=high
        else:
            assert 0<=previous[0]-shown<=1 and 0<=high-previous[1]<=1500
            if shown!=previous[0]:last_change=high
            else:assert high-last_change<=1500
        previous=(shown,high);distinct.add(shown)
    assert len(distinct)>=5 and integer(normal["distinctVisibleSeconds"])==len(distinct)
    screenshot=a["screenshot"]
    sf={"sameBoundRootWindow","pinRowMeasuredVisible","committedFrame"}
    exact(screenshot,sf|{"frameStartMs","frameDeadlineMs","beforeElapsedMs","afterElapsedMs"})
    require_true(screenshot,sf)
    fs,fd,fl,fh=map(integer,(screenshot["frameStartMs"],screenshot["frameDeadlineMs"],screenshot["beforeElapsedMs"],screenshot["afterElapsedMs"]))
    assert fd-fs==5000 and values[-1]["rawSampleHigh"]<=fs<=fl<=fh<=fd and fh<=taps[2]["searchStartMs"]
    pins=normal["directStartPins"]
    assert isinstance(pins,list) and len(pins)==1 and integer(pins[0]["afterRawVmToPinMs"]) in range(1001)
    assert pins[0]["set"]==1 and pins[0]["duration"]==12 and pins[0]["sameGeneration"] is True
    return True

# Current successful shadow adds exactly the canonical START draft proof
# and cancellation baseline. Project only these new fields/version to the
# unchanged original success verifier; no clock/window/anchor/cleanup edits.
def verify_canonical_success(a,normal,layout):
    assert isinstance(a,dict) and integer(a["schemaVersion"])==2
    proof=a["startReset"]
    exact(proof,{"baseline","preparedResetWouldChange","rawResetExact","vmResetExact","rawPreparedExact","vmPreparedExact","sameRawVmCanonicalReset",
                 "observationIndex","observationCount","readinessElapsedMs"})
    index,total,elapsed=map(integer,(proof["observationIndex"],proof["observationCount"],proof["readinessElapsedMs"]))
    assert 1<=total<=101 and index==total-1 and 50*index<=elapsed<=5000
    assert proof["baseline"]=="START_RESET" and type(proof["preparedResetWouldChange"]) is bool
    require_true(proof,["rawResetExact","vmResetExact","sameRawVmCanonicalReset"])
    assert proof["rawPreparedExact"] is (not proof["preparedResetWouldChange"])
    assert proof["vmPreparedExact"] is (not proof["preparedResetWouldChange"])
    projected=dict(a)
    projected.pop("startReset");projected["schemaVersion"]=1
    cancel=dict(projected["cancel"])
    assert cancel.pop("measurementFromCanonicalStartReset") is True
    projected["cancel"]=cancel
    assert verify(projected,normal,layout)
    pin=normal["directStartPins"][0]
    start=integer(projected["cancel"]["startElapsedMs"])
    start_to_pin,after_raw_vm=map(integer,(pin["startToPinMs"],pin["afterRawVmToPinMs"]))
    assert start_to_pin>=after_raw_vm>=0
    pin_seen=start+start_to_pin
    confirmed=pin_seen-after_raw_vm
    assert integer(a["taps"][1]["highElapsedMs"])+elapsed<=confirmed<=pin_seen<=integer(normal["sampledSeconds"][0]["lowElapsedMs"])
    assert integer(projected["cancel"]["measuredSeconds"])>0
    return True

def canonical_success_self_test(legacy,normal,layout):
    normal=copy.deepcopy(normal)
    # Current-only proof: physical row tap high=1000, actual raw/VM
    # confirmation=1170, pin=1180, and first real sample low=1200.
    normal["directStartPins"][0]["startToPinMs"]=180
    normal["sampledSeconds"][0].update(lowElapsedMs=1200,highElapsedMs=1210,rawSampleLow=1210,
        rawSampleHigh=1211,sampleElapsedMs=210)
    base=copy.deepcopy(legacy);base["schemaVersion"]=2
    base["startReset"]={"baseline":"START_RESET","preparedResetWouldChange":True,"rawResetExact":True,"vmResetExact":True,
                        "rawPreparedExact":False,"vmPreparedExact":False,"sameRawVmCanonicalReset":True,
                        "observationIndex":2,"observationCount":3,"readinessElapsedMs":170}
    base["cancel"]["measurementFromCanonicalStartReset"]=True
    assert verify_canonical_success(base,normal,layout);count=1
    same=copy.deepcopy(base);same["startReset"].update(preparedResetWouldChange=False,rawPreparedExact=True,vmPreparedExact=True)
    assert verify_canonical_success(same,normal,layout);count+=1
    candidates=[copy.deepcopy(legacy)]
    for route,path,value in [
        ("a",("schemaVersion",),1),("a",("startReset","baseline"),"PREPARED"),("a",("startReset","preparedResetWouldChange"),False),
        ("a",("startReset","preparedResetWouldChange"),1),("a",("startReset","rawResetExact"),False),
        ("a",("startReset","vmResetExact"),False),("a",("startReset","sameRawVmCanonicalReset"),False),
        ("a",("startReset","observationIndex"),1),("a",("startReset","observationCount"),129),
        ("a",("startReset","readinessElapsedMs"),5001),
        ("a",("startReset","readinessElapsedMs"),99),("a",("startReset","readinessElapsedMs"),171),
        ("n",("directStartPins",0,"startToPinMs"),9),("n",("directStartPins",0,"startToPinMs"),179),
        ("n",("directStartPins",0,"startToPinMs"),205),("n",("directStartPins",0,"startToPinMs"),211),
        ("n",("directStartPins",0,"startToPinMs"),True),("a",("taps",1,"highElapsedMs"),1001),
        ("a",("cancel","measuredSeconds"),0),
        ("a",("startReset","rawPreparedExact"),True),("a",("startReset","vmPreparedExact"),True),
        ("a",("startReset","rawPreparedExact"),None),("a",("cancel","measurementFromCanonicalStartReset"),False),
        ("a",("cancel","exactMeasuredLeafOnly"),False),("a",("cancel","measuredSeconds"),5),
        ("n",("cleanupVerified",),False),("n",("anchorAfterStart","beforeRow"),[10,221,100,271]),
    ]:
        a,n=copy.deepcopy(base),copy.deepcopy(normal);dest=a if route=="a" else n
        for key in path[:-1]:dest=dest[key]
        dest[path[-1]]=value
        try:verify_canonical_success(a,n,layout)
        except (AssertionError,TypeError,KeyError,IndexError):count+=1
        else:raise AssertionError("Invalid canonical shadow success admitted")
    a=copy.deepcopy(base);a["startReset"].update(observationIndex=101,observationCount=102,readinessElapsedMs=5000);candidates.append(a)
    a=copy.deepcopy(base);del a["startReset"];candidates.append(a)
    a=copy.deepcopy(base);del a["cancel"]["measurementFromCanonicalStartReset"];candidates.append(a)
    a=copy.deepcopy(base);a["startReset"]["rawDraft"]="private";candidates.append(a)
    for a in candidates:
        try:verify_canonical_success(a,normal,layout)
        except (AssertionError,TypeError,KeyError,IndexError):count+=1
        else:raise AssertionError("Missing or unclosed canonical shadow success admitted")
    print(f"Normal shadow canonical START success {count} controls passed")

def read(path):
    def pairs(items):
        result={}
        for k,v in items:
            assert k not in result
            result[k]=v
        return result
    with Path(path).open("rb") as file:
        data=file.read(1024*1024+1)
    assert 0<len(data)<=1024*1024
    return json.loads(data,object_pairs_hook=pairs)

def self_test():
    base={"schemaVersion":1,"scenario":"normal-shadow","producer":"NativeNormalShadowJourneyTest",
          "exactPreparedLayout":True,"differentActualProcess":True,"legacyNormalEvidenceComplete":True,
          "density":1,"taps":[],"preStartSwipes":0,"postStartSwipes":0,"swipeProofs":[],
          "cancel":{"sameOwnedRawVmTimerNull":True,"actualPopupGone":True,"boundPopupViewTokenWindowAbsent":True,"noReplacementPopup":True,
                    "stillRunningBeforeRealCancel":True,"exactMeasuredLeafOnly":True,"notesAbsent":True,"startElapsedMs":1000,"cancelTapLowMs":5900,
                    "cancelTapHighMs":5910,"rawNullObservedMs":5950,"measuredSeconds":4,"measurementMin":4,"measurementMax":4},
          "screenshot":{"sameBoundRootWindow":True,"pinRowMeasuredVisible":True,"committedFrame":True,
                        "frameStartMs":5020,"frameDeadlineMs":10020,"beforeElapsedMs":5050,"afterElapsedMs":5100}}
    for i,(kind,low,search) in enumerate(zip(("HOME","ROW","OPTIONS","CANCEL"),(300,990,5600,5900),(40,320,5350,5620))):
        base["taps"].append({"kind":kind,"lowElapsedMs":low,"highElapsedMs":low+10,"actualPhysicalTap":True,
            "sameFreshSource":True,"freshGapMs":200,"nativePopup":i==3,"targetRefreshedReciprocal":True,
            "searchStartMs":search,"searchDeadlineMs":search+5000,"slot":0,"firstFreshMs":low-210,"secondFreshMs":low-10,
            "targetRefreshMs":low-5,"labelBounds":[10,220,100,270],"actionBounds":[10,220,100,270],
            "rootBounds":[0,0,320,640],"listBounds":[0,200,320,620] if i<2 else None})
    normal={"stage":"normal-probe-verified","normalProbePassed":True,"testProcess":1,"realTestProcess":2,"screenWidthDp":411,"fontScale":1,
            "noPostStartTestSwipe":True,"realCancelVerified":True,"cleanupVerified":True,"preparedHashRestored":True,"serializedDraftRestored":True,
            "originalFilesRoutineQueueUnchanged":True,"ownerSettingsRestored":True,"rawVmAbsentAndDraftRestored":True,
            "interactiveWindowFlagsRestored":True,"networkRestored":True,"sampledSeconds":[],"distinctVisibleSeconds":5,
            "anchorAfterStart":{"beforeRow":[10,220,100,270],"beforeList":[0,200,320,620]},
            "directStartPins":[{"afterRawVmToPinMs":10,"set":1,"duration":12,"sameGeneration":True}]}
    layout={"stage":"layout-verified","testProcess":1}
    for i in range(5):
        low=1000+i*1000;high=low+10;shown=12-i
        normal["sampledSeconds"].append({"durationSeconds":12,"rawDuration":12,"accumulatedMs":0,"rawAccumulatedMs":0,
            "startElapsedMs":1000,"rawStartElapsedMs":1000,"rawGenerationMatches":True,"rawOwnerCaptureMatches":True,"vmGenerationMatches":True,
            "sameBoot":True,"rawRunning":True,"rawScheduled":True,"resumedOwnedWorkout":True,"rawNotified":False,"lowElapsedMs":low,"highElapsedMs":high,
            "rawSampleLow":high,"rawSampleHigh":high+1,"sampleElapsedMs":high-1000,"expectedMin":remaining(1000,high),"expectedMax":remaining(1000,low),
            "visibleRemaining":shown,"visibleActiveRowRemaining":shown,"visibleMeasured":i,"rawRemainingSeconds":shown,
            "counterBounds":[0,100,320,140],"activeRowBounds":[10,220,100,270],"listBounds":[0,200,320,620]})
    assert verify(base,normal,layout)
    count=1
    swiped=copy.deepcopy(base)
    swiped["preStartSwipes"]=1;swiped["taps"][1]["slot"]=1
    swiped["swipeProofs"]=[{"lowElapsedMs":350,"highElapsedMs":400,"settledMs":700,"slot":0,"searchStartMs":320,"searchDeadlineMs":5320,
        "x":160,"fromY":500,"toY":350,"steps":24,"pathBounds":[159,350,162,501],"listBounds":[0,200,320,620],
        "safeBounds":[24,224,296,596],"sameFreshListSource":True}]
    assert verify(swiped,normal,layout);count+=1
    for key,value in (("highElapsedMs",1050),("pathBounds",[160,350,162,501]),("toY",480),("sameFreshListSource",False),("steps",32),
                      ("settledMs",699),("settledMs",781),("slot",1),("searchStartMs",319),("searchDeadlineMs",5321)):
        bad=copy.deepcopy(swiped);bad["swipeProofs"][0][key]=value
        try:verify(bad,normal,layout)
        except (AssertionError,TypeError,KeyError):count+=1
        else:raise AssertionError("Invalid shadow swipe admitted")
    for route,path,value in [
        ("a",("scenario",),"physical"),("a",("producer",),"NativeRealTimerJourneyTest"),("a",("postStartSwipes",),1),
        ("a",("preStartSwipes",),True),("a",("taps",3,"nativePopup"),False),("a",("taps",3,"freshGapMs"),199),
        ("a",("taps",1,"sameFreshSource"),False),("a",("taps",1,"actionBounds"),[10,198,100,248]),
        ("a",("taps",0,"freshGapMs"),199),("a",("taps",1,"freshGapMs"),199),("a",("taps",2,"freshGapMs"),199),
        ("a",("taps",1,"targetRefreshedReciprocal"),False),("a",("taps",1,"targetRefreshMs"),991),
        ("a",("taps",1,"searchDeadlineMs"),5321),("a",("taps",1,"slot"),7),
        ("n",("anchorAfterStart","beforeRow"),[10,221,100,271]),("n",("anchorAfterStart","beforeList"),[0,201,320,620]),
        ("a",("cancel","boundPopupViewTokenWindowAbsent"),False),("a",("cancel","noReplacementPopup"),False),
        ("a",("screenshot","sameBoundRootWindow"),False),("a",("screenshot","pinRowMeasuredVisible"),False),
        ("a",("screenshot","committedFrame"),False),("a",("screenshot","beforeElapsedMs"),5010),
        ("a",("screenshot","afterElapsedMs"),5351),("a",("screenshot","frameDeadlineMs"),10021),
        ("a",("cancel","stillRunningBeforeRealCancel"),False),("a",("cancel","measuredSeconds"),5),
        ("a",("cancel","measurementMax"),5),("a",("cancel","exactMeasuredLeafOnly"),False),
        ("n",("normalProbePassed",),False),("n",("realTestProcess",),1),("n",("sampledSeconds",),"fake"),
        ("n",("sampledSeconds",1,"visibleRemaining"),9),("n",("sampledSeconds",1,"rawScheduled"),False),
        ("n",("sampledSeconds",1,"rawNotified"),True),("n",("sampledSeconds",2,"rawRemainingSeconds"),1),
        ("n",("sampledSeconds",3,"visibleActiveRowRemaining"),1),("n",("sampledSeconds",4,"rawStartElapsedMs"),1),
        ("n",("sampledSeconds",4,"visibleMeasured"),30),("n",("sampledSeconds",4,"highElapsedMs"),9000),
        ("n",("distinctVisibleSeconds",),4),("n",("cleanupVerified",),False),
    ]:
        a,b=copy.deepcopy(base),copy.deepcopy(normal)
        dest=a if route=="a" else b
        for key in path[:-1]:dest=dest[key]
        dest[path[-1]]=value
        try:verify(a,b,layout)
        except (AssertionError,TypeError,KeyError,IndexError):count+=1
        else:raise AssertionError("Invalid shadow receipt admitted")
    print(f"Normal shadow closed evidence {count} controls passed")
    canonical_success_self_test(base,normal,layout)


# This closed failure receipt has no authority to accept the original journey.
# A raw state null may also represent a parse failure. Anchor hints alone
# and an absent/truncated trace never establish causality.
START_CLAUSES=(
    "rawPresent","rawOwner","rawCapture","rawExercise","rawSet","rawDuration",
    "rawAccumulated","rawRunning","rawScheduled","rawUnnotified","rawBoot","rawBeforeDue",
    "rawStartAfterTap","sameActivity","sameDecor","sameDecorToken","resumed","sameDecorRoot",
    "decorAttached","decorShown","authCurrent","appOwner","vmOwner","vmGeneration",
    "queueEmpty","sessionScreen","notBusy","notSyncing","rawDraftExact","vmDraftExact",
    "rawDefault","vmDefault","airplaneOn","noNetwork","nativeRawSame","persistedSame",
    "vmTimerSame","innerOwner","innerCapture","innerExercise","innerSet","innerDuration",
    "innerAccumulated","innerRunning","innerScheduled","innerUnnotified","innerBoot","innerBeforeDue",
    "uniqueDecor","noOtherOwnShown","activityFocused","decorFocused","insetsPresent","imeClear",
    "nativeTokenPresent","providerPresent","providerOwned","viewGeometryValid",
)
ANCHOR_POINTS=set((
    "CAPTURE","CAPTURE_SCOPE","CAPTURE_WINDOW","CAPTURE_FRAME","ADMIT","ADMIT_SCOPE",
    "ADMIT_WINDOW","ADMIT_FRAME","ARM","ARM_SCOPE","EFFECT","EFFECT_SCOPE",
    "EFFECT_WINDOW","PIN_HEIGHT","AFTER_FRAME","AFTER_FRAME_SCOPE","AFTER_FRAME_WINDOW","CORRECTION",
    "SCROLL","SCROLL_SCOPE","SCROLL_WINDOW","SCROLL_FRAME","INVALIDATION",
))
ANCHOR_REASONS=set((
    "OK","WRONG_OPERATION","OBSERVED_REST","EXISTING_REST","LIST_SCROLLING","AUTH_SCOPE",
    "VM_OWNER","VM_GENERATION","VM_CAPTURE","SCREEN","NOT_RESUMED","VIEW_DETACHED",
    "VIEW_HIDDEN","WINDOW_UNFOCUSED","WINDOW_EMPTY","FOCUS_OBSERVER_INVALID","TOKEN_MISSING","INSETS_MISSING",
    "IME_VISIBLE","WINDOW_CHANGED","COORDINATES_MISSING","COORDINATES_DETACHED","COORDINATES_INVALID","VIEWPORT_SIZE_MISMATCH",
    "BOUNDS_NOT_FULL","TARGET_TOO_SMALL","NO_CANDIDATE","TARGET_CHANGED","FRAME_CHANGED","ACTION_REJECTED",
    "NEW_GENERATION_MISSING","ARMED","NO_ARM","ACTIVE_GENERATION_CHANGED","REST_ABSENT","REST_TARGET_CHANGED",
    "REST_GENERATION_CHANGED","REST_PAUSED","REST_NOTIFIED","REST_ACCUMULATED","REST_EXPIRED","PIN_NOT_MEASURED",
    "PIN_MEASURED","STALE_EFFECT_KEY","PIN_WAIT_STARTED","PIN_WAIT_TIMED_OUT","PIN_WAIT_CANCELLED","PIN_INVALIDATED",
    "PIN_MEASUREMENT_CHANGED","ARM_REPLACED","CONSUMED_HINT","FRAME_RESUMED","FRAME_CANCELLED","SCROLL_CANCELLED",
    "SCROLL_CONSUMED","LIFECYCLE_PAUSE","LIFECYCLE_STOP","LIFECYCLE_DESTROY","FOCUS_LOST","VIEW_ATTACHED",
    "DISPOSED","INVALID_PIN_MARGIN","LIST_POSITION_CHANGED","INVALID_BEFORE","INVALID_AFTER","LIST_WIDTH_BOTTOM_CHANGED",
    "PIN_DISPLACEMENT_CHANGED","ROW_WIDTH_CHANGED","ROW_OUTSIDE","ROW_DISPLACEMENT_CHANGED","ALREADY_VISIBLE","ROW_TOO_TALL",
    "UNSAFE_CORRECTION",
))
ANCHOR_PARTS=set((
    "ROW","LIST",
))

def nullable_number(x):
    assert x is None or (type(x) in (int,float) and math.isfinite(x) and abs(x)<=1_000_000_000)

def nullable_boolean(x):
    assert x is None or type(x) is bool

def trace_rect(x):
    if x is None:return
    assert type(x) is list and len(x)==4
    for v in x:nullable_number(v)

def trace_frame(x):
    if x is None:return
    exact(x,{"row","list","index","offset"})
    trace_rect(x["row"]);trace_rect(x["list"])
    nullable_number(x["index"]);nullable_number(x["offset"])

def verify_start_anchor_trace(trace):
    exact(trace,{"count","omitted","events"})
    assert type(trace["events"]) is list and integer(trace["count"])==len(trace["events"]) and 0<=len(trace["events"])<=32
    assert 0<=integer(trace["omitted"])<=1_000_000
    if trace["count"]<32:assert trace["omitted"]==0
    nums={"viewportWidth","viewportHeight","pinHeight","marginPx","minimumTargetPx","requestedPx","consumedPx"}
    bools={"sameView","sameToken","sameEpoch","accepted","newGeneration","samePinGeneration","sameEffectGeneration"}
    for e in trace["events"]:
        exact(e,nums|bools|{"point","reason","part","knownList","frame","previousFrame","window"})
        assert e["point"] in ANCHOR_POINTS and e["reason"] in ANCHOR_REASONS and (e["part"] is None or e["part"] in ANCHOR_PARTS)
        for k in nums:nullable_number(e[k])
        for k in bools:nullable_boolean(e[k])
        trace_rect(e["knownList"]);trace_frame(e["frame"]);trace_frame(e["previousFrame"])
        w=e["window"]
        if w is not None:
            exact(w,{"x","y","width","height","orientation","densityDpi","fontScale","insets"})
            assert type(w["insets"]) is list and len(w["insets"])==4
            for k,v in w.items():
                if k!="insets":nullable_number(v)
            for v in w["insets"]:nullable_number(v)
        if e["reason"]=="ACTION_REJECTED":
            assert e["point"]=="ADMIT" and e["accepted"] is False and e["newGeneration"] is False
        elif e["point"]=="ADMIT" and e["reason"]=="OK":
            assert e["accepted"] is True and type(e["newGeneration"]) is bool
        else:assert e["accepted"] is None
    return True

def verify_start_readiness(a,normal,layout,status,canonical=False):
    keys={"schemaVersion","scenario","producer","stage","deadlineMs","pollSleepMs","actualHomeAndRowTapsReturned",
          "noPostRowSwipe","rowTapDurationMs","preparedResetWouldChange","observationCount","omittedObservations","observations","existingAnchorTrace"}
    exact(a,keys|({"draftBaseline"} if canonical else set()))
    assert integer(a["schemaVersion"])==(2 if canonical else 1) and a["scenario"]=="normal-shadow" and a["producer"]=="NativeNormalShadowJourneyTest"
    if canonical:assert a["draftBaseline"]=="START_RESET"
    assert a["stage"]=="first-row-readiness-timeout" and integer(a["deadlineMs"])==5000 and integer(a["pollSleepMs"])==50
    assert 0<=integer(a["rowTapDurationMs"])<=5000 and type(a["preparedResetWouldChange"]) is bool
    require_true(a,["actualHomeAndRowTapsReturned","noPostRowSwipe"])
    assert status["stage"]=="local-instrumentation-result" and status["oneTestPassed"] is False
    assert status["phase"]=="verifyTimerNormalProbe"
    assert normal["stage"]=="normal-probe-failed-clean" and normal["normalProbePassed"] is False
    assert normal["normalDiagnostic"] is True and normal["screenWidthDp"]==411 and normal["fontScale"]==1
    assert layout["stage"]=="layout-verified" and normal["testProcess"]==layout["testProcess"] and normal["realTestProcess"]!=layout["testProcess"]
    require_true(normal,["ordinaryRecomposerVenue","samePreparedCapture","homeResumePhysicalTap","cleanupVerified","preparedHashRestored",
        "serializedDraftRestored","originalFilesRoutineQueueUnchanged","ownerSettingsRestored","rawVmAbsentAndDraftRestored","interactiveWindowFlagsRestored","networkRestored"])
    observations=a["observations"]
    assert type(observations) is list and 1<=len(observations)<=7
    total=integer(a["observationCount"])
    assert 1<=total<=128 and integer(a["omittedObservations"])==total-len(observations)>=0
    assert observations[0]["index"]==0 and observations[-1]["index"]==total-1
    index=-1;elapsed=-1;shape=None
    for i, o in enumerate(observations):
        exact(o,{"index","elapsedMs","ready","clauses","rawResetExact","vmResetExact"}|
              ({"rawPreparedExact","vmPreparedExact"} if canonical else set()))
        n,t=integer(o["index"]),integer(o["elapsedMs"])
        assert index<n<total and 0<=t<=1_000_000_000 and elapsed<=t and type(o["ready"]) is bool
        reached=o["clauses"];exact(reached,START_CLAUSES)
        stopped=False
        for name in START_CLAUSES:
            value=reached[name];nullable_boolean(value)
            if stopped:assert value is None
            else:
                assert type(value) is bool
                if value is False:stopped=True
        assert o["ready"] is (not stopped)
        for name,marker,prepared_marker in (("rawDraftExact","rawResetExact","rawPreparedExact"),("vmDraftExact","vmResetExact","vmPreparedExact")):
            value=o[marker];nullable_boolean(value)
            if canonical:
                original=o[prepared_marker];nullable_boolean(original)
                if reached[name] is None:assert value is None and original is None
                else:
                    assert type(value) is bool and type(original) is bool and value is reached[name]
                    if a["preparedResetWouldChange"]:assert not (value and original)
                    else:assert value is original
            elif reached[name] is None:assert value is None
            else:
                assert type(value) is bool
                if a["preparedResetWouldChange"]:assert not (value and reached[name])
                else:assert value is reached[name]
        signature=(o["ready"],reached,o["rawResetExact"],o["vmResetExact"])
        if canonical:signature+=(o["rawPreparedExact"],o["vmPreparedExact"])
        if 0<i<len(observations)-1:assert signature!=shape
        if i<len(observations)-1:assert not o["ready"] and t<5000
        else:assert t>=5000 and (t>5000 or o["ready"] is False)
        index,elapsed,shape=n,t,signature
    return verify_start_anchor_trace(a["existingAnchorTrace"])

def start_readiness_self_test():
    normal={"stage":"normal-probe-failed-clean","normalProbePassed":False,"normalDiagnostic":True,
            "screenWidthDp":411,"fontScale":1,"testProcess":1,"realTestProcess":2}
    for key in ("ordinaryRecomposerVenue","samePreparedCapture","homeResumePhysicalTap","cleanupVerified","preparedHashRestored",
                "serializedDraftRestored","originalFilesRoutineQueueUnchanged","ownerSettingsRestored","rawVmAbsentAndDraftRestored",
                "interactiveWindowFlagsRestored","networkRestored"):normal[key]=True
    layout={"stage":"layout-verified","testProcess":1}
    status={"stage":"local-instrumentation-result","oneTestPassed":False,"phase":"verifyTimerNormalProbe"}
    def observation(index,elapsed,failed,raw_reset=None,vm_reset=None):
        limit=START_CLAUSES.index(failed) if failed is not None else len(START_CLAUSES)
        return {"index":index,"elapsedMs":elapsed,"ready":failed is None,
                "clauses":{k:True if i<limit else False if i==limit else None for i,k in enumerate(START_CLAUSES)},
                "rawResetExact":raw_reset,"vmResetExact":vm_reset}
    event={k:None for k in ("viewportWidth","viewportHeight","pinHeight","marginPx","minimumTargetPx","requestedPx","consumedPx",
        "sameView","sameToken","sameEpoch","accepted","newGeneration","samePinGeneration","sameEffectGeneration",
        "part","knownList","frame","previousFrame","window")}
    event.update({"point":"ADMIT","reason":"OK","accepted":True,"newGeneration":True})
    base={"schemaVersion":1,"scenario":"normal-shadow","producer":"NativeNormalShadowJourneyTest","stage":"first-row-readiness-timeout",
          "deadlineMs":5000,"pollSleepMs":50,"actualHomeAndRowTapsReturned":True,"noPostRowSwipe":True,"rowTapDurationMs":80,
          "preparedResetWouldChange":True,"observationCount":8,"omittedObservations":5,
          "observations":[observation(0,20,"rawPresent"),observation(1,90,"rawDraftExact",True),observation(7,5000,"rawDraftExact",True)],
          "existingAnchorTrace":{"count":1,"omitted":0,"events":[event]}}
    assert verify_start_readiness(base,normal,layout,status)
    positives=[
        [observation(0,70,"rawPresent"),observation(7,5000,"rawPresent")],
        [observation(0,70,"rawPresent"),observation(7,5001,None,False,False)],
        [observation(0,70,"rawPresent"),observation(7,5000,"vmDraftExact",False,True)],
        [observation(0,70,"rawPresent"),observation(7,5000,"providerPresent",False,False)],
    ]
    count=1
    for steps in positives:
        a=copy.deepcopy(base);a["observations"]=steps;a["omittedObservations"]=8-len(steps)
        assert verify_start_readiness(a,normal,layout,status);count+=1
    a=copy.deepcopy(base);a["existingAnchorTrace"]={"count":0,"omitted":0,"events":[]}
    assert verify_start_readiness(a,normal,layout,status);count+=1
    hint=copy.deepcopy(event);hint.update({"point":"EFFECT","reason":"NO_ARM","accepted":None,"newGeneration":None})
    a=copy.deepcopy(base);a["existingAnchorTrace"]={"count":32,"omitted":2,"events":[event]+[hint]*31}
    assert verify_start_readiness(a,normal,layout,status);count+=1
    for point,reason,accepted,new_generation in (("ADMIT","ACTION_REJECTED",False,False),("ADMIT","NO_CANDIDATE",None,None)):
        a=copy.deepcopy(base)
        a["existingAnchorTrace"]["events"][0].update({"point":point,"reason":reason,"accepted":accepted,"newGeneration":new_generation})
        assert verify_start_readiness(a,normal,layout,status);count+=1
    for part,path,value in [
        ("a",("schemaVersion",),True),("a",("scenario",),"physical"),("a",("stage",),"verified"),
        ("a",("actualHomeAndRowTapsReturned",),False),("a",("noPostRowSwipe",),False),
        ("a",("deadlineMs",),5001),("a",("pollSleepMs",),51),("a",("rowTapDurationMs",),5001),
        ("a",("observationCount",),129),("a",("omittedObservations",),0),("a",("observations",0,"index"),1),
        ("a",("observations",2,"index"),6),("a",("observations",2,"elapsedMs"),4999),
        ("a",("observations",1,"elapsedMs"),5000),("a",("observations",0,"clauses","rawOwner"),True),
        ("a",("observations",1,"clauses","rawDraftExact"),True),("a",("observations",1,"clauses","vmDraftExact"),True),
        ("a",("observations",1,"vmResetExact"),True),("a",("observations",1,"rawResetExact"),None),
        ("a",("preparedResetWouldChange",),False),("a",("observations",0,"rawResetExact"),False),
        ("a",("observations",1,"ready"),True),("a",("existingAnchorTrace","count"),2),
        ("a",("existingAnchorTrace","events",0,"point"),"UNKNOWN"),("a",("existingAnchorTrace","events",0,"reason"),"UNKNOWN"),
        ("a",("existingAnchorTrace","events",0,"accepted"),False),("a",("existingAnchorTrace","events",0,"newGeneration"),"true"),
        ("a",("existingAnchorTrace","omitted"),1),("a",("existingAnchorTrace","events",0,"accepted"),None),
        ("a",("existingAnchorTrace","events",0,"reason"),"ACTION_REJECTED"),
        ("a",("existingAnchorTrace","events",0,"reason"),"NO_CANDIDATE"),
        ("a",("existingAnchorTrace","events",0,"window"),{"secret":"not allowed"}),("a",("existingAnchorTrace","events",0,"knownList"),[0,0,"text",0]),
        ("s",("oneTestPassed",),True),("s",("phase",),"verifyTimerRealClock"),("n",("normalProbePassed",),True),("n",("cleanupVerified",),False),
        ("n",("realTestProcess",),1),("l",("stage",),"verified"),
    ]:
        a,n,l,st=map(copy.deepcopy,(base,normal,layout,status))
        dest={"a":a,"n":n,"l":l,"s":st}[part]
        for k in path[:-1]:dest=dest[k]
        dest[path[-1]]=value
        try:verify_start_readiness(a,n,l,st)
        except (AssertionError,TypeError,KeyError,IndexError,ValueError):count+=1
        else:raise AssertionError("Invalid shadow start diagnostic admitted")
    for point,reason,accepted,new_generation in (("ADMIT","ACTION_REJECTED",None,False),
            ("CAPTURE","ACTION_REJECTED",False,False),("ADMIT","ACTION_REJECTED",False,True),
            ("ADMIT","OK",True,None),("CAPTURE","OK",True,True)):
        a=copy.deepcopy(base)
        a["existingAnchorTrace"]["events"][0].update({"point":point,"reason":reason,"accepted":accepted,"newGeneration":new_generation})
        try:verify_start_readiness(a,normal,layout,status)
        except AssertionError:count+=1
        else:raise AssertionError("Impossible shadow anchor result admitted")
    a=copy.deepcopy(base);a["existingAnchorTrace"]={"count":0,"omitted":2,"events":[]}
    try:verify_start_readiness(a,normal,layout,status)
    except AssertionError:count+=1
    else:raise AssertionError("Truncated empty anchor trace admitted")
    a=copy.deepcopy(base);a["observations"][0]["clauses"]["unverifiedRawPayload"]="secret"
    try:verify_start_readiness(a,normal,layout,status)
    except AssertionError:count+=1
    else:raise AssertionError("Unclosed shadow diagnostic admitted")
    print(f"Normal shadow start diagnostic {count} controls passed")
    canonical_failure_self_test(base,normal,layout,status,observation)

def canonical_failure_self_test(legacy,normal,layout,status,observation):
    def item(index,elapsed,failed,raw_reset=None,vm_reset=None,raw_prepared=None,vm_prepared=None):
        a=observation(index,elapsed,failed,raw_reset,vm_reset)
        a.update(rawPreparedExact=raw_prepared,vmPreparedExact=vm_prepared)
        return a
    base=copy.deepcopy(legacy);base["schemaVersion"]=2;base["draftBaseline"]="START_RESET"
    base["observations"]=[item(0,20,"rawPresent"),item(1,90,"rawDraftExact",False,None,True,None),
                          item(7,5000,"rawDraftExact",False,None,True,None)]
    assert verify_start_readiness(base,normal,layout,status,canonical=True);count=1
    positives=[
        [item(0,20,"rawPresent"),item(1,90,"rawDraftExact",False,None,True,None),
         item(2,170,"rawDraftExact",False,None,False,None),item(7,5000,"rawDraftExact",False,None,False,None)],
        [item(0,20,"rawPresent"),item(7,5000,"vmDraftExact",True,False,False,True)],
        [item(0,20,"rawPresent"),item(7,5000,"providerPresent",True,True,False,False)],
        [item(0,20,"rawPresent"),item(7,5001,None,True,True,False,False)],
    ]
    for steps in positives:
        a=copy.deepcopy(base);a["observations"]=steps;a["omittedObservations"]=8-len(steps)
        assert verify_start_readiness(a,normal,layout,status,canonical=True);count+=1
    same=copy.deepcopy(base);same["preparedResetWouldChange"]=False
    same["observations"]=[item(0,20,"rawPresent"),item(7,5000,"providerPresent",True,True,True,True)]
    same["omittedObservations"]=6
    assert verify_start_readiness(same,normal,layout,status,canonical=True);count+=1
    for route,path,value in [
        ("a",("schemaVersion",),1),("a",("draftBaseline",),"PREPARED"),
        ("a",("preparedResetWouldChange",),False),("a",("observations",0,"rawPreparedExact"),False),
        ("a",("observations",1,"rawResetExact"),True),("a",("observations",1,"rawPreparedExact"),None),
        ("a",("observations",1,"vmPreparedExact"),False),("a",("observations",1,"vmResetExact"),True),
        ("a",("observations",2,"elapsedMs"),4999),("a",("observations",1,"clauses","rawDraftExact"),True),
        ("a",("observations",1,"clauses","vmDraftExact"),True),("a",("observations",1,"rawPreparedExact"),"true"),
        ("n",("cleanupVerified",),False),("s",("oneTestPassed",),True),
    ]:
        a,n,l,st=map(copy.deepcopy,(base,normal,layout,status))
        dest={"a":a,"n":n,"l":l,"s":st}[route]
        for k in path[:-1]:dest=dest[k]
        dest[path[-1]]=value
        try:verify_start_readiness(a,n,l,st,canonical=True)
        except (AssertionError,TypeError,KeyError,IndexError,ValueError):count+=1
        else:raise AssertionError("Invalid canonical shadow start failure admitted")
    a=copy.deepcopy(base);a["observations"]=[item(0,20,"rawPresent"),item(7,5000,"providerPresent",True,True,True,False)]
    a["omittedObservations"]=6
    for candidate in (a,legacy):
        try:verify_start_readiness(candidate,normal,layout,status,canonical=True)
        except (AssertionError,TypeError,KeyError,IndexError):count+=1
        else:raise AssertionError("Wrong baseline or historical failure admitted as current")
    a=copy.deepcopy(base);del a["observations"][1]["rawPreparedExact"]
    try:verify_start_readiness(a,normal,layout,status,canonical=True)
    except AssertionError:count+=1
    else:raise AssertionError("Missing actual original-draft comparator admitted")
    print(f"Normal shadow canonical START failure {count} controls passed")

if __name__=="__main__":
    if sys.argv[1:]==["--self-test"]:
        self_test()
        start_readiness_self_test()
    elif len(sys.argv)==4 and sys.argv[1]=="--start-readiness-failure":
        try:
            root=Path(sys.argv[2])
            verify_start_readiness(read(sys.argv[3]),read(root/"native-live-qa-timer-normal-probe.json"),
                read(root/"native-live-qa-timer-multi.json"),read(root/"verifyTimerNormalProbe-status.json"),canonical=True)
        except (AssertionError,TypeError,KeyError,IndexError,ValueError,OSError):
            raise SystemExit("Local normal shadow start diagnostic did not match its closed failure contract")
    elif len(sys.argv)==3:
        try:
            root=Path(sys.argv[1])
            verify_canonical_success(read(sys.argv[2]),read(root/"native-live-qa-timer-normal-probe.json"),
                   read(root/"native-live-qa-timer-multi.json"))
            assert read(root/"verifyTimerNormalProbe-status.json")["oneTestPassed"] is True
            assert read(root/"local-original-after.json")==read(root/"local-original-read.json")
            assert read(root/"local-shadow-prepared-absent.json")=={"absent":True}
        except (AssertionError,TypeError,KeyError,IndexError,ValueError,OSError):
            raise SystemExit("Local normal shadow evidence did not match its closed contract")
    else:
        raise SystemExit("Invalid shadow validator arguments")
