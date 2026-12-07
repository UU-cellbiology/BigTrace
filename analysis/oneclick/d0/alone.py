"""D0: the entry left alone (FilamentResolver.ALONE), on top of connectivity with the Sato measure (alpha 0.5, above 0.2 of its
reference), 10 SD tube, per click. Cases of a first decision that stops with the entry alone: A no arms, B arms but none connected to
the entry, C connected arms but the pairing leaves the entry alone.
  alone1       ALONE 1: keep the stepper in A, B and C
  alone2_m1.5  ALONE 2: keep the stepper in A and B; in C mask the paths between the paired arms (1.5 SD) and rerun the stepper
  alone2_m1    the same, mask 1.0 SD
ResolverBench -rtube 10 -arms -joins -snr 0,3,6 -perclick -connect 0.2 -sato 0.5 -alone n [-masksd r] -out d0/<folder>.
Against sato0.5_c0.2 (ALONE 0: the entry alone stops). Whole-trace tables: connect.py sato0.5_c0.2 alone1 alone2_m1.5 alone2_m1.
Here: right by case A/B/C, wrong joins and stops, the overshoot past the far end of a PASS probe, escapes of the masked stepper."""
import os, sys
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__))) + '/'
sys.path.insert(0, ROOT + 'r4')
import pandas as pd
from d0lib import grp, KEY, LONG_GAP

OK = {'PASS': 'through', 'END': 'end', 'BRIDGE': 'crossed', 'SINGLE': 'complete'}
W = {'': 'sato0.5_c0.2', '_a1': 'alone1', '_a2': 'alone2_m1.5', '_a3': 'alone2_m1'}
pd.set_option('display.width', 250)


def rd(f):
    d = pd.read_csv(ROOT + 'd0/' + f + '/decisions.csv', keep_default_na=False)
    d['variant'] = d.variant.astype(str)
    return d


cols = ['outcome', 'kind', 'alone', 'escaped', 'n_masked', 'n_escaped', 'wrong_sd']
s = rd(W[''])
m = s[[c for c in s.columns if c not in ('alone', 'escaped', 'n_masked', 'n_escaped')]]
for suf, f in W.items():
    if suf:
        m = m.merge(rd(f)[KEY + cols].rename(columns={c: c + suf for c in cols}), on=KEY)
m = m[m.role != 'PARALLEL'].copy()
m['grp'] = m.apply(grp, axis=1)
# a PASS trace that overshoots the far end by at most 2 SDs counts as through (MultiFilamentBench "overshoot", 2026-12-07)
for c in W:
    m['ok' + c] = [o == OK.get(r) or (r == 'PASS' and o == 'overshoot') for o, r in zip(m['outcome' + c], m.role)]

q = m[m.kind == 'STOP']
print(f'first decision STOP with ALONE 0: {len(q)} probes', q.alone_a2.value_counts().to_dict())
okc = ['ok' + c for c in W]
t = q.groupby('alone_a2')[okc].mean().mul(100).round(0); t['n'] = q.groupby('alone_a2').size()
t.columns = list(W.values()) + ['n']
print('% right by case\n' + t.to_string())
g = q.groupby(['grp', 'alone_a2']); t = g[okc].mean().mul(100).round(0); t['n'] = g.size()
t.columns = list(W.values()) + ['n']
print('\nby situation and case (n >= 10)\n' + t[t.n >= 10].to_string())
for c in W:
    if c:
        print(f'case C outcomes, {W[c]}:', q[q.alone_a2 == 'C']['outcome' + c].value_counts().to_dict())

print('\nmulti-filament probes (single curves and empty gaps of 5 SD or more out): right; right when a PASS trace that ends past the far end is "off" by at most '
      '2 SD of wrong length; wrong joins; stops')
mu = m[~m.grp.str.startswith('single') & (m.grp != LONG_GAP)]
rows = []
for c, f in W.items():
    for snr, x in mu.groupby('snr'):
        o = x['outcome' + c]; w = x['wrong_sd' + c].astype(float)
        rows.append({'run': f, 'snr': snr, 'right %': 100 * x['ok' + c].mean(),
                     'right, overshoot <= 2 SD %': 100 * (x['ok' + c] | ((x.role == 'PASS') & (o == 'off') & (w <= 2))).mean(),
                     'turned/decoy %': 100 * o.isin(['turned', 'decoy']).mean(), 'stopped/early %': 100 * o.isin(['stopped', 'early']).mean(),
                     'off %': 100 * (o == 'off').mean()})
print(pd.DataFrame(rows).set_index(['run', 'snr']).round(1).to_string())

lost = m[m.ok & ~m.ok_a1]
off = lost[lost.outcome_a1 == 'off']
print(f'\nalone1 against ALONE 0: {len(lost)} lost, {len(off)} of them "off"; wrong length of those (SD) quantiles',
      off.wrong_sd_a1.astype(float).quantile([.1, .5, .9, 1]).round(2).to_dict())

for c in ['_a2', '_a3']:
    print(f'{W[c]}: masked decisions {int(m["n_masked" + c].replace("", 0).astype(float).sum())}, escaped '
          f'{int(m["n_escaped" + c].replace("", 0).astype(float).sum())}')
