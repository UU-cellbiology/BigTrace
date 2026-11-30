import os as _os; ROOT=_os.path.dirname(_os.path.dirname(_os.path.abspath(__file__)))+'/'  # analysis/oneclick/
import sys; sys.path.insert(0,ROOT+'r6'); sys.path.insert(0,ROOT+'r5')
from r6 import *
S=ROOT+''
OKMAP={'PASS':'through','END':'end','BRIDGE':'crossed','SINGLE':'complete'}
def prep(d):
    p,a,c=load(S+'r8/'+d)
    rows=prepare2(p,a,c)
    ia={k:v for k,v in a.groupby(K2,dropna=False)}
    for r,(_,pr) in zip(rows,p.iterrows()):
        aa=ia.get(tuple(pr[K2]))
        if aa is not None and len(aa)>6: aa=aa.sort_values('sal_rel',ascending=False).head(6)
        r['stepper']=None; r['margin']=np.inf
        if aa is not None and len(aa):
            L=arms_of(pr,aa); o=options(L)
            ts=sorted(v[0] for v in o.values()); r['margin']=ts[1]-ts[0] if len(ts)>1 else np.inf
            on=np.where(aa.on_trace.values==1)[0]
            if len(on): r['stepper']=aa['cat'].values[on[0]]
        r['ab']=pr.ab_seen==1; r['stalled']=pr.stalled==1; r['base_ok']=pr.outcome==OKMAP.get(pr.role,'')
    return p,rows
def decide_all(r,trust=None,needab=False):
    """returns a choice, or 'keep' for the stepper's own path"""
    if needab and not r['ab'] and not r['stalled']: return 'keep'
    ch=bridge3(r)
    if trust is not None and r['margin']<trust and r['stepper'] is not None and ch!=r['stepper']: return r['stepper']
    return ch
def evaluate(p,rows,snr=3,**kw):
    ch=np.array([decide_all(r,**kw) for r in rows]); keep=ch=='keep'
    ok=np.where(p.role=='END',ch=='stop',np.where(p.role=='SINGLE',np.where(p.own_found==1,ch=='own',ch=='stop'),ch=='own'))
    err=pd.to_numeric(p.err_arc_sd,errors='coerce'); late=(err.notna()&(p.trig_arc_sd>err)).values
    ok=np.where(keep,[r['base_ok'] for r in rows],ok&~late)
    q=p.assign(ok=ok,keep=keep); q=q[q.snr==snr]
    # probes without a trigger: the tracer as it is (from R1)
    t=pd.read_csv(S+'r1/baseline/traces.csv',keep_default_na=False,na_values=['NaN']); t=t[(t.spacing==0)&(t.snr==snr)&(t.role!='PARALLEL')].copy()
    t['grp']=t.apply(grp,axis=1); t['base_ok']=[o==OKMAP.get(r,'') for o,r in zip(t.outcome,t.role)]
    for c in ['p1','p2','snr']: t[c]=t[c].astype(float); q[c]=q[c].astype(float)
    t['variant']=t.variant.astype(str).replace('nan',''); q['variant']=q.variant.astype(str).replace('nan','')
    m=t.merge(q[KEY+['ok','keep']],on=KEY,how='left'); m['fin']=np.where(m.ok.isna(),m.base_ok,m.ok.astype(bool))
    return m
