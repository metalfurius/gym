#!/usr/bin/env python3
"""Closed, bounded redacted receipt for the installed local fixture signup only."""
import copy
import json
import sys
from pathlib import Path

STAGES = ("VENUE", "PRIVATE_FIXTURE_ABSENCE", "PRIVATE_FIXTURE_SEED", "AUTH_SIGNUP", "DEMO_TOKEN",
          "EMPTY_REPOSITORY", "ROUTINE_SYNC", "SESSION_SYNC", "LOCAL_SETTINGS", "PRIVATE_OUTPUT", "COMPLETE")
KINDS = frozenset(("NONE", "API_FAILURE", "TIMEOUT", "CANCELLATION", "IO_TIMEOUT", "IO", "SECURITY",
                   "ILLEGAL_ARGUMENT", "ILLEGAL_STATE", "ASSERTION", "OTHER"))
RPCS = frozenset(("UNAVAILABLE","INVALID_ACK","DEADLINE_EXCEEDED","UNAUTHENTICATED",
                  "PERMISSION_DENIED","ABORTED","FAILED_PRECONDITION","INVALID_ARGUMENT","NOT_FOUND","ALREADY_EXISTS",
                  "RESOURCE_EXHAUSTED","INTERNAL","UNKNOWN","EMAIL_EXISTS","INVALID_EMAIL","WEAK_PASSWORD",
                  "OPERATION_NOT_ALLOWED","TOO_MANY_ATTEMPTS_TRY_LATER","INVALID_LOGIN_CREDENTIALS","INVALID_PASSWORD","EMAIL_NOT_FOUND"))
MAX_BYTES = 8192

def exact_keys(a, keys):
    assert isinstance(a, dict) and set(a) == set(keys)

def boolean(a):
    assert type(a) is bool

def outcome(a):
    exact_keys(a, ("kind","status","rpc"))
    assert type(a["kind"]) is str and a["kind"] in KINDS
    status, rpc = a["status"], a["rpc"]
    assert status is None or type(status) is int and (status == 0 or 100 <= status <= 599)
    assert rpc is None or type(rpc) is str and rpc in RPCS
    if a["kind"] != "API_FAILURE":
        assert status is None and rpc is None

def trace(a):
    exact_keys(a, ("valid","requestCount","exactSignupRoute","openRouteChecked","networkGate",
                   "connectionAttemptDelta","connectionCallEntered","connectionCallDelta","connectionObjectReturned","wireOutcome"))
    for k in ("valid","exactSignupRoute","openRouteChecked","connectionCallEntered","connectionObjectReturned"):
        boolean(a[k])
    assert type(a["requestCount"]) is int and 0 <= a["requestCount"] <= 2  # 2 means at least two
    assert a["networkGate"] in ("NOT_OBSERVED","PRESENT","ABSENT")
    delta, call_delta = a["connectionAttemptDelta"], a["connectionCallDelta"]
    assert delta is None or type(delta) is int and delta in (0,1)
    assert call_delta is None or type(call_delta) is int and call_delta in (0,1)
    if a["wireOutcome"] is not None:
        outcome(a["wireOutcome"])
    if not a["valid"]:
        return
    assert a["requestCount"] == 1 and delta in (0,1) and a["wireOutcome"] is not None
    assert a["connectionCallEntered"] == (call_delta is not None)
    assert delta == (call_delta if call_delta is not None else 0)
    if a["connectionCallEntered"]:
        assert a["networkGate"] == "PRESENT"
    wire = a["wireOutcome"]
    if not a["exactSignupRoute"]:
        assert not a["openRouteChecked"] and a["networkGate"] == "NOT_OBSERVED" and delta == 0
    if not a["openRouteChecked"]:
        assert a["networkGate"] == "NOT_OBSERVED" and delta == 0
    if a["networkGate"] != "PRESENT":
        assert delta == 0 and not a["connectionObjectReturned"]
    if a["networkGate"] == "ABSENT":
        assert wire == {"kind":"API_FAILURE","status":0,"rpc":"UNAVAILABLE"}
    if delta == 1:
        assert a["exactSignupRoute"] and a["openRouteChecked"] and a["networkGate"] == "PRESENT"
    if a["connectionObjectReturned"]:
        assert delta == 1 and a["connectionCallEntered"]
    if wire["kind"] == "NONE":
        assert a["exactSignupRoute"] and a["openRouteChecked"] and a["networkGate"] == "PRESENT"
        assert delta == 1 and a["connectionObjectReturned"]
    if wire["status"] is not None and wire["status"] != 0:
        assert a["connectionObjectReturned"], "HTTP status requires a returned connection object"

