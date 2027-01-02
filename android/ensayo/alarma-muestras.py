#!/usr/bin/env python3
"""Labels in ms of two clocks against one clock in ns, over many alarms."""
import importlib.util,re,sys
from collections import Counter
from pathlib import Path
root,rows,events,first,last=sys.argv[1:6]
spec=importlib.util.spec_from_file_location('alarm',Path(root)/'android/live-qa/run-doze-alarm.py');alarm=importlib.util.module_from_spec(spec);spec.loader.exec_module(alarm)
offset=alarm.boot_clock_offset(Path(first).read_text());assert offset==alarm.boot_clock_offset(Path(last).read_text()),'offset moved'
wake={}
for line in Path(events).read_text().replace('\r','').splitlines():
    m=re.match(r'^ *([0-9]+)\.([0-9]{9}) .*device_idle_wake_from_idle: \[[01],"?\*walarm\*:MUESTRA\.([0-9]+)"?\]$',line)
    if m:
        assert int(m[3]) not in wake;wake[int(m[3])]=int(m[1])*10**9+int(m[2])
late=[];relation=[];labels=[]
for row in Path(rows).read_text().split('\n')[:-1]:
    i,due,when=map(int,row.split());w=wake[i]
    late.append(w-offset-when*10**6);relation.append(due*10**6-offset-when*10**6);labels.append(w//10**6-due)
n=len(late);assert n==150
us=sorted(x/1000 for x in late)
print('== FACT alarms',n,'wake label minus due in ms',dict(sorted(Counter(labels).items())))
print('== FACT wake after its time on the boot clock, microseconds: min',us[0],'median',us[n//2],'max',us[-1],'early',sum(x<0 for x in late))
print('== FACT wall due minus alarm due, microseconds: min',min(relation)/1000,'max',max(relation)/1000)
minus=[i for i in range(n) if labels[i]==-1]
print('== FACT label minus one:',len(minus),'all on time on the boot clock',all(late[i]>=0 for i in minus),'all with a rounded up registration',all(relation[i]>0 for i in minus))
assert all(x>=0 for x in late) and all(abs(x)<10**6 for x in relation) and min(labels)>=-1
