import os as _os; ROOT=_os.path.dirname(_os.path.dirname(_os.path.abspath(__file__)))+'/'  # analysis/oneclick/
import sys; sys.path.insert(0,ROOT+'r5')
from r5lib import *
R=ROOT+'r5/'
def build(d,drop=False):
    p,a=load(R+d)
    if drop: a=drop_behind(p,a)
    idx={k:v for k,v in a.groupby(KEY,dropna=False)}
    OPT=[];CATS=[];NB=[]
    for _,pr in p.iterrows():
        aa=idx.get(tuple(pr[KEY]))
        if aa is None or len(aa)==0: OPT.append(None); CATS.append(['E']); NB.append(0); continue
        NB.append((aa['cat']=='back').sum())
        if len(aa)>6: aa=aa.sort_values('sal_rel',ascending=False).head(6)
        L=arms_of(pr,aa); OPT.append(options(L)); CATS.append([x['cat'] for x in L])
    return p,OPT,CATS,np.array(NB)
def evalrule(p,OPT,CATS,snr=3,flag=None,**kw):
    ch=[];mg=[]
    for o,cats in zip(OPT,CATS):
        if o is None: ch.append('stop'); mg.append(np.inf); continue
        k=decide(o,**kw); ch.append('stop' if k<0 else cats[k])
        ts=sorted(v[0] for v in o.values()); mg.append(ts[1]-ts[0] if len(ts)>1 else np.inf)
    q=p.copy(); q['ch']=ch; q['mg']=mg
    q=q[(q.snr==snr)&(((q.role.isin(['PASS','BRIDGE']))&(q.own_found==1))|(q.role=='END')|(q.role=='SINGLE'))]
    corr=np.where(q.role.isin(['END','SINGLE'])&(q.own_found==0),q.ch=='stop',q.ch=='own')
    q['res']=np.where(corr,'correct','wrong')
    if flag is not None: q['res']=np.where(q.mg<flag,'ask',q.res)
    return q
if __name__=='__main__':
    for d,drop in [('full',False),('full',True),('back',False)]:
        p,O,C,NB=build(d,drop); print(d,'drop' if drop else '', 'probes with a back arm (SNR 3):', round(float((NB[p.snr==3]>0).mean()),3))
        R_={'plain':evalrule(p,O,C).groupby('grp').res.apply(lambda s:(s=='correct').mean()),
            'E tie 10':evalrule(p,O,C,tie=10).groupby('grp').res.apply(lambda s:(s=='correct').mean())}
        print(pd.DataFrame(R_).round(2).T.to_string())
