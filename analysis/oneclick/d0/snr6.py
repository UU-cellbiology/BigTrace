"""D0: does SNR 6 tell the same as SNR 3? Whole traces of the tracer as it is (r1/baseline spacing 0 for SNR 0 and 3,
MultiFilamentBench -snr 6 -out r1/snr6) and with the resolver (ResolverBench -arms: d0/arms for SNR 0 and 3, d0/snr6 for 6),
the arms of the first decision by where they lie, and the kinds of failure at crossings. Scored on whole traces only (the decision
level needs JunctionBench data, which has SNR 0 and 3 only)."""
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

def rd(f):
    return norm(pd.read_csv(ROOT + f, keep_default_na=False, na_values=['NaN']))

b = pd.concat([rd('r1/baseline/traces.csv'), rd('r1/snr6/traces.csv')])
b = b[(b.spacing == 0) & (b.role != 'PARALLEL')]
t = pd.concat([rd('d0/arms/decisions.csv'), rd('d0/snr6/decisions.csv')])
a = pd.concat([rd('d0/arms/arms.csv'), rd('d0/snr6/arms.csv')])
m = b[KEY + ['fil', 'role', 'outcome']].merge(t[KEY + ['outcome', 'stop', 'kind', 'n_dec']], on=KEY, suffixes=('_b', '_r'))
m['grp'] = m.apply(grp, axis=1)
m['ok_b'] = [o == OKMAP[r] for o, r in zip(m.outcome_b, m.role)]
m['ok_r'] = [o == OKMAP[r] for o, r in zip(m.outcome_r, m.role)]
print('probes per SNR:', m.groupby('snr').size().to_dict())

rows = []
for snr, q in m.groupby('snr'):
    mu = q[~q.grp.str.startswith('single')]; cl = mu[~mu.grp.isin(AMBIG)]; si = q[q.grp.str.startswith('single')]
    rows.append({'SNR': snr, 'multi as it is': mu.ok_b.mean(), 'multi resolver': mu.ok_r.mean(), 'clear as it is': cl.ok_b.mean(),
                 'clear resolver': cl.ok_r.mean(), 'single as it is': si.ok_b.mean(), 'single resolver': si.ok_r.mean(),
                 'decisions/probe': q.n_dec.astype(float).mean()})
print('\nwhole traces (share correct; clear = without the three ambiguous situations):')
sm = pd.DataFrame(rows).set_index('SNR')
for c in sm.columns[:-1]:
    sm[c] = (sm[c] * 100).round(1)
print(sm.round(2).to_string())

tb = m.pivot_table(index='grp', columns='snr', values=['ok_b', 'ok_r'], aggfunc='mean')
tb = (tb * 100).round(0)
tb.columns = [f"{'as it is' if v == 'ok_b' else 'resolver'} {int(s)}" for v, s in tb.columns]
tb = tb[[f'{w} {s}' for w in ['as it is', 'resolver'] for s in [0, 3, 6]]]
print('\nby situation (% correct), SNR 0 / 3 / 6:')
print(tb.reindex([x for x in ORDER if x in tb.index]).to_string())

# arms of the first decision
a['cls'] = np.select([a.n_fil_near >= 2, (a.n_fil_near == 1) & (a.d_end >= 0) & (a.d_end <= 2), a.n_fil_near == 1],
                     ['merged', 'filament end', 'one filament'], 'nothing')
print('\narms by class (share) per SNR:')
print(pd.crosstab(a.cls, a.snr, normalize='columns').round(3).to_string())
print('\nmerged against the rest (arms on a filament), per SNR:')
for snr, q in a[a.cls != 'nothing'].groupby('snr'):
    n = (q.cls == 'merged').sum()
    out = []
    for name, f in [('mu1 < 0.94', q.mu1 < 0.94), ('brightness > 1.35', q.bright > 1.35), ('branches(3 SD) >= 3', q.nb3 >= 3)]:
        out.append(f'{name}: {(f & (q.cls == "merged")).sum()}/{n} merged, {(f & (q.cls != "merged")).sum()}/{(q.cls != "merged").sum()} others')
    print(f'  SNR {snr:g}: ' + '; '.join(out))

tk = a[a.is_taken == 1][KEY + ['cls', 'mu1']]
m2 = m.merge(tk, on=KEY, how='left')
m2['taken'] = m2.cls.fillna(m2.kind.map({'STOP': 'stop', 'BRIDGE': 'bridge'})).fillna('no decision')
multi = m2[~m2.grp.str.startswith('single')]
print('\nmulti-filament probes: the arm taken at the first decision (n, share of traces correct), per SNR:')
g = multi.groupby(['taken', 'snr'])
print(pd.DataFrame({'n': g.size(), 'trace ok': g.ok_r.mean().round(2)}).unstack('snr').to_string())

cr = multi[multi.grp.str.startswith('crossing')]
w = cr[~cr.ok_r]
print('\ncrossings with a wrong trace, by kind (n), per SNR (of crossing probes:', cr.groupby('snr').size().to_dict(), '):')
print(pd.crosstab([w.grp, w.taken], w.snr).to_string())

print('\n1:2 crossings with a wrong trace (all SNR): configuration, dataset, SNR, seed, probe, outcome, first decision')
w12 = m2[(m2.grp == 'crossing 1:2') & ~m2.ok_r]
print(w12.groupby(['p1', 'variant', 'dataset', 'snr']).size().unstack('snr', fill_value=0).to_string())
print(w12[w12.snr == 0][['p1', 'variant', 'dataset', 'seed', 'probe', 'fil', 'outcome_r', 'kind', 'taken']].to_string())
