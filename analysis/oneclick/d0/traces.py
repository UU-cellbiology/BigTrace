"""D0 step 2: whole traces with the resolver in the tracer (ResolverBench -out d0/full) against the tracer as it is
(MultiFilamentBench -puncta -out r1/baseline, continuous images) and against the decision-level score of step 1
(the tracer's first decision, scored as r8.py does). Writes d0/full/traces_cmp.csv and prints the tables."""
import os as _os, sys
ROOT = _os.path.dirname(_os.path.dirname(_os.path.abspath(__file__))) + '/'  # analysis/oneclick/
for s in ['r8', 'r6', 'r5', 'r4']:
    sys.path.insert(0, ROOT + s)
import numpy as np, pandas as pd
import r8
from r8 import prep, evaluate, decide_all
from r4lib import grp, KEY

OKMAP = {'PASS': 'through', 'END': 'end', 'BRIDGE': 'crossed', 'SINGLE': 'complete'}
AMBIG = {'bundle joining', 'kiss curving', 'crossing bending'}
ORDER = ['crossing xy 15-30', 'crossing xy 45-90', 'crossing z', 'crossing 1:2', 'contact ending', 'contact passing',
         'gap empty', 'gap dim', 'bundle straight', 'kiss straight', 'kiss 3SD', 'bundle joining', 'kiss curving',
         'crossing bending', 'end to end', 'single gentle', 'single tight']

def norm(df):
    for c in ['p1', 'p2', 'snr']:
        df[c] = df[c].astype(float).round(5)
    df['variant'] = df.variant.astype(str).replace('nan', '')
    for c in ['seed', 'probe']:
        df[c] = df[c].astype(int)
    return df

b = pd.read_csv(ROOT + 'r1/baseline/traces.csv', keep_default_na=False, na_values=['NaN'])
b = norm(b[(b.spacing == 0) & (b.role != 'PARALLEL')].copy())
t = norm(pd.read_csv(ROOT + 'd0/full/decisions.csv', keep_default_na=False, na_values=['NaN']))
m = b[KEY + ['fil', 'role', 'outcome', 'stop', 'wrong_sd', 'points']].merge(
    t[KEY + ['outcome', 'stop', 'wrong_sd', 'points', 'n_dec', 'kind', 'final_cat', 'trig_why']], on=KEY, suffixes=('_b', '_r'))
m['grp'] = m.apply(grp, axis=1)
m['ok_b'] = [o == OKMAP[r] for o, r in zip(m.outcome_b, m.role)]
m['ok_r'] = [o == OKMAP[r] for o, r in zip(m.outcome_r, m.role)]

# decision level (step 1): the tracer's first decision scored as r8.py; probes without a junction as the tracer is
p, rows = prep('at')
fin = dict(zip([tuple(r) for r in t[KEY].values], t.final_cat.fillna('')))
pk = norm(p[KEY].copy())
seq = iter([fin.get(tuple(r)) or 'keep' for r in pk.values])
r8.decide_all = lambda r, **kw: next(seq)
dl = norm(evaluate(p, rows, snr=3))
dl0 = norm(evaluate(p, rows, snr=0)) if False else None
r8.decide_all = decide_all
m = m.merge(dl[KEY + ['fin']].rename(columns={'fin': 'ok_d'}), on=KEY, how='left')
print(f'probes {len(m)} (baseline {len(b)}, resolver {len(t)})')

def table(q, label):
    g = q.groupby('grp')
    tb = pd.DataFrame({'as it is': g.ok_b.mean(), 'decision': g.ok_d.mean(), 'trace': g.ok_r.mean(),
                       'wrong SD as it is': g.wrong_sd_b.mean(), 'wrong SD trace': g.wrong_sd_r.mean(), 'n': g.size()})
    tb = tb.reindex([x for x in ORDER if x in tb.index])
    for c in ['as it is', 'decision', 'trace']:
        tb[c] = (tb[c] * 100).round(0)
    multi = q[~q.grp.str.startswith('single')]
    clear = multi[~multi.grp.isin(AMBIG)]
    print(f'\n{label}: multi as it is {multi.ok_b.mean():.1%}, decision {multi.ok_d.mean():.1%}, trace {multi.ok_r.mean():.1%}; '
          f'without ambiguous {clear.ok_b.mean():.1%}, {clear.ok_d.mean():.1%}, {clear.ok_r.mean():.1%}')
    pd.set_option('display.width', 200)
    print(tb.round(2).to_string())

table(m[m.snr == 3], 'SNR 3')
q0 = m[m.snr == 0]
multi0 = q0[~q0.grp.str.startswith('single')]
print(f'\nSNR 0: multi as it is {multi0.ok_b.mean():.1%}, trace {multi0.ok_r.mean():.1%}')

q = m[m.snr == 3]
print('\nSNR 3, decision level against trace level (rows: decision ok, columns: trace ok):')
print(pd.crosstab(q.ok_d, q.ok_r))
print('\nwhere they differ, by situation and trace outcome:')
d = q[q.ok_d != q.ok_r]
print(pd.crosstab([d.grp, d.ok_d], d.outcome_r))
print('\nstop reasons of the resolved traces (SNR 3):')
print(pd.crosstab(q.grp, q.stop_r))
m.to_csv(ROOT + 'd0/full/traces_cmp.csv', index=False)
