#!/usr/bin/env python3
"""Closed receipt of the independent 320dp/150% real keyboard journey.

Additional gate only: it never substitutes the normal, integrated, focused,
physical or alarm evidence, and a failed or partial receipt is never accepted.
"""
import copy
import json
import math
import re
import sys
from pathlib import Path

BASE={'schemaVersion','scenario','stage','screenWidthDp','fontScale','density','process','firstMeasuredSeconds','secondDurationSeconds',
      'secondStartToPinMs','keyboardOpen','visibleUnderKeyboard','inputActions','backActions','clearAfterBackMs','stableMs','savedOffline',
      'savedRestSeconds','syncedExactHash','syncTouchNeeded','originalUnchanged','drags','touches'}
VIEW={'remaining','field','keyboard','nativeKeyboardTop','list','pin','elapsedLowMs','elapsedHighMs','wholeFieldHeight'}


def integer(value,low,high):
    assert type(value) is int and low<=value<=high
    return value


def rect(value):
    assert type(value) is list and len(value)==4 and all(type(v) is int for v in value) and value[0]<value[2] and value[1]<value[3]
    return value


def view(value,density):
    """Whole field between the pinned timer and the actual keyboard."""
    assert type(value) is dict and set(value)==VIEW
    remaining=integer(value['remaining'],1,12);margin=math.ceil(4*density)
    field,keyboard,listed,pin=(rect(value[k]) for k in ('field','keyboard','list','pin'))
    top=integer(value['nativeKeyboardTop'],1,640)
    # Actual 320x640 screen: whole field, plausible keyboard, timer on screen.
    # The counter samples the same rest's clock: it may lag, never lead.
    low=integer(value['elapsedLowMs'],0,12000);high=integer(value['elapsedHighMs'],low,min(12000,low+3000))
    left=lambda elapsed:(max(0,12000-elapsed)+999)//1000
    assert left(high)<=remaining<=left(low)+1
    assert abs(field[3]-field[1]-integer(value['wholeFieldHeight'],48,200))<=1
    assert keyboard[2]-keyboard[0]>=300 and keyboard[3]-keyboard[1]>=100 and 560<=keyboard[3]<=640
    assert 0<=pin[0] and pin[2]<=320 and 0<=pin[1] and pin[2]-pin[0]>=40 and pin[3]-pin[1]>=16
    assert 0<=listed[0] and listed[2]<=320 and field[2]-field[0]>=48*density
    assert pin[3]<=listed[1]<=field[1] and field[3]<=listed[3] and field[3]+margin<=min(keyboard[1],top)
    assert field[0]>=listed[0] and field[2]<=listed[2] and field[3]-field[1]>=48*density and pin[3]<=min(keyboard[1],top)
    return remaining


def verify(report,cleanup,web,absent,before,after):
    assert type(report) is dict and set(report)==BASE
    assert type(report['schemaVersion']) is int and report['schemaVersion']==1 and report['scenario']=='compact-shadow' and report['stage']=='verified'
    assert report['screenWidthDp']==320 and report['fontScale']==1.5 and type(report['density']) in (int,float) and report['density']==1
    density=report['density'];integer(report['process'],1,10**9)
    first=integer(report['firstMeasuredSeconds'],0,60);assert integer(report['secondDurationSeconds'],12,12)==12
    integer(report['secondStartToPinMs'],0,6000)
    opened=view(report['keyboardOpen'],density)
    pair=report['visibleUnderKeyboard'];assert type(pair) is list and len(pair)==2
    one,two=(view(v,density) for v in pair);assert one-two==1 and opened>=one
    assert report['keyboardOpen']['elapsedLowMs']<=pair[0]['elapsedLowMs']<pair[1]['elapsedLowMs']
    assert len({v['wholeFieldHeight'] for v in (report['keyboardOpen'],*pair)})==1
    assert integer(report['inputActions'],1,1)==integer(report['backActions'],1,1)==1
    integer(report['clearAfterBackMs'],0,5000);integer(report['stableMs'],500,5000)
    rests=report['savedRestSeconds'];assert type(rests) is list and len(rests)==3
    assert integer(rests[0],0,60)==first and integer(rests[1],1,600)>=12-two and integer(rests[2],0,86400)>=0
    assert all(report[k] is True for k in ('savedOffline','syncedExactHash','originalUnchanged')) and type(report['syncTouchNeeded']) is bool
    integer(report['drags'],0,60);assert integer(report['touches'],5,6)==5+report['syncTouchNeeded']
    assert cleanup=={'schemaVersion':1,'stage':'verified','newProcess':True,'onlyAddedSessionDeleted':True,'originalUnchanged':True,'settingsRestored':True}
    assert set(web)=={'fieldsHash','actualLocalAuth'} and re.fullmatch('[a-f0-9]{64}',web['fieldsHash']) and web['actualLocalAuth'] is True and absent=={'absent':True} and before==after
    return True


