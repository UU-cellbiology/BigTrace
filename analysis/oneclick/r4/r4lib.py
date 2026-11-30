import numpy as np, pandas as pd, itertools, warnings
warnings.filterwarnings('ignore')
KEY=['family','config','p1','p2','variant','dataset','snr','seed','probe']
def grp(r):
    c=r.config
    if c=='cross_xy':
        if isinstance(r.variant,str) and r.variant: return 'crossing 1:2'
        return 'crossing xy 15-30' if r.p1<=30 else 'crossing xy 45-90'
    if c in ('cross_xz','pass_z'): return 'crossing z'
    if c in ('arcs_xy','arcs_3d','s_arc'): return 'crossing bending'
    if c in ('contact','contact_xz'): return 'contact ending' if r.role=='END' else 'contact passing'
    if c=='vee': return 'end to end'
    if r.family=='bundle': return 'bundle joining' if r.fil==1 else 'bundle straight'
    if c=='kiss': return ('kiss curving' if r.fil==1 else 'kiss straight') if r.p1<=2 else 'kiss 3SD'
    if c=='gap': return 'gap empty'
    if c=='dim': return 'gap dim'
    if r.family=='single': return 'single tight' if 'tight' in c else 'single gentle'
    return c
def load(d):
    p=pd.read_csv(d+'/probes.csv',keep_default_na=False,na_values=['NaN']); c=pd.read_csv(d+'/cands.csv',keep_default_na=False,na_values=['NaN'])
    p['grp']=p.apply(grp,axis=1)
    return p,c
def ang(a,b):
    a=np.asarray(a,float); b=np.asarray(b,float)
    na=np.linalg.norm(a,axis=-1); nb=np.linalg.norm(b,axis=-1)
    return np.degrees(np.arccos(np.clip((a*b).sum(-1)/(na*nb),-1,1)))
def unit(v):
    v=np.asarray(v,float); return v/np.linalg.norm(v)
def pair_cost(qa,da,qb,db):
    u=np.asarray(qb,float)-np.asarray(qa,float)
    return 0.5*(ang(-np.asarray(da),u)+ang(db,u))
def best_matching(n,cost,P):
    """arms 0..n-1, cost[i][j]; each arm matched once or left alone at penalty P; returns partner list (-1 alone)"""
    best=(np.inf,None)
    def rec(free,acc,part):
        nonlocal best
        if acc>=best[0]: return
        if not free:
            best=(acc,part.copy()); return
        i=free[0]; rest=free[1:]
        part[i]=-1; rec(rest,acc+P,part)
        for j in rest:
            part[i]=j; part[j]=i
            rec([k for k in rest if k!=j],acc+cost[i][j],part)
            part[j]=-1
        part[i]=-1
    rec(list(range(n)),0.0,[-1]*n)
    return best[1]
def choose(pr,cs,rule,P=45.0,wB=0.0,heading='t0',minsal=0.0):
    """index (into cs rows) of the exit the rule chooses, or -1 (none: stop)"""
    cs=cs[cs.sal_rel>=minsal]
    if len(cs)==0: return None
    t0=np.array([pr[heading+'x'],pr[heading+'y'],pr[heading+'z']]); p0=np.array([pr.p0x,pr.p0y,pr.p0z])
    Q=cs[['qx','qy','qz']].values; D=cs[['dx','dy','dz']].values
    lb=np.abs(np.log(np.clip(cs.ic.values,1e-9,None)/pr.refT)) if pr.refT>0 else np.zeros(len(cs))
    if rule=='dir': s=ang(t0,D)
    elif rule=='pos': s=ang(t0,Q-p0)
    elif rule=='line': s=np.array([pair_cost(p0,-t0,q,d) for q,d in zip(Q,D)])
    elif rule=='bright': s=lb
    elif rule=='line+bright': s=np.array([pair_cost(p0,-t0,q,d) for q,d in zip(Q,D)])+wB*np.degrees(lb)/np.degrees(np.log(2))*1.0
    elif rule=='joint':
        arms=[(p0,-t0,pr.refT)]+[(q,d,i) for q,d,i in zip(Q,D,cs.ic.values)]
        n=len(arms); C=np.zeros((n,n))
        for i in range(n):
            for j in range(i+1,n):
                c=pair_cost(arms[i][0],arms[i][1],arms[j][0],arms[j][1])
                if wB>0 and arms[i][2]>0 and arms[j][2]>0: c+=wB*abs(np.log(arms[i][2]/arms[j][2]))/np.log(2)
                C[i][j]=C[j][i]=c
        part=best_matching(n,C,P)
        return cs.index[part[0]-1] if part[0]>0 else -1
    if rule in ('dir','pos','line','bright','line+bright'):
        if P is not None and rule!='bright':
            ok=s<=P
            if not ok.any(): return -1
            s=np.where(ok,s,np.inf)
        return cs.index[int(np.argmin(s))]
def evaluate(p,c,rule,**kw):
    g=c.groupby(KEY,dropna=False)
    idx={k:v for k,v in g}
    out=[]
    for _,pr in p.iterrows():
        k=tuple(pr[KEY])
        cs=idx.get(k)
        if cs is None or len(cs)==0: ch=None
        else: ch=choose(pr,cs,rule,**kw)
        if ch is None or ch==-1: res='stop'
        else: res=c.loc[ch,'cat']
        out.append(res)
    q=p.copy(); q['choice']=out; return q

SDU=2.0
def entry_arc(pr,lag=2.0):
    """tangent T at p0, curvature k and normal N from the chords over the last 2 SDs (t0) and 6 SDs (t0l):
    on a circle the two chords differ by k*lag SDs*SDU in direction"""
    t0=unit([pr.t0x,pr.t0y,pr.t0z]); tl=unit([pr.t0lx,pr.t0ly,pr.t0lz])
    a=np.cross(tl,t0); sa=np.linalg.norm(a)
    th=np.radians(ang(tl,t0))
    if sa<1e-6 or th<1e-4: return t0,0.0,np.zeros(3)
    a=a/sa; k=th/(lag*SDU)          # chord midpoints are 1 and 3 SDs back: 2 SDs apart
    # tangent at p0: t0 rotated forward by k*1SD about a
    phi=k*1.0*SDU; N0=np.cross(a,t0)
    T=t0*np.cos(phi)+N0*np.sin(phi); N=np.cross(a,T)
    return T,k,N
def arc_cost(pr,Q,D,wpos=10.0,kmax=None):
    p0=np.array([pr.p0x,pr.p0y,pr.p0z]); T,k,N=entry_arc(pr)
    if kmax is not None: k=min(k,kmax)
    out=[]
    for q,d in zip(Q,D):
        if k<1e-4:
            s=max(np.dot(q-p0,T),0.0); pos=p0+s*T; tan=T
        else:
            C=p0+N/k; v=q-C
            phi=np.arctan2(np.dot(v,T),np.dot(v,-N))
            if phi<0: phi+=2*np.pi
            pos=C+(-N*np.cos(phi)+T*np.sin(phi))/k; tan=T*np.cos(phi)+N*np.sin(phi)
        dist=np.linalg.norm(q-pos)/SDU
        out.append(ang(tan,d)+wpos*dist)
    return np.array(out)
