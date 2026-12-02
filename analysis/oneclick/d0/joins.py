"""D0: the joins of the resolver with a 10 SD tube (ResolverBench -rtube 10 -arms -joins -snr 0,3,6 -out d0/joins10; observe-only
diagnostics, the traces are those of d0/tube10). One row per join (ARM: onto another arm; BRIDGE: onto a point in the cone ahead), any
decision of the trace. The target is right when it lies on the own continuation (never for END probes). Per join: the saliency along
the Hermite curve (relative to the trace's reference; dark: below 0.5), and the stepper run on from the separation point until it is
3 SDs farther from the entry than the target: whether it comes within 2 SDs of the target (reaches it) and where it ends."""
import os as _os, sys
ROOT = _os.path.dirname(_os.path.dirname(_os.path.abspath(__file__))) + '/'
sys.path.insert(0, ROOT + 'r4')
import numpy as np, pandas as pd
from r4lib import grp, KEY

ORDER = ['crossing xy 15-30', 'crossing xy 45-90', 'crossing z', 'crossing 1:2', 'contact ending', 'contact passing',
         'gap empty', 'gap dim', 'bundle straight', 'kiss straight', 'kiss 3SD', 'bundle joining', 'kiss curving',
         'crossing bending', 'end to end', 'single gentle', 'single tight']
REACH = 2.0
pd.set_option('display.width', 230)

def rd(f):
    df = pd.read_csv(ROOT + f, keep_default_na=False, na_values=['NaN'])
    for c in ['p1', 'p2', 'snr']:
        df[c] = df[c].astype(float).round(5)
    df['variant'] = df.variant.astype(str).replace('nan', '')
    return df

a = rd('d0/tube10/decisions.csv'); b = rd('d0/joins10/decisions.csv')
mm = a.merge(b, on=KEY, suffixes=('_a', '_b'))
print(f'traces against d0/tube10: {len(mm)} of {len(a)} probes matched; outcome identical {(mm.outcome_a == mm.outcome_b).mean():.4f}, '
      f'points identical {(mm.points_a == mm.points_b).mean():.4f}')

j = rd('d0/joins10/joins.csv')
for c in ['target_sd', 'join_len_sd', 'join_dark_sd', 'join_dark_frac', 'join_min_sal', 'step_reach_sd', 'step_arc_sd']:
    j[c] = pd.to_numeric(j[c], errors='coerce')
j['grp'] = j.apply(grp, axis=1)
j['right'] = j.target_cat == 'own'
j['reach'] = j.step_reach_sd <= REACH
print(f'\njoins: {len(j)} ({j.kind.value_counts().to_dict()}), in {j.groupby(KEY).ngroups} traces; target right {j.right.mean():.1%}')

print('\nper situation: joins, target right, longest dark stretch along the join (SDs, median), the stepper reaches the target:')
g = j.groupby('grp')
t = pd.DataFrame({'n': g.size(), 'BRIDGE': g.kind.apply(lambda k: (k == 'BRIDGE').sum()), 'right': g.right.mean().round(2),
                  'len': g.join_len_sd.median().round(1), 'dark': g.join_dark_sd.median().round(1),
                  'dark frac': g.join_dark_frac.median().round(2), 'reach': g.reach.mean().round(2),
                  'reach & right': g.apply(lambda q: (q.reach & q.right).mean()).round(2)})
print(t.reindex([x for x in ORDER if x in t.index]).to_string())

print('\nlongest dark stretch along the join (SDs): quantiles 10/50/90 %, by kind and whether the target is right')
print(j.groupby(['kind', 'right']).join_dark_sd.quantile([.1, .5, .9]).unstack().round(1).to_string())
print('\nBRIDGE probes (crossing a real gap) against the rest, joins with the target right:')
q = j[j.right]
print(q.groupby(q.role == 'BRIDGE').join_dark_sd.quantile([.1, .5, .9, 1]).unstack().round(1).rename(index={True: 'gap probes', False: 'others'}).to_string())

print('\nthe stepper run on, against the target (rows) and the kind:')
print(pd.crosstab([j.kind, j.right.map({True: 'target right', False: 'target wrong'})],
                  [j.reach.map({True: 'reaches', False: 'does not'}), j.step_stalled.map({1: 'stalled', 0: 'ran'})]).to_string())
print('\nwhere the stepper ends when it does not reach the target (label), by target right:')
nr = j[~j.reach]
print(pd.crosstab(nr.step_end_cat, nr.right.map({True: 'target right', False: 'target wrong'})).to_string())

print('\njoins where the stepper reaches the target: the Hermite curve against the stepper (dark stretch along the join, SDs):')
r = j[j.reach]
print(r.groupby(['kind', 'right']).join_dark_sd.describe()[['count', '50%', '75%', 'max']].round(1).to_string())
print('\nexamples: the stepper reaches a right target, the join has a dark stretch >= 3 SDs (as case h):')
ex = r[r.right & (r.join_dark_sd >= 3)]
print(ex.groupby('grp').size().to_string())
print(ex[KEY[1:] + ['role', 'dec', 'kind', 'target_sd', 'join_dark_sd', 'step_reach_sd', 'outcome']].head(15).to_string())
