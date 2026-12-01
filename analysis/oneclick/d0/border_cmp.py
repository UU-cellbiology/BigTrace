"""D0: the border band (OneClickCore.dBorderSD = 2): ResolverBench -out d0/border against step 2 (d0/full) and the tracer as it is (r1/baseline)."""
import sys, pandas as pd
import os; ROOT=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))+'/'
for s in ['r8','r6','r5','r4']: sys.path.insert(0,ROOT+s)
from r4lib import grp, KEY
OK={'PASS':'through','END':'end','BRIDGE':'crossed','SINGLE':'complete'}
AMBIG={'bundle joining','kiss curving','crossing bending'}
def norm(df):
    for c in ['p1','p2','snr']: df[c]=df[c].astype(float).round(5)
    df['variant']=df.variant.astype(str).replace('nan','')
    for c in ['seed','probe']: df[c]=df[c].astype(int)
    return df
b=pd.read_csv(ROOT+'r1/baseline/traces.csv',keep_default_na=False,na_values=['NaN'])
b=norm(b[(b.spacing==0)&(b.role!='PARALLEL')].copy())
f=norm(pd.read_csv(ROOT+'d0/full/decisions.csv',keep_default_na=False,na_values=['NaN']))
o=norm(pd.read_csv(ROOT+'d0/border/decisions.csv',keep_default_na=False,na_values=['NaN']))
m=b[KEY+['fil','role','outcome','stop']].merge(f[KEY+['outcome','stop','n_dec']],on=KEY,suffixes=('_b','_f')).merge(o[KEY+['outcome','stop','n_dec']].rename(columns={'outcome':'outcome_o','stop':'stop_o','n_dec':'n_dec_o'}),on=KEY)
m['grp']=m.apply(grp,axis=1)
for k in 'bfo': m['ok_'+k]=[x==OK[r] for x,r in zip(m['outcome_'+k],m.role)]
print('probes',len(m))
for snr in [0,3]:
    q=m[m.snr==snr]; mu=q[~q.grp.str.startswith('single')]; cl=mu[~mu.grp.isin(AMBIG)]; si=q[q.grp.str.startswith('single')]
    print(f'SNR {snr}: multi as it is {mu.ok_b.mean():.1%}, step 2 {mu.ok_f.mean():.1%}, border {mu.ok_o.mean():.1%}; clear {cl.ok_b.mean():.1%}, {cl.ok_f.mean():.1%}, {cl.ok_o.mean():.1%}; single {si.ok_b.mean():.1%}, {si.ok_f.mean():.1%}, {si.ok_o.mean():.1%}')
ch=m[m.outcome_f!=m.outcome_o]
print('\nchanged outcomes:',len(ch),' better',(ch.ok_o&~ch.ok_f).sum(),' worse',(~ch.ok_o&ch.ok_f).sum())
print(pd.crosstab([ch.grp,ch.outcome_f],ch.outcome_o))
print('\nBORDER stops (border run):',(m.stop_o=='BORDER').sum(),' of which outcome changed',((m.stop_o=='BORDER')&(m.outcome_f!=m.outcome_o)).sum())
print('decisions per probe: step 2',m.n_dec.astype(float).mean().round(2),' border',m.n_dec_o.astype(float).mean().round(2))
q=m[m.snr==3]; g=q.groupby('grp')
t=pd.DataFrame({'as it is':g.ok_b.mean(),'step 2':g.ok_f.mean(),'border':g.ok_o.mean(),'n':g.size()})
t=t[(t['step 2']!=t['border'])]
print('\nSNR 3, groups that changed (%):'); print((t[['as it is','step 2','border']]*100).round(0).join(t.n).to_string())