def verify_legacy(a, passing):
    exact_keys(a, ("schemaVersion","stages","outcome","signup"))
    assert type(a["schemaVersion"]) is int and a["schemaVersion"] == 1
    stages = a["stages"]
    assert isinstance(stages,list) and 2 <= len(stages) <= len(STAGES) # VENUE checked before receipt
    assert list(STAGES[:len(stages)]) == stages
    outcome(a["outcome"])
    if a["signup"] is not None:
        assert "AUTH_SIGNUP" in stages
        trace(a["signup"])
        if a["signup"]["valid"]:
            wire_kind = a["signup"]["wireOutcome"]["kind"]
            if wire_kind != "NONE":
                assert stages[-1] == "AUTH_SIGNUP" and a["outcome"]["kind"] != "NONE"
            if "DEMO_TOKEN" in stages:
                assert wire_kind == "NONE"
    if "AUTH_SIGNUP" not in stages:
        assert a["signup"] is None
    if a["outcome"]["kind"] == "NONE":
        assert stages[-1] == "COMPLETE"
    else:
        assert stages[-1] != "COMPLETE"
    if passing:
        assert a["outcome"]["kind"] == "NONE" and stages[-1] == "COMPLETE"
        assert a["signup"] is not None and a["signup"]["valid"]
        assert a["signup"]["wireOutcome"]["kind"] == "NONE"
    return a

def read_closed(path):
    def pairs(items):
        result={}
        for k,v in items:
            assert k not in result
            result[k]=v
        return result
    with Path(path).open("rb") as f:
        data=f.read(MAX_BYTES+1)
    assert 0 < len(data) <= MAX_BYTES
    return json.loads(data,object_pairs_hook=pairs)

