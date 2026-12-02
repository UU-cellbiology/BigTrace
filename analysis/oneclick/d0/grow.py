"""D0: a tube that grows 5 -> 7.5 -> 10 SDs, replayed offline on the first decision of every probe (ResolverBench -rtube r -arms
-snr 0,3,6 -out d0/tube<r>; the first trigger fires at the same arc for all three radii, so the first decision at each radius is
exactly what the growing tube would see there). At each radius a rule looks only at what the resolver has there (its arms, their
brightness, its decision); when it fires, the decision is taken again at the next radius. The first decision is right when it
takes the own continuation (PASS, BRIDGE) or stops (END); for
SINGLE, takes the own continuation or stops with the trace complete. Whole traces are not replayed (later decisions depend on the path).
Time: the sum of the first-decision times of the radii visited (the three runs ran in parallel)."""
import os as _os, sys
ROOT = _os.path.dirname(_os.path.dirname(_os.path.abspath(__file__))) + '/'
sys.path.insert(0, ROOT + 'r4')
import numpy as np, pandas as pd
from r4lib import grp, KEY

RS = ['5', '7.5', '10']
AMBIG = {'bundle joining', 'kiss curving', 'crossing bending'}
ORDER = ['crossing xy 15-30', 'crossing xy 45-90', 'crossing z', 'crossing 1:2', 'contact ending', 'contact passing',
         'gap empty', 'gap dim', 'bundle straight', 'kiss straight', 'kiss 3SD', 'bundle joining', 'kiss curving',
         'crossing bending', 'end to end', 'single gentle', 'single tight']
BRIGHT = 1.35  # an arm brighter than this x the trace's reference: merged (arm measurement: 79% of merged arms, 3% of others)
pd.set_option('display.width', 230)

def norm(df):
    for c in ['p1', 'p2', 'snr']:
        df[c] = df[c].astype(float).round(5)
    df['variant'] = df.variant.astype(str).replace('nan', '')
    for c in ['seed', 'probe']:
        df[c] = df[c].astype(int)
    return df

def rd(f):
    return norm(pd.read_csv(ROOT + f, keep_default_na=False, na_values=['NaN']))

m = None
for r in RS:
    t = rd(f'd0/tube{r}/decisions.csv')
    t = t[KEY + ['fil', 'role', 'kind', 'final_cat', 'n_arms', 'dec_ms', 'outcome']].copy()
    t['dec_ms'] = pd.to_numeric(t.dec_ms, errors='coerce')
    a = rd(f'd0/tube{r}/arms.csv')
    a['bright'] = pd.to_numeric(a.bright, errors='coerce')
    mb = a.groupby(KEY).bright.max().rename('max_bright').reset_index()
    t = t.merge(mb, on=KEY, how='left')
    t['ok'] = np.where(t.role == 'END', t.final_cat == 'stop', t.final_cat == 'own')
    # a single filament: its first decision is usually at its end; a stop there is right when the trace is complete
    t.loc[t.role == 'SINGLE', 'ok'] = (t.final_cat == 'own') | ((t.final_cat == 'stop') & (t.outcome == 'complete'))
    t = t.rename(columns=lambda c: c if c in KEY + ['fil', 'role'] else f'{c}_{r}')
    m = t if m is None else m.merge(t, on=KEY + ['fil', 'role'])
m = m[m.kind_5 != '']  # probes with a decision
m['grp'] = m.apply(grp, axis=1)
print('probes with a first decision per SNR:', m.groupby('snr').size().to_dict())

RULES = {
    'merged arm': lambda q, r: q['max_bright_' + r] > BRIGHT,
    'stop': lambda q, r: q['kind_' + r] == 'STOP',
    'entry alone (stop or bridge)': lambda q, r: q['kind_' + r].isin(['STOP', 'BRIDGE']),
    'merged arm or stop': lambda q, r: (q['max_bright_' + r] > BRIGHT) | (q['kind_' + r] == 'STOP'),
    'merged arm or entry alone': lambda q, r: (q['max_bright_' + r] > BRIGHT) | q['kind_' + r].isin(['STOP', 'BRIDGE']),
}

def replay(rule):
    at = pd.Series('5', index=m.index)
    for lo, hi in [('5', '7.5'), ('7.5', '10')]:
        go = (at == lo) & rule(m, lo).fillna(False)
        at[go] = hi
    ok = pd.Series([m.at[i, 'ok_' + r] for i, r in at.items()], index=m.index)
    ms = pd.Series(sum(np.where(at.map(RS.index) >= RS.index(r), m['dec_ms_' + r], 0) for r in RS), index=m.index)
    return at, ok, ms

res = {f'fixed {r}': (pd.Series(r, index=m.index), m['ok_' + r], m['dec_ms_' + r]) for r in RS}
for name, f in RULES.items():
    res['grow: ' + name] = replay(f)
best = m[['ok_' + r for r in RS]].any(axis=1)
res['best of the three (upper bound)'] = (None, best, None)

rows = []
for name, (at, ok, ms) in res.items():
    r_ = {}
    for snr in [0, 3, 6]:
        q = m.snr == snr
        mu = q & ~m.grp.str.startswith('single'); cl = mu & ~m.grp.isin(AMBIG); si = q & m.grp.str.startswith('single')
        r_[f'multi {snr}'] = 100 * ok[mu].mean(); r_[f'clear {snr}'] = 100 * ok[cl].mean(); r_[f'single {snr}'] = 100 * ok[si].mean()
    if at is not None:
        r_['at 5 / 7.5 / 10 (%)'] = ' / '.join(f'{100 * (at == r).mean():.0f}' for r in RS)
        r_['ms median / 90th'] = f'{ms.median():.0f} / {ms.quantile(.9):.0f}'
    rows.append(pd.Series(r_, name=name))
tb = pd.DataFrame(rows)
num = [c for c in tb.columns if c.split()[0] in ('multi', 'clear', 'single')]
tb[num] = tb[num].astype(float).round(1)
print('\nfirst decision right (%), per SNR; where the decision ends up; first-decision time (ms):')
print(tb[[f'{k} {s}' for k in ['multi', 'clear', 'single'] for s in [0, 3, 6]]].to_string())
print(tb[['at 5 / 7.5 / 10 (%)', 'ms median / 90th']].dropna().to_string())

print('\nby situation, first decision right (%), all SNR:')
sit = pd.DataFrame({name: ok.groupby(m.grp).mean() * 100 for name, (at, ok, ms) in res.items()}).round(0)
print(sit.reindex([x for x in ORDER if x in sit.index]).to_string())

for name in ['grow: merged arm', 'grow: merged arm or stop']:
    at, ok, ms = res[name]
    for ref in ['fixed 5', 'fixed 10']:
        o = res[ref][1]
        ch = ok != o
        print(f'\n{name} against {ref}: better {(ok & ~o).sum()}, worse {(~ok & o).sum()}')
        print(pd.crosstab(m.grp[ch], ok[ch].map({True: 'better', False: 'worse'})).to_string())

print('\nhow often each rule fires at 5 SD, by situation and role (share of probes):')
fire = pd.DataFrame({name: f(m, '5').fillna(False).groupby([m.grp, m.role]).mean() for name, f in RULES.items()}).round(2)
print(fire.to_string())
