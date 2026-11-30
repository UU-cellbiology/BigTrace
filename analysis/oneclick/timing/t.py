import os as _os; ROOT=_os.path.dirname(_os.path.dirname(_os.path.abspath(__file__)))+'/'  # analysis/oneclick/
import sys; sys.path.insert(0,ROOT+'r4')
import numpy as np, pandas as pd, warnings; warnings.filterwarnings('ignore')
from r4lib import grp
s=pd.read_csv(ROOT+'timing/signals.csv',keep_default_na=False,na_values=['NaN'])
K=['family','config','p1','p2','variant','dataset','snr','seed','probe']
def g2(r):
    if r.config.startswith('par'): return 'parallel <3 SD' if r.p1<3 else 'parallel >=3 SD'
    if r.config=='cross_xy' and r.variant: return 'crossing 1:2, dimmer' if ((r.variant=='ratio0.5')==(r.fil==1)) else 'crossing 1:2, brighter'
    return grp(r)
rows=[]
for k,t in s.groupby(K,sort=False):
    t=t.sort_values('i'); r=t.iloc[0]; d={c:r[c] for c in K+['fil','role','outcome','err_arc_sd']}
    sc=t[t.arc_sd>=3]
    for sig,cond in [('A',sc.A>0.2),('mu1',sc.mu1<0.94),('B',sc.B>1.25)]:
        f=sc[cond]
        d['rel_'+sig]=f.rel_sd.iloc[0] if len(f) else np.nan
        d['nd_'+sig]=f.nd_other.iloc[0] if len(f) else np.nan
    d['evrel_end']=t.rel_sd.iloc[-1]
    rows.append(d)
P=pd.DataFrame(rows); P['grp']=P.apply(g2,axis=1)
P.to_csv(ROOT+'timing/probes.csv',index=False)
pd.set_option('display.width',250)
for snr in [0,3]:
    q=P[P.snr==snr]
    print('\n=== SNR',snr,' median first firing, SDs relative to the event (neg = before), share firing, median distance to other (SD)')
    o=q.groupby('grp').agg(n=('probe','size'),
        A_rel=('rel_A','median'),A_fr=('rel_A',lambda v:v.notna().mean()),A_nd=('nd_A','median'),
        mu1_rel=('rel_mu1','median'),mu1_fr=('rel_mu1',lambda v:v.notna().mean()),mu1_nd=('nd_mu1','median'),
        B_rel=('rel_B','median'),B_fr=('rel_B',lambda v:v.notna().mean()),B_nd=('nd_B','median'))
    print(o.round(2).to_string())
    # order where both A and mu1 fire
    b=q[q.rel_A.notna()&q.rel_mu1.notna()]
    print('A before mu1 (both fired):', (b.groupby('grp').apply(lambda x:((x.rel_A<x.rel_mu1).mean(), (x.rel_mu1-x.rel_A).median(), len(x)))).to_string())