def self_test():
    none={"kind":"NONE","status":None,"rpc":None}
    unavailable={"kind":"API_FAILURE","status":0,"rpc":"UNAVAILABLE"}
    failed={"kind":"ILLEGAL_STATE","status":None,"rpc":None}
    base={"schemaVersion":1,"stages":list(STAGES),"outcome":none.copy(),"signup":{
        "valid":True,"requestCount":1,"exactSignupRoute":True,"openRouteChecked":True,
        "networkGate":"PRESENT","connectionAttemptDelta":1,"connectionCallEntered":True,"connectionCallDelta":1,
        "connectionObjectReturned":True,"wireOutcome":none.copy()}}
    verify_legacy(base,True)
    cases=1
    def changes(a, path, val):
        b=copy.deepcopy(a)
        end=b
        for key in path[:-1]:end=end[key]
        end[path[-1]]=val
        return b
    red=changes(changes(base,("stages",),list(STAGES[:4])),("outcome",),unavailable)
    network=copy.deepcopy(red)
    network["signup"].update(networkGate="ABSENT",connectionAttemptDelta=0,connectionCallEntered=False,
                             connectionCallDelta=None,connectionObjectReturned=False,wireOutcome=unavailable)
    verify_legacy(network,False); cases+=1
    route=copy.deepcopy(red)
    route["signup"].update(exactSignupRoute=False,openRouteChecked=False,networkGate="NOT_OBSERVED",
                            connectionAttemptDelta=0,connectionCallEntered=False,connectionCallDelta=None,
                            connectionObjectReturned=False,wireOutcome=failed)
    verify_legacy(route,False); cases+=1
    http=copy.deepcopy(red);http["signup"]["wireOutcome"]={"kind":"API_FAILURE","status":400,"rpc":"EMAIL_EXISTS"}
    verify_legacy(http,False); cases+=1
    unknown=changes(http,("signup","wireOutcome","rpc"),None)
    verify_legacy(unknown,False); cases+=1
    vault=copy.deepcopy(red);vault["outcome"]=failed
    verify_legacy(vault,False); cases+=1 # wire success does not prove vault/owner installed
    verify_legacy(base,False); cases+=1 # body success does not prove JUnit lifecycle success
    ambiguous_later=copy.deepcopy(vault)
    ambiguous_later["stages"]=list(STAGES[:5])
    ambiguous_later["signup"].update(valid=False,requestCount=2,wireOutcome=unavailable)
    verify_legacy(ambiguous_later,False); cases+=1 # unknown attribution remains diagnostic only
    pre=changes(changes(changes(red,("signup",),None),("outcome",),failed),("stages",),list(STAGES[:3]))
    verify_legacy(pre,False); cases+=1
    overlap=copy.deepcopy(red);overlap["signup"].update(valid=False,requestCount=2,connectionAttemptDelta=None)
    verify_legacy(overlap,False); cases+=1
    negatives=[
        (network,True),(overlap,True),(http,True),(pre,True),(vault,True),
        (changes(http,("stages",),list(STAGES[:5])),False),
        (changes(changes(http,("stages",),list(STAGES)),("outcome",),none.copy()),False),
        (changes(base,("signup","valid"),False),True),
        (changes(base,("signup","requestCount"),2),True),
        (changes(base,("signup","requestCount"),True),True),
        (changes(base,("signup","exactSignupRoute"),False),True),
        (changes(base,("signup","openRouteChecked"),False),True),
        (changes(base,("signup","networkGate"),"ABSENT"),True),
        (changes(base,("signup","connectionAttemptDelta"),0),True),
        (changes(base,("signup","connectionCallEntered"),False),True),
        (changes(base,("signup","connectionCallDelta"),0),True),
        (changes(base,("signup","connectionCallDelta"),None),True),
        (changes(base,("signup","connectionObjectReturned"),False),True),
        (changes(base,("signup","wireOutcome"),None),True),
        (changes(base,("signup","wireOutcome","kind"),"secret@invalid"),True),
        (changes(base,("signup","wireOutcome","status"),200),True),
        (changes(http,("signup","wireOutcome","status"),True),False),
        (changes(http,("signup","wireOutcome","status"),999),False),
        (changes(http,("signup","wireOutcome","rpc"),"opaque"),False),
        (changes(network,("signup","connectionAttemptDelta"),1),False),
        (changes(network,("signup","wireOutcome"),failed),False),
        (changes(http,("signup","connectionObjectReturned"),False),False),
        (changes(base,("stages",),list(STAGES[:4])+["COMPLETE"]),True),
        (changes(base,("signup",),None),True),
        (changes(base,("outcome","kind"),"ILLEGAL_STATE"),True),
        (dict(base,credential="never"),True),
        (changes(pre,("signup",),base["signup"]),False),
    ]
    for candidate, passing in negatives:
        try:verify_legacy(candidate,passing)
        except (AssertionError,TypeError,KeyError):cases+=1
        else:raise AssertionError("invalid fixture receipt admitted")
    print(f"Fixture observation {cases} controls passed")


# Current receipt adds exactly one mandatory pre-seed readiness stage. The
# legacy verifier and its controls remain unchanged except for its name;
# projection removes only this reviewed stage and field. V1 is never a
# current passing fixture receipt.
CURRENT_STAGES=STAGES[:2]+("ONLINE_READINESS",)+STAGES[2:]

def integer(x):
    assert type(x) is int
    return x

