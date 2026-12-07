"""D0: the separation point L SDs ahead of the entry when the stepper stops inside the junction (FilamentResolver.SEP_EXT_SD),
on top of ALONE 2 with mask 1.0 SD (d0/alone2_m1). Per click (ResolverBench -rtube 10 -arms -joins -snr 0,3,6 -perclick
-connect 0.2 -sato 0.5 -alone 2 -masksd 1 -sepext L -out d0/sepext<L>). PASS overshoot of at most 2 SD counts as right.
Usage: sepext_cmp.py [L ...] (default 4 6)"""
import os as _os, sys
ROOT = _os.path.dirname(_os.path.dirname(_os.path.abspath(__file__))) + '/'
sys.path.insert(0, ROOT + 'r4')
import pandas as pd
from d0lib import grp, KEY, END_LIKE

OKMAP = {'PASS': 'through', 'END': 'end', 'BRIDGE': 'crossed', 'SINGLE': 'complete'}
ok = lambda o, x: o == OKMAP[x] or (x == 'PASS' and o == 'overshoot')
LS = sys.argv[1:] or ['4', '6']
pd.set_option('display.width', 250)

def rd(f):
    df = pd.read_csv(ROOT + f, keep_default_na=False, na_values=['NaN'])
    for c in ['p1', 'p2', 'snr']:
        df[c] = df[c].astype(float).round(5)
    df['variant'] = df.variant.astype(str).replace('nan', '')
    return df

def cat(o, x):
    return 'right' if ok(o, x) else 'wrong join' if o in ('turned', 'decoy') else \
        'stop' if o in ('stopped', 'early') else 'off' if o in ('off', 'overshoot') else o

base = rd('d0/alone2_m1/decisions.csv')
m = base[base.role != 'PARALLEL'][KEY + ['fil', 'role', 'outcome', 'kind', 'alone']].rename(columns={'outcome': 'out_0', 'kind': 'kind_0', 'alone': 'alone_0'})
for L in LS:
    t = rd(f'd0/sepext{L}/decisions.csv')
    t['n_ext'] = pd.to_numeric(t.n_ext, errors='coerce').fillna(0)
    t['sep_ext_sd'] = pd.to_numeric(t.sep_ext_sd, errors='coerce')
    m = m.merge(t[KEY + ['outcome', 'kind', 'alone', 'n_ext', 'sep_ext_sd']].rename(
        columns=lambda c: c if c in KEY else f'{c}_{L}'), on=KEY)
m['grp'] = m.apply(grp, axis=1)
multi = ~m.grp.str.startswith('single') & ~m.grp.isin(END_LIKE)
for w in ['0'] + LS:
    m[f'cat_{w}'] = [cat(o, x) for o, x in zip(m[f'out_{w}' if w == '0' else f'outcome_{w}'], m.role)]

print(f'probes {len(m)} (multi {multi.sum()})')
for L in LS:
    e = m[f'n_ext_{L}'] > 0
    f = m[f'sep_ext_sd_{L}'] > 0
    print(f'L {L}: traces with an extension {e.sum()}, in the first decision {f.sum()}; '
          f'extension length (SD) median {m.loc[f, f"sep_ext_sd_{L}"].median():.1f}')

print('\nmulti-filament probes (long and dim gaps out), % by outcome (0 = alone2_m1):')
rows = {}
for w in ['0'] + LS:
    for s in sorted(m.snr.unique()):
        c = m.loc[multi & (m.snr == s), f'cat_{w}']
        rows[(f'L {w}', s)] = (100 * c.value_counts(normalize=True)).round(1)
print(pd.DataFrame(rows).T.fillna(0)[['right', 'wrong join', 'stop', 'off']])

for L in LS:
    ch = m[f'cat_0'] != m[f'cat_{L}']
    print(f'\nL {L} against alone2_m1: {ch.sum()} outcomes differ; changes (from -> to):')
    print(pd.Series(list(zip(m.loc[ch, 'cat_0'], m.loc[ch, f'cat_{L}']))).value_counts().to_string())
    print('by situation: better (to right) / worse (from right) / other')
    g = m[ch].assign(better=lambda d: d[f'cat_{L}'] == 'right', worse=lambda d: d.cat_0 == 'right')
    g['other'] = ~g.better & ~g.worse
    print(g.groupby('grp')[['better', 'worse', 'other']].sum().to_string())
    e = m[f'n_ext_{L}'] > 0
    print(f'changed outcomes in traces without any extension: {(ch & ~e).sum()}')
    f = m[f'sep_ext_sd_{L}'] > 0
    print('first decision extended: kind (rows alone2_m1, columns L)')
    print(pd.crosstab(m.loc[f, 'kind_0'], m.loc[f, f'kind_{L}'], margins=True).to_string())
