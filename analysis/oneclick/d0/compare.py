"""D0 step 1: the resolver built into OneClickCore (ResolverBench -out d0/full) against the bench's decisions
(JunctionBench -dets all -cone -out r8/at, decided by r8.py with trust the stepper), probe by probe at the first junction.
Writes d0/full/compare.csv (one row per probe, both sides) and prints the agreement and the decision-level summary table."""
import os as _os, sys
ROOT = _os.path.dirname(_os.path.dirname(_os.path.abspath(__file__))) + '/'  # analysis/oneclick/
for s in ['r8', 'r6', 'r5', 'r4']:
    sys.path.insert(0, ROOT + s)
import numpy as np, pandas as pd
import r8
from r8 import prep, bridge3, decide_all, evaluate
from r4lib import grp, KEY

TRUST = 10
D = ROOT + 'd0/full/'

def norm(df):
    for c in ['p1', 'p2', 'snr']:
        df[c] = df[c].astype(float).round(5)
    df['variant'] = df.variant.astype(str).replace('nan', '')
    for c in ['seed', 'probe']:
        df[c] = df[c].astype(int)
    return df

# the bench
p, rows = prep('at')
p = p.reset_index(drop=True)
py = p[KEY + ['fil', 'role', 'trig_arc_sd', 'trig_why', 'follow_sd', 'n_arms']].copy()
py['n_arms6'] = np.minimum(py.n_arms, 6)
py['stepper'] = [r['stepper'] if r['stepper'] is not None else '' for r in rows]
py['margin'] = [r['margin'] for r in rows]
py['choice'] = [bridge3(r) for r in rows]
py['final'] = [decide_all(r, trust=TRUST) for r in rows]
py = norm(py)

# the tracer
j = pd.read_csv(D + 'decisions.csv', keep_default_na=False, na_values=['NaN'])
j = norm(j)
jd = j[j.n_dec > 0].copy()
for c in ['trig_arc_sd', 'follow_sd', 'margin', 'n_arms', 'trusted', 'dec_ms']:
    jd[c] = pd.to_numeric(jd[c], errors='coerce')
jd['n_arms'] = jd.n_arms.astype(int)

m = py.merge(jd[KEY + ['trig_arc_sd', 'trig_why', 'follow_sd', 'n_arms', 'stepper_cat', 'choice_cat', 'final_cat', 'kind', 'margin', 'trusted']],
             on=KEY, how='outer', suffixes=('_b', '_t'), indicator=True)
m['grp'] = m.apply(lambda r: grp(r), axis=1)
both = m[m._merge == 'both'].copy()
print(f'bench probes with a junction {len(py)}, tracer {len(jd)}, both {len(both)}; '
      f'bench only {(m._merge == "left_only").sum()}, tracer only {(m._merge == "right_only").sum()}')

def agree(name, ok):
    print(f'  {name:28s} {ok.mean():6.1%}  ({(~ok).sum()} differ)')
both['stepper_cat'] = both.stepper_cat.fillna('').astype(str)
print('agreement on the probes both have:')
agree('trigger point (arc)', (both.trig_arc_sd_b - both.trig_arc_sd_t).abs() < 0.02)
agree('trigger signals', both.trig_why_b == both.trig_why_t)
agree('separation (follow arc)', (both.follow_sd_b - both.follow_sd_t).abs() < 0.02)
agree('arms (count, top 6)', both.n_arms6 == both.n_arms_t)
agree("stepper's arm", both.stepper == both.stepper_cat)
agree('choice before trust', both.choice == both.choice_cat)
agree('final choice', both.final == both.final_cat)
both['agree'] = both.final == both.final_cat
m.to_csv(D + 'compare.csv', index=False)

print('\nfinal choice differs, by situation (SNR 0 / 3):')
d = both[~both.agree]
if len(d):
    print(d.groupby(['grp', 'snr']).size().unstack(fill_value=0))
    cols = ['grp', 'dataset', 'snr', 'seed', 'probe', 'role', 'trig_arc_sd_b', 'trig_arc_sd_t', 'follow_sd_b', 'follow_sd_t',
            'n_arms6', 'n_arms_t', 'stepper', 'stepper_cat', 'choice', 'choice_cat', 'final', 'final_cat', 'margin_b', 'margin_t']
    pd.set_option('display.width', 250); pd.set_option('display.max_columns', 30); pd.set_option('display.max_rows', 200)
    print(d[cols].to_string(index=False))

# decision-level summary with the tracer's choices in place of the bench's
fin = dict(zip([tuple(r) for r in jd[KEY].values], jd.final_cat))
pk = norm(p[KEY].copy())
seq = iter([fin.get(tuple(r), 'keep') for r in pk.values])
r8.decide_all = lambda r, **kw: next(seq)
mt = evaluate(p, rows)
r8.decide_all = decide_all
mb = evaluate(p, rows, trust=TRUST)
for name, mm in [('bench (trust)', mb), ('tracer', mt)]:
    mm['g'] = mm.apply(grp, axis=1)
    multi = mm[~mm.g.str.startswith('single')]
    clear = multi[~multi.g.isin({'bundle joining', 'kiss curving', 'crossing bending'})]
    print(f'{name}: multi {multi.fin.mean():.1%}, without ambiguous {clear.fin.mean():.1%}')
print((pd.DataFrame({'bench': mb.groupby('g').fin.mean(), 'tracer': mt.groupby('g').fin.mean()}) * 100).round(0))
