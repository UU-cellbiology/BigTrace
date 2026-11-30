import os as _os; ROOT=_os.path.dirname(_os.path.dirname(_os.path.abspath(__file__)))+'/'  # analysis/oneclick/
import sys; sys.path.insert(0,ROOT+'r4')
import numpy as np, pandas as pd, warnings; warnings.filterwarnings('ignore')
from r4lib import grp
s=pd.read_csv(ROOT+'timing/signals.csv',keep_default_na=False,na_values=['NaN',''])
for c in ['mu1','A','B','arc_sd','rel_sd','err_arc_sd']: s[c]=pd.to_numeric(s[c],errors='coerce')
K=['family','config','p1','p2','variant','dataset','snr','seed','probe']
DETS={'all':('mu1','A','B'),'A':('A',),'mu1':('mu1',),'B':('B',),'A+mu1':('A','mu1'),'A+B':('A','B'),'mu1+B':('mu1','B')}
s['fA']=s.A>0.2; s['fmu1']=s.mu1<0.94; s['fB']=s.B>1.25
def g2(r):
    if r.config.startswith('par'): return 'parallel <3 SD' if r.p1<3 else 'parallel >=3 SD'
    return grp(r)
rows=[]
for k,t in s.groupby(K,sort=False,dropna=False):
    t=t.sort_values('i'); r=t.iloc[0]
    base={c:r[c] for c in K+['fil','role','outcome','err_arc_sd']}
    arc=t.arc_sd.values; rel=t.rel_sd.values
    for dn,sigs in DETS.items():
        f=np.zeros(len(t),bool)
        for sg in sigs: f|=t['f'+sg].values
        f&=arc>=3
        i=np.argmax(f) if f.any() else -1
        # calls with re-arm after 2 SDs quiet, away from the event end (rel <= -4) for singles
        calls=0; last=-1e9; quiet=True; lastfire=-1e9
        inner=(arc>=3)&(rel<=-4)
        for j in range(len(t)):
            if not inner[j]: continue
            if f[j]:
                if arc[j]-lastfire>=2 or calls==0 and lastfire<-1e8: calls+=1
                lastfire=arc[j]
        d=dict(base); d.update(det=dn,first_arc=arc[i] if i>=0 else np.nan,calls=calls,inner_len=(arc[inner].max()-arc[inner].min()) if inner.any() else 0)
        rows.append(d)
D=pd.DataFrame(rows); D['grp']=D.apply(g2,axis=1)
D['wrong']=D.outcome.isin(['turned','decoy','midline','mixed'])
D['evaluable']=D.wrong&(D.err_arc_sd>3)
D['caught']=D.first_arc<D.err_arc_sd
D.to_csv(ROOT+'timing/dets_probes.csv',index=False)
q=D[D.snr==3]
print('caught (wrong traces, evaluable), SNR 3'); print(q[q.evaluable].groupby(['grp','det']).caught.mean().unstack().round(2).to_string())
print('all wrong evaluable:', q[q.evaluable].groupby('det').caught.mean().round(3).to_dict())
sg=D[D.family=='single']
print('single calls per 100 SD (away from the end)'); print(sg.groupby(['snr','det']).apply(lambda d:100*d.calls.sum()/max(d.inner_len.sum(),1e-9)).unstack().round(2).to_string())
