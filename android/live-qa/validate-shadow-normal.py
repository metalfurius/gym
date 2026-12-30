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

if __name__=="__main__":
    if sys.argv[1:]==["--self-test"]:
        self_test()
    elif len(sys.argv)==3:
        try:
            root=Path(sys.argv[1])
            verify(read(sys.argv[2]),read(root/"native-live-qa-timer-normal-probe.json"),
                   read(root/"native-live-qa-timer-multi.json"))
            assert read(root/"verifyTimerNormalProbe-status.json")["oneTestPassed"] is True
            assert read(root/"local-original-after.json")==read(root/"local-original-read.json")
            assert read(root/"local-shadow-prepared-absent.json")=={"absent":True}
        except (AssertionError,TypeError,KeyError,IndexError,ValueError,OSError):
            raise SystemExit("Local normal shadow evidence did not match its closed contract")
    else:
        raise SystemExit("Invalid shadow validator arguments")
