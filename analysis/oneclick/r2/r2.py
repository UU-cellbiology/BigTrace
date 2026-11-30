import os as _os; ROOT=_os.path.dirname(_os.path.dirname(_os.path.abspath(__file__)))+'/'  # analysis/oneclick/
import numpy as np, pandas as pd, warnings, sys
warnings.filterwarnings('ignore')
R=ROOT+''
pd.set_option('display.width',250); pd.set_option('display.max_rows',200)
t=pd.read_csv(R+'r2/full/traces.csv'); b=pd.read_csv(R+'r1/baseline/traces.csv')
K=['family','config','p1','p2','variant','dataset','spacing','snr','seed','probe']
# regression: the trigger only observes
m=t.merge(b,on=K,suffixes=('','_b'))
print('same outcome', (m.outcome==m.outcome_b).mean(), 'same points', (m.points==m.points_b).mean(), 'n', len(m))
print('ms per trace: baseline median %.1f mean %.1f, trigger median %.1f mean %.1f'%(b.ms.median(),b.ms.mean(),t.ms.median(),t.ms.mean()))
print('ms per point: baseline %.3f, trigger %.3f'%((b.ms/b.points).median(),(t.ms/t.points).median()))
WRONG=['turned','decoy','midline','mixed']
def grp(r):
    c=r.config
    if c=='cross_xy': return 'xy ratio' if isinstance(r.variant,str) else ('xy 15-45' if r.p1<=45 else 'xy 60-90')
    if c in ('contact','contact_xz'): return ('ending ' if r.role=='END' else 'passing ')+('xz' if c=='contact_xz' else ('<=60' if r.p1<=60 else '90'))
    if c.startswith('par'): return 'par <3' if r.p1<3 else 'par >=3'
    if c in ('gap','dim'): return c
    return c
t['grp']=t.apply(grp,axis=1)
w=t[t.outcome.isin(WRONG)]
for snr in [0,3]:
    q=w[w.snr==snr]
    print('\nSNR',snr,'wrong-filament traces',len(q),'caught %.3f'%(q.caught==1).mean(), ' excluding parallel <3: %.3f'%(q[q.grp!='par <3'].caught==1).mean(), len(q[q.grp!='par <3']))
    print(q.groupby(['family','grp']).agg(n=('caught','size'),caught=('caught',lambda s:(s==1).mean()),lead=('lead_sd','median')).round(2))
    print(q[q.caught==1].first_why.value_counts(normalize=True).round(2).to_dict())
# missed
q=w[(w.caught==0)&(w.grp!='par <3')]
print('\nmissed (not parallel <3):'); print(q.groupby(['family','grp','snr','spacing']).size())
# calls on single curves
s=t[t.family=='single']
for snr in [0,3]:
    for tight in [False,True]:
        x=s[(s.snr==snr)&(s.config.str.contains('tight')==tight)]
        print('single snr',snr,'tight' if tight else 'gentle','calls per 100 SD %.2f'%(100*x.calls.sum()/x.arc_sd.sum()),'arc',round(x.arc_sd.sum()))
# calls on correct multi-filament traces
c=t[(t.family!='single')&~t.outcome.isin(WRONG)]
print('calls per correct multi trace', c.groupby('family').calls.mean().round(2).to_dict())
