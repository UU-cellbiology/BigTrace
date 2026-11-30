import os as _os; ROOT=_os.path.dirname(_os.path.dirname(_os.path.abspath(__file__)))+'/'  # analysis/oneclick/
import sys; sys.path.insert(0,ROOT+'r5')
from r5lib import *
R=ROOT+'r5/'
K2=KEY+['det']
BASEOK={'PASS':'through','END':'end','BRIDGE':'crossed','SINGLE':'complete'}
def run_dir(d,dets,tie=10,snr=3):
    p=pd.read_csv(R+d+'/probes.csv',keep_default_na=False,na_values=['NaN']); a=pd.read_csv(R+d+'/arms.csv',keep_default_na=False,na_values=['NaN'])
    p=p[p.det.isin(dets)&(p.snr==snr)].reset_index(drop=True); p['grp']=p.apply(grp,axis=1)
    idx={k:v for k,v in a.groupby(K2,dropna=False)}
    ch=[]
    for _,pr in p.iterrows():
        aa=idx.get(tuple(pr[K2]))
        if aa is None or len(aa)==0: ch.append('stop'); continue
        if len(aa)>6: aa=aa.sort_values('sal_rel',ascending=False).head(6)
        L=arms_of(pr,aa); o=options(L); k=decide(o,tie=tie); ch.append('stop' if k<0 else L[k]['cat'])
    ch=np.array(ch)
    ok=np.where(p.role=='END',ch=='stop',np.where(p.role=='SINGLE',np.where(p.own_found==1,ch=='own',ch=='stop'),ch=='own'))
    err=pd.to_numeric(p.err_arc_sd,errors='coerce'); late=err.notna()&(p.trig_arc_sd>err)
    p['ok']=ok&~late; p['late']=late
    return p
def per_group(p,dets,ref):
    # probes with no row for a det: the trace as it is (outcome from the reference rows)
    allp=ref[KEY+['role','outcome','grp']].drop_duplicates(subset=KEY).set_index(KEY)
    res={}
    for d in dets:
        qd=p[p.det==d].drop_duplicates(subset=KEY).set_index(KEY)['ok']
        ok=[bool(qd[k]) if k in qd.index else (r.outcome==BASEOK.get(r.role,'')) for k,r in allp.iterrows()]
        res[d]=pd.Series(ok,index=allp.index).groupby(allp.grp.values).mean()
    return pd.DataFrame(res)
if __name__=='__main__':
    pd.set_option('display.width',250)
    dets=['all','A','mu1','B']
    p0=run_dir('dets',dets); p1=run_dir('eback',dets)
    ref=pd.concat([p0,p1])
    t0=per_group(p0,dets,ref); t1=per_group(p1,dets,ref)
    t=pd.concat({'entry at trigger':t0,'entry 2.5 SDs back':t1},axis=1)
    print(t.round(2).to_string())
