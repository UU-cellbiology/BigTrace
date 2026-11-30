import os as _os; ROOT=_os.path.dirname(_os.path.dirname(_os.path.abspath(__file__)))+'/'  # analysis/oneclick/
import numpy as np, pandas as pd, warnings, sys
warnings.filterwarnings('ignore')
R=ROOT+'r3/'
pd.set_option('display.width',260); pd.set_option('display.max_rows',300)
e=pd.read_csv(R+'full/exits.csv')
e=e[e.strategy!='none']
def grp(r):
    c=r.config
    if c=='cross_xy':
        if isinstance(r.variant,str): return 'crossing 1:2'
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
e['grp']=e.apply(grp,axis=1)
e['wrong']=e.outcome.isin(['turned','decoy','midline','mixed'])
e['sr']=e.strategy+' '+e.radius.astype(int).astype(str)
hasown=e.role.isin(['PASS','BRIDGE','SINGLE'])
def tab(q,col,f):
    return q.groupby(['grp','sr'])[col].apply(f).unstack().round(2)
for snr in [0,3]:
    q=e[(e.snr==snr)]
    print('\n===== SNR',snr)
    print('own exit found (roles with an own exit)'); print(tab(q[hasown],'own_found',lambda s:s.mean()))
    h=q[q.strategy=='half']
    print('half: own exit connects, given found'); print(tab(h[hasown&(h.own_found==1)],'own_connect',lambda s:(s==1).mean()))
    print('half: some other arm connects (share of probes)'); print(tab(h,'other_connect',lambda s:(s>0).mean()))
    print('other arms found (mean)'); print(tab(q,'n_other_arms',lambda s:s.mean()))
    print('noise candidates (mean)'); print(tab(q,'n_noise',lambda s:s.mean()))
f=e[(e.strategy=='follow')&(e.radius==3)]
print('\nfollow distance (SDs) median by group'); print(f.groupby('grp').follow_sd.median().round(1))
print('ms per probe by strategy/radius'); print(e.groupby('sr').ms.median().round(1))
print('trigger reason', e.drop_duplicates(['family','config','p1','p2','variant','dataset','snr','seed','probe']).trig_why.value_counts().to_dict())
