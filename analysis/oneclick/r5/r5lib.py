import os as _os; ROOT=_os.path.dirname(_os.path.dirname(_os.path.abspath(__file__)))+'/'  # analysis/oneclick/
import sys; sys.path.insert(0,ROOT+'r4')
import numpy as np, pandas as pd, warnings
warnings.filterwarnings('ignore')
from r4lib import grp, KEY
def load(d):
    p=pd.read_csv(d+'/probes.csv',keep_default_na=False,na_values=['NaN']); a=pd.read_csv(d+'/arms.csv',keep_default_na=False,na_values=['NaN'])
    p['grp']=p.apply(grp,axis=1); return p,a
def U(v): v=np.asarray(v,float); n=np.linalg.norm(v); return v/n if n>0 else v
def ang(a,b): return np.degrees(np.arccos(np.clip(np.dot(U(a),U(b)),-1,1)))
def rot_toward(v,w,th):
    """rotate unit v by angle th (rad) toward the component of w perpendicular to v"""
    if th<=0: return v
    wp=w-np.dot(w,v)*v; n=np.linalg.norm(wp)
    if n<1e-12: return v
    return v*np.cos(th)+wp/n*np.sin(th)
def pair_cost(A,B,curv=False,cap=45.0,kmin=0.0,wk=0.0):
    u=B['q']-A['q']; L=np.linalg.norm(u)
    va=-A['d']; vb=B['d']
    if curv:
        ka=A['k']; kb=B['k']
        if np.linalg.norm(ka)>kmin: va=rot_toward(va,ka,min(np.linalg.norm(ka)*L/2,np.radians(cap)))
        if np.linalg.norm(kb)>kmin: vb=rot_toward(vb,-kb,min(np.linalg.norm(kb)*L/2,np.radians(cap)))
    c=0.5*(ang(va,u)+ang(vb,u))
    if wk>0: c+=wk*abs(np.linalg.norm(A['k'])-np.linalg.norm(B['k']))
    return c
def matchings(n):
    def rec(free):
        if not free: yield []; return
        i=free[0]; rest=free[1:]
        for m in rec(rest): yield [(i,None)]+m
        for j in rest:
            for m in rec([k for k in rest if k!=j]): yield [(i,j)]+m
    return list(rec(list(range(n))))
_MC={}
def solve(arms,P=45.0,**kw):
    """returns (partner of arm 0 or -1, best total, best total with a different partner for arm 0)"""
    n=len(arms)
    if n not in _MC: _MC[n]=matchings(n)
    C={}
    def c(i,j):
        if (i,j) not in C: C[(i,j)]=pair_cost(arms[i],arms[j],**kw)
        return C[(i,j)]
    best={}
    for m in _MC[n]:
        t=0.0; pe=-1
        for i,j in m:
            if j is None: t+=P
            else:
                t+=c(i,j)
                if i==0: pe=j
                if j==0: pe=i
        if pe not in best or t<best[pe]: best[pe]=t
    s=sorted(best.items(),key=lambda kv:kv[1])
    return s[0][0], s[0][1], (s[1][1] if len(s)>1 else np.inf)
def arms_of(pr,a):
    E=dict(q=np.array([pr.p0x,pr.p0y,pr.p0z]),d=-U([pr.t0x,pr.t0y,pr.t0z]),k=np.array([pr.kEx,pr.kEy,pr.kEz]),cat='E')
    L=[E]
    for _,r in a.iterrows():
        L.append(dict(q=np.array([r.qx,r.qy,r.qz]),d=U([r.dx,r.dy,r.dz]),k=np.array([r.kx,r.ky,r.kz]),cat=r['cat']))
    return L
def run(p,a,maxarms=7,**kw):
    idx={k:v for k,v in a.groupby(KEY,dropna=False)}
    ch=[];mg=[]
    for _,pr in p.iterrows():
        aa=idx.get(tuple(pr[KEY]))
        if aa is None or len(aa)==0: ch.append('stop'); mg.append(np.inf); continue
        if len(aa)>maxarms-1: aa=aa.sort_values('sal_rel',ascending=False).head(maxarms-1)
        L=arms_of(pr,aa)
        j,b,s=solve(L,**kw)
        ch.append('stop' if j<0 else L[j]['cat']); mg.append(s-b)
    return np.array(ch),np.array(mg)

PSF={'A':np.array([2.,2.,2.]),'D2':np.array([2.,2.,6.])}
def drop_behind(p,a,tol=2.0):
    """drop arms within tol PSF SDs of the backward ray from the trigger point (the own filament behind the entry)"""
    pk=p.set_index(KEY)
    keep=[]
    for i,r in a.iterrows():
        pr=pk.loc[tuple(r[KEY])]
        if isinstance(pr,pd.DataFrame): pr=pr.iloc[0]
        p0=np.array([pr.p0x,pr.p0y,pr.p0z]); t0=U([pr.t0x,pr.t0y,pr.t0z]); q=np.array([r.qx,r.qy,r.qz])
        s=np.dot(q-p0,-t0)
        if s<=0: keep.append(True); continue
        foot=p0-s*t0; d=np.linalg.norm((q-foot)/PSF[r.dataset])
        keep.append(d>tol)
    return a[np.array(keep)]

def options(arms,P=45.0,**kw):
    """{partner of E (-1 alone): (best total with that partner, cost of E's pair)}"""
    n=len(arms)
    if n not in _MC: _MC[n]=matchings(n)
    C={}
    def c(i,j):
        if (i,j) not in C: C[(i,j)]=pair_cost(arms[i],arms[j],**kw)
        return C[(i,j)]
    best={}
    for m in _MC[n]:
        t=0.0; pe=-1
        for i,j in m:
            if j is None: t+=P
            else:
                t+=c(i,j)
                if i==0: pe=j
                if j==0: pe=i
        if pe not in best or t<best[pe]: best[pe]=t
    return {k:(v,(P if k<0 else c(0,k))) for k,v in best.items()}
def decide(opts,tie=0.0,cmax=None):
    o={k:v for k,v in opts.items() if cmax is None or k<0 or v[1]<=cmax}
    b=min(v[0] for v in o.values())
    cand=[k for k,v in o.items() if v[0]<=b+tie]
    return min(cand,key=lambda k:(o[k][1],o[k][0])) if tie>0 else min(o,key=lambda k:o[k][0])
