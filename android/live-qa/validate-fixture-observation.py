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

def verify(a, passing):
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
    verify(base,True)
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
    verify(network,False); cases+=1
    route=copy.deepcopy(red)
    route["signup"].update(exactSignupRoute=False,openRouteChecked=False,networkGate="NOT_OBSERVED",
                            connectionAttemptDelta=0,connectionCallEntered=False,connectionCallDelta=None,
                            connectionObjectReturned=False,wireOutcome=failed)
    verify(route,False); cases+=1
    http=copy.deepcopy(red);http["signup"]["wireOutcome"]={"kind":"API_FAILURE","status":400,"rpc":"EMAIL_EXISTS"}
    verify(http,False); cases+=1
    unknown=changes(http,("signup","wireOutcome","rpc"),None)
    verify(unknown,False); cases+=1
    vault=copy.deepcopy(red);vault["outcome"]=failed
    verify(vault,False); cases+=1 # wire success does not prove vault/owner installed
    verify(base,False); cases+=1 # body success does not prove JUnit lifecycle success
    ambiguous_later=copy.deepcopy(vault)
    ambiguous_later["stages"]=list(STAGES[:5])
    ambiguous_later["signup"].update(valid=False,requestCount=2,wireOutcome=unavailable)
    verify(ambiguous_later,False); cases+=1 # unknown attribution remains diagnostic only
    pre=changes(changes(changes(red,("signup",),None),("outcome",),failed),("stages",),list(STAGES[:3]))
    verify(pre,False); cases+=1
    overlap=copy.deepcopy(red);overlap["signup"].update(valid=False,requestCount=2,connectionAttemptDelta=None)
    verify(overlap,False); cases+=1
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
        try:verify(candidate,passing)
        except (AssertionError,TypeError,KeyError):cases+=1
        else:raise AssertionError("invalid fixture receipt admitted")
    print(f"Fixture observation {cases} controls passed")

if __name__=="__main__":
    if sys.argv[1:]==["--self-test"]:
        self_test()
    elif len(sys.argv)==3 and sys.argv[2] in ("pass","fail"):
        try:verify(read_closed(sys.argv[1]),sys.argv[2]=="pass")
        except (AssertionError,TypeError,KeyError,ValueError,OSError):
            raise SystemExit("Local fixture observation did not match its closed redacted contract")
    else:
        raise SystemExit("Invalid fixture observation arguments")
