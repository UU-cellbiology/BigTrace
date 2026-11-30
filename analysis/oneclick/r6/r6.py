import os as _os; ROOT=_os.path.dirname(_os.path.dirname(_os.path.abspath(__file__)))+'/'  # analysis/oneclick/
import sys; sys.path.insert(0,ROOT+'r5')
from r5lib import *
R=ROOT+'r6/'
K2=KEY+['det']
BASEOK={'PASS':'through','END':'end','BRIDGE':'crossed','SINGLE':'complete'}
def best_matching(L,Pp=45.0):
    n=len(L)
    if n not in r5_MC: r5_MC[n]=matchings(n)
    best=None;bt=np.inf
    C={}
    for m in r5_MC[n]:
        t=0
        for i,j in m:
            if j is None: t+=Pp
            else:
                if (i,j) not in C: C[(i,j)]=pair_cost(L[i],L[j])
                t+=C[(i,j)]
        if t<bt: bt=t;best=m
    return best
r5_MC={}
def load(d=R+'full'):
    p=pd.read_csv(d+'/probes.csv',keep_default_na=False,na_values=['NaN']); a=pd.read_csv(d+'/arms.csv',keep_default_na=False,na_values=['NaN'])
    c=pd.read_csv(d+'/cone.csv',keep_default_na=False,na_values=['NaN'])
    p['grp']=p.apply(grp,axis=1)
    return p,a,c
def prepare(p,a,c):
    ia={k:v for k,v in a.groupby(K2,dropna=False)}; ic={k:v for k,v in c.groupby(K2,dropna=False)}
    rows=[]
    for _,pr in p.iterrows():
        k=tuple(pr[K2]); aa=ia.get(k); cc=ic.get(k)
        if aa is not None and len(aa)>6: aa=aa.sort_values('sal_rel',ascending=False).head(6)
        if aa is None or len(aa)==0: part='stop'; paired=False; L=None
        else:
            L=arms_of(pr,aa); o=options(L); kk=decide(o,tie=10); part='stop' if kk<0 else L[kk]['cat']
            m=best_matching(L); paired=any(i!=0 and j is not None and j!=0 for i,j in m)
        rows.append(dict(part=part,paired=paired,n_arms=0 if aa is None else len(aa),cone=cc,E=dict(q=np.array([pr.p0x,pr.p0y,pr.p0z]),d=-U([pr.t0x,pr.t0y,pr.t0z]),k=np.zeros(3)),refT=pr.refT))
    return rows
def bridge(r,rule,gate,amax=45,bmax=30,smin=0.5,bwin=None,wB=30):
    if r['part']!='stop': return r['part']
    if gate=='never': return 'stop'
    if gate=='no arms' and r['n_arms']>0: return 'stop'
    if gate=='no paired arms' and r['paired']: return 'stop'
    cc=r['cone']
    if cc is None or len(cc)==0: return 'stop'
    q=cc[(cc.alpha<=amax)&(cc.beta<=bmax)&(cc.sal_rel>=smin)]
    if bwin is not None and r['refT']>0: q=q[(q.ic/r['refT']>=bwin[0])&(q.ic/r['refT']<=bwin[1])]
    if len(q)==0: return 'stop'
    if rule=='nearest': k=q.dist_sd.values
    else:
        k=np.array([pair_cost(r['E'],dict(q=np.array([x.qx,x.qy,x.qz]),d=U([x.dx,x.dy,x.dz]),k=np.zeros(3))) for _,x in q.iterrows()])
        if rule=='straight+bright' and r['refT']>0: k=k+wB*np.abs(np.log2(np.clip(q.ic.values,1e-9,None)/r['refT']))
    return q['cat'].values[int(np.argmin(k))]
def score(p,ch,snr=3):
    q=p.copy(); q['ch']=ch
    ok=np.where(q.role=='END',q.ch=='stop',np.where(q.role=='SINGLE',np.where(q.own_found==1,q.ch=='own',q.ch=='stop'),q.ch=='own'))
    err=pd.to_numeric(q.err_arc_sd,errors='coerce'); late=err.notna()&(q.trig_arc_sd>err)
    q['ok']=ok&~late
    return q[q.snr==snr]

def prepare2(p,a,c):
    ia={k:v for k,v in a.groupby(K2,dropna=False)}; ic={k:v for k,v in c.groupby(K2,dropna=False)}
    rows=[]
    for _,pr in p.iterrows():
        k=tuple(pr[K2]); aa=ia.get(k); cc=ic.get(k)
        if aa is not None and len(aa)>6: aa=aa.sort_values('sal_rel',ascending=False).head(6)
        lines=[]
        if aa is None or len(aa)==0: part='stop'; paired=False
        else:
            L=arms_of(pr,aa); o=options(L); kk=decide(o,tie=10); part='stop' if kk<0 else L[kk]['cat']
            m=best_matching(L)
            for i,j in m:
                if i!=0 and j is not None and j!=0: lines+= [(L[i]['q'],L[i]['d']),(L[j]['q'],L[j]['d'])]
            paired=len(lines)>0
        rows.append(dict(part=part,paired=paired,lines=lines,n_arms=0 if aa is None else len(aa),cone=cc,E=dict(q=np.array([pr.p0x,pr.p0y,pr.p0z]),d=-U([pr.t0x,pr.t0y,pr.t0z]),k=np.zeros(3)),refT=pr.refT,ds=pr.dataset))
    return rows
def bridge3(r,rule='straight',amax=45,bmax=30,smin=0.5,tol=1.5,bdir=30):
    """bridge whenever E is left alone, but never onto the line of an arm that paired with another arm"""
    if r['part']!='stop': return r['part']
    cc=r['cone']
    if cc is None or len(cc)==0: return 'stop'
    q=cc[(cc.alpha<=amax)&(cc.beta<=bmax)&(cc.sal_rel>=smin)]
    if len(q)==0: return 'stop'
    psf=PSF[r['ds']]
    keep=[]
    for _,x in q.iterrows():
        X=np.array([x.qx,x.qy,x.qz]); D=U([x.dx,x.dy,x.dz]); ok=True
        for (Q,Dl) in r['lines']:
            v=X-Q; foot=Q+np.dot(v,Dl)*Dl
            if np.linalg.norm((X-foot)/psf)<=tol and ang(D,Dl)%180 in () or (np.linalg.norm((X-foot)/psf)<=tol and min(ang(D,Dl),180-ang(D,Dl))<=bdir): ok=False; break
        keep.append(ok)
    q=q[np.array(keep)]
    if len(q)==0: return 'stop'
    if rule=='nearest': k=q.dist_sd.values
    else: k=np.array([pair_cost(r['E'],dict(q=np.array([x.qx,x.qy,x.qz]),d=U([x.dx,x.dy,x.dz]),k=np.zeros(3))) for _,x in q.iterrows()])
    return q['cat'].values[int(np.argmin(k))]
