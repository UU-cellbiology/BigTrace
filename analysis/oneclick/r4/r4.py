import os as _os; ROOT=_os.path.dirname(_os.path.dirname(_os.path.abspath(__file__)))+'/'  # analysis/oneclick/
import sys; sys.path.insert(0,ROOT+'r4')
from r4lib import *
D=sys.argv[1] if len(sys.argv)>1 else 'full'
p,c=load(D); idx={k:v for k,v in c.groupby(KEY,dropna=False)}
def run(rule,**kw):
    res=[]
    for _,pr in p.iterrows():
        cs=idx.get(tuple(pr[KEY]))
        if cs is None or len(cs)==0: res.append('stop'); continue
        if rule=='arc':
            Q=cs[['qx','qy','qz']].values; Dd=cs[['dx','dy','dz']].values; s=arc_cost(pr,Q,Dd)
            P=kw.get('P')
            if P is not None and not (s<=P).any(): res.append('stop'); continue
            if P is not None: s=np.where(s<=P,s,np.inf)
            res.append(c.loc[cs.index[int(np.argmin(s))],'cat']); continue
        ch=choose(pr,cs,rule,**kw)
        res.append('stop' if ch is None or ch==-1 else c.loc[ch,'cat'])
    return np.array(res)
RULES=[('heading: exit direction',dict(rule='dir',P=None)),('straight line',dict(rule='line',P=None)),('arc (entry curvature)',dict(rule='arc',P=None)),
       ('brightness',dict(rule='bright')),('straight line + brightness',dict(rule='line+bright',P=None,wB=30)),
       ('joint, P 30',dict(rule='joint',P=30)),('joint, P 45',dict(rule='joint',P=45)),('joint, P 60',dict(rule='joint',P=60)),
       ('joint + brightness, P 45',dict(rule='joint',P=45,wB=30)),('straight line, stop > 45',dict(rule='line',P=45))]
out=p[KEY+['fil','role','grp','own_found','ps_fil','n_cand']].copy()
for name,kw in RULES:
    kw=dict(kw); rule=kw.pop('rule'); out[name]=run(rule,**kw); print('done',name,flush=True)
out.to_csv(D+'/choices.csv',index=False)
