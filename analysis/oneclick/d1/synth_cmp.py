"""ResolverBench runs on the synthetic set (d1/synth/<run>/decisions.csv) against a base run (2026-12-14): share of probes with the right
outcome (PASS through, END end, BRIDGE crossed, SINGLE complete) per SNR for multi-filament probes, the clear ones (without the ambiguous
situations) and single curves; changed outcomes by situation; decisions and decision time per probe. Writes d1/synth/cmp_<base>_<run>.csv.
Runs of 2026-12-14: before (the preset with that day's additions off: -salreftrail false -sepmax 0 -salfrac 0.5 -borderjunction false
-holdjoin NaN -keeptoshell false), today (-preset), today_opt (-preset -pathtie 5 -pathtiejoint -pathlen 90 -ebackstall true).
Usage: synth_cmp.py base run ..."""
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
BASE, runs = sys.argv[1], sys.argv[2:]
b = load(BASE)
b['grp'] = b.apply(grp, axis=1)
for n in runs:
    if not os.path.exists(ROOT + f'd1/synth/{n}/decisions.csv'):
        continue
    o = load(n)
    m = b.merge(o, on=KEY, suffixes=('_b', '_o'))
    print(f'\n=== {n} against {BASE}: probes {len(m)} (base {len(b)})')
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
    print(f'wrong trace per probe (SDs, mean) {m.wrong_sd_b.astype(float).mean():.2f} -> {m.wrong_sd_o.astype(float).mean():.2f}')
    print(pd.crosstab([ch.grp, ch.outcome_b], ch.outcome_o).to_string())
    m.to_csv(ROOT + f'd1/synth/cmp_{BASE}_{n}.csv', index=False)
