import os as _os; ROOT=_os.path.dirname(_os.path.dirname(_os.path.abspath(__file__)))+'/'  # analysis/oneclick/
import sys; sys.path.insert(0,ROOT+'r5')
from r5lib import *
D=ROOT+'r5/'+(sys.argv[1] if len(sys.argv)>1 else 'full')
p,a=load(D)
V=[('tube',dict()),('tube, curvature extrapolated',dict(curv=True)),('tube, curvature match 300',dict(wk=300)),('tube, curvature match 600',dict(wk=600)),('tube, curvature match 1000',dict(wk=1000))]
out=p[KEY+['fil','role','grp','own_found','n_arms','trig_why','ms']].copy()
for name,kw in V:
    ch,mg=run(p,a,**kw); out[name]=ch; out[name+' margin']=mg; print('done',name,flush=True)
r4=pd.read_csv(ROOT+'r4/full/choices.csv',keep_default_na=False,na_values=['NaN'])
r4=r4[KEY+['joint, P 45','straight line','own_found']].rename(columns={'joint, P 45':'R4 joint','straight line':'R4 straight','own_found':'r4_own_found'})
for c in ['p1','p2','snr']: r4[c]=r4[c].astype(float); out[c]=out[c].astype(float)
out=out.merge(r4,on=KEY,how='left')
out.to_csv(D+'/choices.csv',index=False)