def verify_sample(sample):
    exact_keys(sample,("index","readStartMs","observedMs","airplane","networkPresent","sameNetworkAsPrevious"))
    i,start,end=map(integer,(sample["index"],sample["readStartMs"],sample["observedMs"]))
    assert 0<=i<302 and 100*i<=start<30000 and start<=end<=1_000_000_000
    assert sample["airplane"] in ("OFF","ON","UNKNOWN")
    boolean(sample["networkPresent"])
    same=sample["sameNetworkAsPrevious"]
    assert same is None or type(same) is bool
    if i==0 or not sample["networkPresent"]:assert same is None
    return i,start,end

def eligible_sample(sample):
    return (sample["airplane"]=="OFF" and sample["networkPresent"] is True and
            sample["observedMs"]-sample["readStartMs"]<=250 and sample["observedMs"]<=30000)

def verify_online(a):
    exact_keys(a,("state","deadlineMs","stableRequiredMs","maxReadMs","maxGapMs","pollSleepMs",
                  "elapsedMs","sampleCount","stableSamples","lastSample"))
    assert a["state"] in ("READY","TIMEOUT")
    assert tuple(integer(a[k]) for k in ("deadlineMs","stableRequiredMs","maxReadMs","maxGapMs","pollSleepMs"))==(30000,500,250,250,100)
    elapsed,count=map(integer,(a["elapsedMs"],a["sampleCount"]))
    assert 0<=elapsed<=1_000_000_000 and 0<=count<=302
    stable=a["stableSamples"];last=a["lastSample"]
    assert type(stable) is list and 0<=len(stable)<=7 and len(stable)<=count
    if count==0:
        assert last is None and not stable and a["state"]=="TIMEOUT"
    else:
        i,start,end=verify_sample(last)
        assert i==count-1 and end<=elapsed
        if end>=30000:assert elapsed==end
    prev=None
    for sample in stable:
        i,start,end=verify_sample(sample)
        assert eligible_sample(sample)
        if prev is not None:
            assert i==prev["index"]+1 and sample["sameNetworkAsPrevious"] is True
            assert prev["observedMs"]+100<=start and end-prev["observedMs"]<=250
        prev=sample
    if stable:
        assert last==stable[-1]
        span=stable[-1]["observedMs"]-stable[0]["observedMs"]
    else:
        assert last is None or not eligible_sample(last)
        span=0
    if a["state"]=="READY":
        assert stable and 500<=span and elapsed==stable[-1]["observedMs"]<=30000
        assert len(stable)>=3 and stable[-2]["observedMs"]-stable[0]["observedMs"]<500
    else:
        assert elapsed>=30000 and span<500
    return a

def verify(a,passing):
    exact_keys(a,("schemaVersion","stages","outcome","signup","onlineReadiness"))
    assert integer(a["schemaVersion"])==2
    stages=a["stages"]
    assert type(stages) is list and 2<=len(stages)<=len(CURRENT_STAGES)
    assert list(CURRENT_STAGES[:len(stages)])==stages
    readiness=a["onlineReadiness"]
    if "ONLINE_READINESS" not in stages:
        assert readiness is None
    elif readiness is None:
        assert stages[-1]=="ONLINE_READINESS" and not passing and a["signup"] is None
    else:
        verify_online(readiness)
        if readiness["state"]=="TIMEOUT":
            assert stages[-1]=="ONLINE_READINESS" and not passing and a["signup"] is None
            assert a["outcome"]=={"kind":"ILLEGAL_STATE","status":None,"rpc":None}
    if "PRIVATE_FIXTURE_SEED" in stages:
        assert readiness is not None and readiness["state"]=="READY"
    legacy={"schemaVersion":1,"stages":[s for s in stages if s!="ONLINE_READINESS"],"outcome":a["outcome"],"signup":a["signup"]}
    verify_legacy(legacy,passing)
    return a

