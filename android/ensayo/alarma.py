#!/usr/bin/env python3
"""Black box driver for the delivered release build on a disposable emulator.
Starts one rest with real taps, hands the registered alarm to the repository's
own unchanged host gate, and reads the result from the app's own database."""
import importlib.util,json,os,re,sqlite3,subprocess,sys,time,tempfile
import xml.etree.ElementTree as E
from pathlib import Path
serial,root,private,seconds,command=sys.argv[1],Path(sys.argv[2]),Path(sys.argv[3]),int(sys.argv[4]),sys.argv[5]
spec=importlib.util.spec_from_file_location('alarm',root/'android/live-qa/run-doze-alarm.py');alarm=importlib.util.module_from_spec(spec);spec.loader.exec_module(alarm)
PKG='es.codeoverdose.gym';assert alarm.PKG==PKG
DATA=f'/data/data/{PKG}'
def sh(*a,binary=False):
    r=subprocess.run(['adb','-s',serial,'exec-out' if binary else 'shell',*a],capture_output=True,timeout=40)
    assert r.returncode==0,('adb',a[:3],r.stderr[:200]);return r.stdout if binary else r.stdout.decode().replace('\r','')
def db(query,*args):
    for attempt in range(4):
        with tempfile.TemporaryDirectory() as d:
            for suffix in ('','-wal','-shm'):
                name=f'{DATA}/databases/gym-native-v1.db{suffix}'
                if subprocess.run(['adb','-s',serial,'shell','su','0','test','-f',name]).returncode==0:
                    Path(d,'x.db'+suffix).write_bytes(sh('su','0','cat',name,binary=True))
            try:
                c=sqlite3.connect(Path(d,'x.db'));rows=c.execute(query,args).fetchall();c.close();return rows
            except sqlite3.DatabaseError:time.sleep(.5)
    raise SystemExit('database unreadable')
def rest():
    rows=db("SELECT value FROM local_state WHERE key='rest.active'");return json.loads(rows[0][0]) if rows else None
def draft(owner):
    rows=db('SELECT raw FROM drafts WHERE owner=?',owner);return json.loads(rows[0][0]) if rows else None
def until(what,fn,limit=40):
    end=time.monotonic()+limit
    while time.monotonic()<end:
        v=fn()
        if v:return v
        time.sleep(.7)
    raise SystemExit('never: '+what)
def nodes():
    sh('uiautomator','dump','/sdcard/ensayo.xml');raw=sh('cat','/sdcard/ensayo.xml',binary=True)
    try:return list(E.fromstring(raw).iter('node'))
    except E.ParseError:return []
def tap(label,key='text'):
    looks=[0]
    def find():
        looks[0]+=1
        if key!='text' and looks[0]>3 and looks[0]%2==0:sh('input','swipe','540','1300','540','900','600');time.sleep(1)
        for n in nodes():
            if n.get(key)==label and n.get('package')==PKG:
                x1,y1,x2,y2=map(int,re.findall(r'-?\d+',n.get('bounds')))
                if x2>x1 and y2>y1:return (x1+x2)//2,(y1+y2)//2
    x,y=until('button '+label,find);time.sleep(.5);sh('input','tap',str(x),str(y));print('== FACT tapped',label)
def pid():
    v=sh('pidof',PKG).split();assert len(v)==1;return int(v[0])
if command=='start':
    seed=json.loads(sh('su','0','cat',f'{DATA}/files/semilla.json',binary=True))
    assert subprocess.run(['adb','-s',serial,'shell','pidof',PKG],capture_output=True).stdout.strip()==b''
    assert 'Status: ok' in sh('am','start','-W','-n',f'{PKG}/es.codeoverdose.gym.MainActivity')
    tap('Rutinas');tap('Entrenar');until('draft',lambda:draft(seed['uid']))
    tap('Ejercicio 1, Serie 1, Control descanso','content-desc')
    r=until('registered rest',lambda:(lambda x:x if x and x['scheduled'] else None)(rest()))
    assert r['owner']==seed['uid'] and r['duration']==seconds and r['running'] and not r['notified'] and r['capture']==draft(seed['uid'])['captureId']
    registration=sh('dumpsys','alarm');due=alarm.alarm_section(registration,'Next wake from idle')['origWhen']
    uid=int(sh('su','0','stat','-c','%u',DATA))
    fixture={'rest':r,'dueEpoch':due,'appUid':uid,'originalCapture':seed['capture'],'originalHash':seed['hash'],'routine':seed['routine'],
             'restoreDefault':'60','restoreLast':'60','startProcess':pid()}
    (private/'fixture.json').write_text(json.dumps(fixture));(private/'registration.txt').write_text(registration)
    alarm.fixture(json.dumps(fixture),seconds);alarm.same_alarm(registration,fixture)
    sh('input','keyevent','KEYCODE_HOME');time.sleep(2)
    print('== FACT rest of',seconds,'s registered by the delivered build; alarm from app due ms',due-(r['startEpoch']+seconds*1000))
elif command=='inspect':
    f=json.loads((private/'fixture.json').read_text());r=rest();d=draft(f['rest']['owner']);device=alarm.Device.__new__(alarm.Device)
    device.serial=serial;device.prefix=['adb','-s',serial,'shell']
    value=d['exercises'][0]['sets'][0]['rest'];m,s=map(int,value.split(':'))
    network=sh('dumpsys','connectivity')
    proof={'schemaVersion':1,'sameGenerationDelivered':r['generation']==f['rest']['generation'] and r['notified'] is True and r['scheduled'] is False,
           'receiverProcess':pid(),'notificationEpoch':device.note(),'measurementSeconds':m*60+s,
           'actualAndroidNetworkAbsent':'Active default network: none' in network}
    (private/'proof.json').write_text(json.dumps(proof))
    print('== FACT persisted by the app: same rest delivered',proof['sameGenerationDelivered'],'measured',value,'network absent',proof['actualAndroidNetworkAbsent'])
