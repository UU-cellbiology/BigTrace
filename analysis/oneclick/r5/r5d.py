import os as _os; ROOT=_os.path.dirname(_os.path.dirname(_os.path.abspath(__file__)))+'/'  # analysis/oneclick/
import sys; sys.path.insert(0,ROOT+'r5')
from r5lib import *
import r5lib
R=ROOT+'r5/'
K2=KEY+['det']
p=pd.read_csv(R+'dets/probes.csv',keep_default_na=False,na_values=['NaN']); a=pd.read_csv(R+'dets/arms.csv',keep_default_na=False,na_values=['NaN'])
p['grp']=p.apply(grp,axis=1)
idx={k:v for k,v in a.groupby(K2,dropna=False)}
OPT=[];CATS=[]
for _,pr in p.iterrows():
    aa=idx.get(tuple(pr[K2]))
    if aa is None or len(aa)==0: OPT.append(None); CATS.append(['E']); continue
    if len(aa)>6: aa=aa.sort_values('sal_rel',ascending=False).head(6)
    L=arms_of(pr,aa); OPT.append(options(L)); CATS.append([x['cat'] for x in L])
def choices(**kw):
    out=[]
    for o,c,(_,pr) in zip(OPT,CATS,p.iterrows()):
        if o is None: out.append('stop'); continue
        kw2=dict(kw)
        if 'route' in kw2:
            r=kw2.pop('route'); lim=kw2.pop('rcmax')
            if r(pr.trig_why): kw2['cmax']=lim
        k=decide(o,**kw2); out.append('stop' if k<0 else c[k])
    return np.array(out)
def correct(df,ch):
    return np.where(df.role=='END',ch=='stop',np.where(df.role=='SINGLE',np.where(df.own_found==1,ch=='own',ch=='stop'),ch=='own'))
BASEOK={'PASS':'through','END':'end','BRIDGE':'crossed','SINGLE':'complete'}
def table(ch,snr=3):
    q=p.copy(); q['ok']=correct(q,ch)
    q=q[q.snr==snr]
    # probes with no trigger for a det: the trace as it is
    allp=q[q.det=='all'][KEY+['role','outcome','grp']].drop_duplicates()
    res={}
    for d in sorted(q.det.unique()):
        qd=q[q.det==d].set_index(KEY)
        m=allp.set_index(KEY)
        ok=[]
        for k,r in m.iterrows():
            if k in qd.index: v=qd.loc[k]; ok.append(bool(v['ok'] if not isinstance(v,pd.DataFrame) else v['ok'].iloc[0]))
            else: ok.append(r.outcome==BASEOK.get(r.role,''))
        m=m.assign(ok=ok); res[d]=m.groupby('grp').ok.mean()
    return pd.DataFrame(res)
if __name__=='__main__':
    pd.set_option('display.width',250)
    print('missing (no trigger) per det, SNR 3:',(p[p.snr==3].groupby('det').size()).to_dict())
    base=choices(tie=10)
    print('\n=== prefer E (10), by detector set, SNR 3'); print(table(base).round(2).to_string())
    print('\n=== noise-free'); print(table(base,snr=0).round(2).to_string())
    ab=lambda w: ('A' not in w) and ('B' not in w)
    for nm,kw in [('kink 60 everywhere',dict(tie=10,cmax=30)),('kink 60 if mu1-only/stall',dict(tie=10,route=ab,rcmax=30)),('kink 40 if mu1-only/stall',dict(tie=10,route=ab,rcmax=20)),('kink 30 if mu1-only/stall',dict(tie=10,route=ab,rcmax=15))]:
        t=table(choices(**kw)); print('\n===',nm,'(det all)'); print(t['all'].round(2).to_dict())