def self_test():
    seen={'remaining':9,'field':[34,300,155,360],'keyboard':[0,400,320,640],'nativeKeyboardTop':400,'list':[0,200,320,396],'pin':[22,120,200,150],
          'elapsedLowMs':3000,'elapsedHighMs':3100,'wholeFieldHeight':60}
    def at(remaining):return {**seen,'remaining':remaining,'elapsedLowMs':(12-remaining)*1000+100,'elapsedHighMs':(12-remaining)*1000+300}
    good={'schemaVersion':1,'scenario':'compact-shadow','stage':'verified','screenWidthDp':320,'fontScale':1.5,'density':1,'process':9,
          'firstMeasuredSeconds':3,'secondDurationSeconds':12,'secondStartToPinMs':300,'keyboardOpen':seen,
          'visibleUnderKeyboard':[at(8),at(7)],'inputActions':1,'backActions':1,'clearAfterBackMs':200,'stableMs':520,
          'savedOffline':True,'savedRestSeconds':[3,20,0],'syncedExactHash':True,'syncTouchNeeded':False,'originalUnchanged':True,'drags':4,'touches':5}
    rest=({'schemaVersion':1,'stage':'verified','newProcess':True,'onlyAddedSessionDeleted':True,'originalUnchanged':True,'settingsRestored':True},
          {'fieldsHash':'a'*64,'actualLocalAuth':True},{'absent':True},{'x':1},{'x':1})
    assert verify(good,*rest);count=1
    changes=[(('stage',),'failed'),(('screenWidthDp',),411),(('fontScale',),1),(('secondDurationSeconds',),11),(('secondStartToPinMs',),6001),
        (('keyboardOpen','field'),[34,300,155,397]),(('keyboardOpen','field'),[34,199,155,260]),(('keyboardOpen','list'),[0,200,320,359]),(('keyboardOpen','field'),[34,300,155,340]),
        (('keyboardOpen','nativeKeyboardTop'),363),(('keyboardOpen','pin'),[22,120,200,201]),(('keyboardOpen','remaining'),7),
        (('visibleUnderKeyboard',0,'keyboard'),[0,363,320,640]),(('visibleUnderKeyboard',1,'remaining'),8),(('visibleUnderKeyboard',1,'remaining'),6),
        (('visibleUnderKeyboard',1,'remaining'),0),(('visibleUnderKeyboard',),[at(8)]),(('visibleUnderKeyboard',0,'elapsedLowMs'),6500),(('visibleUnderKeyboard',1,'elapsedHighMs'),12001),
        (('visibleUnderKeyboard',1,'wholeFieldHeight'),76),(('visibleUnderKeyboard',1,'field'),[34,300,155,348]),(('keyboardOpen','keyboard'),[0,400,1,401]),
        (('keyboardOpen','nativeKeyboardTop'),9999),(('keyboardOpen','pin'),[330,120,400,150]),(('density',),0.01),(('syncTouchNeeded',),True),(('visibleUnderKeyboard',0,'remaining'),9),(('keyboardOpen','pin'),[22,120,60,121]),(('keyboardOpen','field'),[34,300,35,360]),
        (('keyboardOpen','list'),[0,200,500,396]),(('keyboardOpen','keyboard'),[0,400,320,500]),(('drags',),200),(('inputActions',),2),(('backActions',),2),
        (('backActions',),True),(('stableMs',),499),(('savedOffline',),False),(('savedRestSeconds',),[4,20,0]),(('savedRestSeconds',),[3,4,0]),
        (('savedRestSeconds',),[3,20]),(('syncedExactHash',),1),(('originalUnchanged',),False),(('touches',),4)]
    for path,value in changes:
        bad=copy.deepcopy(good);target=bad
        for key in path[:-1]:target=target[key]
        target[path[-1]]=value
        try:verify(bad,*rest)
        except (AssertionError,KeyError,TypeError):count+=1
        else:raise AssertionError(('admitted',path,value))
    for index,value in ((0,{**rest[0],'newProcess':False}),(1,{**rest[1],'actualLocalAuth':False}),(1,{**rest[1],'fieldsHash':'x'}),(2,{'absent':False}),(4,{'x':2})):
        changed=list(rest);changed[index]=value
        try:verify(good,*changed)
        except (AssertionError,KeyError,TypeError):count+=1
        else:raise AssertionError(('admitted',index))
    for bad in ({**good,'extra':1},{k:v for k,v in good.items() if k!='stableMs'}):
        try:verify(bad,*rest)
        except (AssertionError,KeyError,TypeError):count+=1
        else:raise AssertionError('open schema')
    print(f'Compact shadow closed evidence {count} controls passed')


if __name__=='__main__':
    if sys.argv[1:]==['--self-test']:self_test()
    elif len(sys.argv)==2:
        try:
            read=lambda name:json.loads((Path(sys.argv[1])/name).read_text())
            report=read('native-local-compact-shadow.json')
            assert read('native-local-missing-alert.json')=={'schemaVersion':1,'stage':'verified','failedAt':'verified','failureType':'None','screenWidthDp':320,'fontScale':1.5}
            assert read('verifyMissingAlertNotice-status.json')['oneTestPassed'] is True
            verify(report,read('native-local-compact-cleanup.json'),read('local-compact-web-read.json'),read('local-compact-web-absent.json'),
                read('local-original-read.json'),read('local-original-after.json'))
            assert read('verifyCompactShadow-status.json')['oneTestPassed'] is True and read('verifyCompactShadowCleanup-status.json')['oneTestPassed'] is True
        except (AssertionError,KeyError,TypeError,ValueError,OSError):raise SystemExit('Compact shadow evidence did not match its closed contract')
        print('Compact shadow accepted: '+json.dumps({k:report[k] for k in ('firstMeasuredSeconds','secondStartToPinMs','clearAfterBackMs','stableMs',
            'savedRestSeconds','drags','touches')}|{'visibleSeconds':[v['remaining'] for v in report['visibleUnderKeyboard']]},sort_keys=True))
    else:raise SystemExit('Invalid compact shadow validator arguments')
