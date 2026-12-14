"""Path tie-break (FilamentResolver.PATH_TIE_DEG 10, 2026-12-14) on the synthetic set: ResolverBench -preset (d1/synth/base, the user
preset of 2026-12-14) against -pathtie 10 (d1/synth/pathtie10: costs replaced by path costs, entry's cheapest pair within TIE_DEG) and
-pathtie 10 -pathtiejoint (d1/synth/pathjoint10: the cheapest joint pairing on path costs). Outcome right: PASS through, END end,
BRIDGE crossed, SINGLE complete. Usage: pathtie_cmp.py [run ...] (default pathtie10 pathjoint10)"""
import os, sys
import pandas as pd
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__))) + '/'
sys.path.insert(0, ROOT + 'r4')
from r4lib import grp, KEY
OK = {'PASS': 'through', 'END': 'end', 'BRIDGE': 'crossed', 'SINGLE': 'complete'}
AMBIG = {'bundle joining', 'kiss curving', 'crossing bending'}
pd.set_option('display.width', 250)
def load(n):
    df = pd.read_csv(ROOT + f'd1/synth/{n}/decisions.csv', keep_default_na=False, na_values=['NaN'], low_memory=False)
    for c in ['p1', 'p2', 'snr']: df[c] = df[c].astype(float).round(5)
    df['variant'] = df.variant.astype(str).replace('nan', '')
    for c in ['seed', 'probe']: df[c] = df[c].astype(int)
    df['ok'] = [o == OK.get(r) for o, r in zip(df.outcome, df.role)]
    return df[KEY + ['fil', 'role', 'outcome', 'ok', 'n_dec', 'dec_ms_sum', 'wrong_sd']]
runs = sys.argv[1:] or ['pathtie10', 'pathjoint10']
b = load('base')
b['grp'] = b.apply(grp, axis=1)
for n in runs:
    if not os.path.exists(ROOT + f'd1/synth/{n}/decisions.csv'):
        continue
    o = load(n)
    m = b.merge(o, on=KEY, suffixes=('_b', '_o'))
    print(f'\n=== {n}: probes {len(m)} (base {len(b)})')
    for snr in sorted(m.snr.unique()):
        q = m[m.snr == snr]; mu = q[~q.grp.str.startswith('single')]; cl = mu[~mu.grp.isin(AMBIG)]; si = q[q.grp.str.startswith('single')]
        print(f'SNR {snr:g}: multi {mu.ok_b.mean():.1%} -> {mu.ok_o.mean():.1%}; clear {cl.ok_b.mean():.1%} -> {cl.ok_o.mean():.1%}; '
              f'single {si.ok_b.mean():.1%} -> {si.ok_o.mean():.1%}')
    ch = m[m.outcome_b != m.outcome_o]
    print(f'changed outcomes {len(ch)}: better {(ch.ok_o & ~ch.ok_b).sum()}, worse {(~ch.ok_o & ch.ok_b).sum()}')
    g = ch.groupby('grp')
    print(pd.DataFrame({'better': g.apply(lambda x: (x.ok_o & ~x.ok_b).sum()), 'worse': g.apply(lambda x: (~x.ok_o & x.ok_b).sum()),
                        'n': m.groupby('grp').size().reindex(g.size().index)}).to_string())
    print(f'decisions per probe {m.n_dec_b.astype(float).mean():.2f} -> {m.n_dec_o.astype(float).mean():.2f}; '
          f'decision time per probe {m.dec_ms_sum_b.astype(float).mean():.0f} -> {m.dec_ms_sum_o.astype(float).mean():.0f} ms')
    m.to_csv(ROOT + f'd1/synth/cmp_{n}.csv', index=False)