def online_self_test():
    none={"kind":"NONE","status":None,"rpc":None}
    failed={"kind":"ILLEGAL_STATE","status":None,"rpc":None}
    unavailable={"kind":"API_FAILURE","status":0,"rpc":"UNAVAILABLE"}
    def sample(index,start,end,airplane="OFF",present=True,same=None):
        return {"index":index,"readStartMs":start,"observedMs":end,"airplane":airplane,
                "networkPresent":present,"sameNetworkAsPrevious":same}
    stable=[sample(i,i*110,i*110+10,same=None if i==0 else True) for i in range(6)]
    ready={"state":"READY","deadlineMs":30000,"stableRequiredMs":500,"maxReadMs":250,"maxGapMs":250,"pollSleepMs":100,
           "elapsedMs":stable[-1]["observedMs"],"sampleCount":6,"stableSamples":stable,"lastSample":stable[-1]}
    signup={"valid":True,"requestCount":1,"exactSignupRoute":True,"openRouteChecked":True,
            "networkGate":"PRESENT","connectionAttemptDelta":1,"connectionCallEntered":True,"connectionCallDelta":1,
            "connectionObjectReturned":True,"wireOutcome":none.copy()}
    base={"schemaVersion":2,"stages":list(CURRENT_STAGES),"outcome":none.copy(),"signup":signup,"onlineReadiness":ready}
    assert verify(base,True);count=1
    def changes(a,path,value):
        b=copy.deepcopy(a)
        end=b
        for key in path[:-1]:end=end[key]
        end[path[-1]]=value
        return b
    red=copy.deepcopy(base);red["stages"]=list(CURRENT_STAGES[:5]);red["outcome"]=unavailable
    red["signup"].update(networkGate="ABSENT",connectionAttemptDelta=0,connectionCallEntered=False,
                         connectionCallDelta=None,connectionObjectReturned=False,wireOutcome=unavailable)
    assert verify(red,False);count+=1 # readiness is not wire availability
    timeout=copy.deepcopy(base);timeout["stages"]=list(CURRENT_STAGES[:3]);timeout["outcome"]=failed;timeout["signup"]=None
    timeout["onlineReadiness"].update(state="TIMEOUT",elapsedMs=30000,sampleCount=300,stableSamples=[],
        lastSample=sample(299,29900,29910,"OFF",False,None))
    assert verify(timeout,False);count+=1
    for last in (sample(299,29900,29910,"ON",True,True),sample(299,29900,29910,"UNKNOWN",True,True),
                 sample(299,29900,30050,"OFF",True,True),sample(299,29900,30200,"OFF",True,True)):
        a=copy.deepcopy(timeout);a["onlineReadiness"]["lastSample"]=last
        a["onlineReadiness"]["elapsedMs"]=max(30000,last["observedMs"])
        assert verify(a,False);count+=1
    a=copy.deepcopy(timeout);a["onlineReadiness"].update(sampleCount=0,lastSample=None)
    assert verify(a,False);count+=1
    a=copy.deepcopy(timeout);partial=[sample(i,i*100+(i-297)*10,i*100+(i-297)*10+5,same=True) for i in range(297,300)]
    a["onlineReadiness"].update(stableSamples=partial,lastSample=partial[-1])
    assert verify(a,False);count+=1
    a=copy.deepcopy(base);changed=[sample(i,110*i+100,110*i+110,same=False if i==1 else True) for i in range(1,7)]
    a["onlineReadiness"].update(stableSamples=changed,lastSample=changed[-1],elapsedMs=changed[-1]["observedMs"],sampleCount=7)
    assert verify(a,True);count+=1
    error=changes(timeout,("onlineReadiness",),None)
    assert verify(error,False);count+=1
    pre=changes(error,("stages",),list(CURRENT_STAGES[:2]))
    assert verify(pre,False);count+=1
    later_error=changes(changes(base,("stages",),list(CURRENT_STAGES[:4])),("outcome",),failed)
    later_error["signup"]=None
    assert verify(later_error,False);count+=1
    assert verify(base,False);count+=1 # body success is not JUnit success
    legacy={"schemaVersion":1,"stages":list(STAGES),"outcome":none.copy(),"signup":signup}
    negatives=[(legacy,True),(red,True),(timeout,True),(error,True),
        (changes(base,("onlineReadiness",),None),True),(changes(base,("onlineReadiness","state"),"TIMEOUT"),True),
        (changes(base,("stages",),list(STAGES)),True),(changes(base,("onlineReadiness","stableSamples"),[]),True),
        (changes(base,("onlineReadiness","deadlineMs"),30001),True),(changes(base,("onlineReadiness","stableRequiredMs"),499),True),
        (changes(base,("onlineReadiness","maxReadMs"),251),True),(changes(base,("onlineReadiness","maxGapMs"),251),True),
        (changes(base,("onlineReadiness","pollSleepMs"),99),True),(changes(base,("onlineReadiness","elapsedMs"),30001),True),
        (changes(base,("onlineReadiness","sampleCount"),5),True),(changes(base,("onlineReadiness","sampleCount"),True),True),
        (changes(base,("onlineReadiness","stableSamples",1,"airplane"),"ON"),True),
        (changes(base,("onlineReadiness","stableSamples",1,"airplane"),"UNKNOWN"),True),
        (changes(base,("onlineReadiness","stableSamples",1,"networkPresent"),False),True),
        (changes(base,("onlineReadiness","stableSamples",1,"sameNetworkAsPrevious"),False),True),
        (changes(base,("onlineReadiness","stableSamples",1,"sameNetworkAsPrevious"),None),True),
        (changes(base,("onlineReadiness","stableSamples",1,"observedMs"),371),True),
        (changes(base,("onlineReadiness","stableSamples",1,"readStartMs"),99),True),
        (changes(base,("onlineReadiness","stableSamples",2,"index"),3),True),
        (changes(base,("onlineReadiness","stableSamples",0,"sameNetworkAsPrevious"),True),True),
        (changes(base,("onlineReadiness","lastSample","index"),4),True),
        (changes(base,("onlineReadiness","lastSample","airplane"),"OTHER"),True),
        (changes(timeout,("onlineReadiness","elapsedMs"),29999),False),
        (changes(timeout,("onlineReadiness","lastSample"),None),False),
        (changes(timeout,("onlineReadiness","lastSample","networkPresent"),True),False),
        (changes(timeout,("signup",),signup),False),
        (changes(timeout,("outcome",),unavailable),False),
        (changes(timeout,("stages",),list(CURRENT_STAGES[:4])),False),
        (changes(pre,("onlineReadiness",),ready),False),(changes(error,("stages",),list(CURRENT_STAGES[:4])),False),
        (dict(base,networkId="private"),True),
    ]
    a=copy.deepcopy(base);short=copy.deepcopy(stable[:5])
    a["onlineReadiness"].update(stableSamples=short,lastSample=short[-1],sampleCount=5,elapsedMs=short[-1]["observedMs"])
    negatives.append((a,True))
    a=copy.deepcopy(base);late=[sample(i,29400+i*110,29410+i*110,same=None if i==0 else True) for i in range(7)]
    a["onlineReadiness"].update(stableSamples=late,lastSample=late[-1],sampleCount=7,elapsedMs=late[-1]["observedMs"])
    negatives.append((a,True))
    a=copy.deepcopy(base);a["onlineReadiness"]["stableSamples"][0]["ssid"]="private";negatives.append((a,True))
    for candidate,passing in negatives:
        try:verify(candidate,passing)
        except (AssertionError,TypeError,KeyError,IndexError,ValueError):count+=1
        else:raise AssertionError("Invalid fixture online readiness admitted")
    print(f"Fixture online readiness {count} controls passed")

if __name__=="__main__":
    if sys.argv[1:]==["--self-test"]:
        self_test()
        online_self_test()
    elif len(sys.argv)==3 and sys.argv[2] in ("pass","fail"):
        try:verify(read_closed(sys.argv[1]),sys.argv[2]=="pass")
        except (AssertionError,TypeError,KeyError,ValueError,OSError):
            raise SystemExit("Local fixture observation did not match its closed redacted contract")
    else:
        raise SystemExit("Invalid fixture observation arguments")
