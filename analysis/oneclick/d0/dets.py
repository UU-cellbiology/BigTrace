"""D0: the resolver with the trigger on mu1 alone (ResolverBench -dets mu1 -arms: d0/mu1 for SNR 0 and 3, d0/mu1_snr6 for 6)
against all three detectors (d0/arms, d0/snr6) and the tracer as it is (r1/baseline, r1/snr6). Whole traces only. Also where the
first decision of the crossings fires (the click is 15 SDs before the crossing) and what happens at the 1:2 crossings."""
import os as _os, sys
ROOT = _os.path.dirname(_os.path.dirname(_os.path.abspath(__file__))) + '/'
sys.path.insert(0, ROOT + 'r4')
import numpy as np, pandas as pd
from r4lib import grp, KEY

OKMAP = {'PASS': 'through', 'END': 'end', 'BRIDGE': 'crossed', 'SINGLE': 'complete'}
AMBIG = {'bundle joining', 'kiss curving', 'crossing bending'}
ORDER = ['crossing xy 15-30', 'crossing xy 45-90', 'crossing z', 'crossing 1:2', 'contact ending', 'contact passing',
         'gap empty', 'gap dim', 'bundle straight', 'kiss straight', 'kiss 3SD', 'bundle joining', 'kiss curving',
         'crossing bending', 'end to end', 'single gentle', 'single tight']
pd.set_option('display.width', 220)

def norm(df):
    for c in ['p1', 'p2', 'snr']:
        df[c] = df[c].astype(float).round(5)
    df['variant'] = df.variant.astype(str).replace('nan', '')
    for c in ['seed', 'probe']:
        df[c] = df[c].astype(int)
    return df

def rd(*fs):
    return pd.concat([norm(pd.read_csv(ROOT + f, keep_default_na=False, na_values=['NaN'])) for f in fs])

b = rd('r1/baseline/traces.csv', 'r1/snr6/traces.csv')
b = b[(b.spacing == 0) & (b.role != 'PARALLEL')][KEY + ['fil', 'role', 'outcome']].rename(columns={'outcome': 'out_base'})
C = ['outcome', 'stop', 'n_dec', 'trig_arc_sd', 'trig_why', 'kind', 'final_cat']
al = rd('d0/arms/decisions.csv', 'd0/snr6/decisions.csv')[KEY + C].rename(columns={c: c + '_all' for c in C})
mu = rd('d0/mu1/decisions.csv', 'd0/mu1_snr6/decisions.csv')[KEY + C].rename(columns={c: c + '_mu1' for c in C})
m = b.merge(al, on=KEY).merge(mu, on=KEY)
m['grp'] = m.apply(grp, axis=1)
for k in ['base', 'all', 'mu1']:
    col = 'out_base' if k == 'base' else 'outcome_' + k
    m['ok_' + k] = [o == OKMAP[r] for o, r in zip(m[col], m.role)]
print('probes per SNR:', m.groupby('snr').size().to_dict())

rows = []
for snr, q in m.groupby('snr'):
    mu_ = q[~q.grp.str.startswith('single')]; cl = mu_[~mu_.grp.isin(AMBIG)]; si = q[q.grp.str.startswith('single')]
    r = {'SNR': snr}
    for k, lab in [('base', 'as it is'), ('all', 'all three'), ('mu1', 'mu1 only')]:
        r['multi ' + lab] = round(100 * mu_['ok_' + k].mean(), 1)
    for k, lab in [('base', 'as it is'), ('all', 'all three'), ('mu1', 'mu1 only')]:
        r['clear ' + lab] = round(100 * cl['ok_' + k].mean(), 1)
    for k, lab in [('all', 'all three'), ('mu1', 'mu1 only')]:
        r['single ' + lab] = round(100 * si['ok_' + k].mean(), 1)
    r['dec/probe all'] = round(q.n_dec_all.astype(float).mean(), 2)
    r['dec/probe mu1'] = round(q.n_dec_mu1.astype(float).mean(), 2)
    rows.append(r)
print('\nwhole traces (% correct; clear = without the three ambiguous situations):')
print(pd.DataFrame(rows).set_index('SNR').T.to_string())

tb = m.pivot_table(index='grp', columns='snr', values=['ok_base', 'ok_all', 'ok_mu1'], aggfunc='mean')
tb = (tb * 100).round(0)
tb.columns = [f"{v[3:]} {int(s)}" for v, s in tb.columns]
tb = tb[[f'{w} {s}' for w in ['base', 'all', 'mu1'] for s in [0, 3, 6]]]
print('\nby situation (% correct; base = as it is, all = all three detectors, mu1 = mu1 only), SNR 0 / 3 / 6:')
print(tb.reindex([x for x in ORDER if x in tb.index]).to_string())

ch = m[m.ok_all != m.ok_mu1]
print(f'\noutcomes that differ between all three and mu1 only: {len(ch)}; mu1 better {(ch.ok_mu1 & ~ch.ok_all).sum()}, worse {(~ch.ok_mu1 & ch.ok_all).sum()}')
print(pd.crosstab(ch.grp, [ch.ok_mu1.map({True: 'mu1 better', False: 'mu1 worse'})]).to_string())

# where the first decision fires at crossings (click 15 SDs before the crossing)
cr = m[m.config.isin(['cross_xy', 'cross_xz', 'pass_z']) & (m.role == 'PASS')].copy()
for k in ['all', 'mu1']:
    cr['ta_' + k] = pd.to_numeric(cr['trig_arc_sd_' + k], errors='coerce')
print('\nstraight crossings: arc of the first decision from the click (SDs; crossing at 15), median, per situation and SNR:')
print(cr.groupby(['grp', 'snr'])[['ta_all', 'ta_mu1']].median().round(1).unstack('snr').to_string())
print('\nfirst decision before 11 SDs (more than 4 SDs ahead of the crossing), share:')
cr['early_all'] = cr.ta_all < 11; cr['early_mu1'] = cr.ta_mu1 < 11
print(cr.groupby(['grp', 'snr'])[['early_all', 'early_mu1']].mean().round(2).unstack('snr').to_string())
print('\nfirst decision fired by, straight crossings (all three detectors):')
print(pd.crosstab(cr.grp, cr.trig_why_all).to_string())
