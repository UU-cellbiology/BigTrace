"""D0: tube radius with the separation point L SDs ahead after a stepper stop (FilamentResolver.R_TUBE, SEP_EXT_SD), ALONE 2 with mask
1.0 SD, Sato connectivity (alpha 0.5, above 0.2), per click: ResolverBench -rtube R -arms -joins -snr 0,3,6 -perclick -connect 0.2
-sato 0.5 -alone 2 -masksd 1 -sepext L -out d0/sepext<L>_r<R> (R 10: d0/sepext<L>; L 0, R 10: d0/alone2_m1).
Against the tracer as it is (r1/perclick) and R 10 + L 6. PASS overshoot of at most 2 SD counts as right; long and dim gaps apart.
Usage: rtube_cmp.py [REF]   (REF: the run better/worse is counted against, default R10 L6)"""
import os as _os
import sys as _sys
ROOT = _os.path.dirname(_os.path.dirname(_os.path.abspath(__file__))) + '/'
import pandas as pd
from d0lib import grp, KEY, END_LIKE

OKMAP = {'PASS': 'through', 'END': 'end', 'BRIDGE': 'crossed', 'SINGLE': 'complete'}
AMBIG = {'bundle joining', 'kiss curving', 'crossing bending'}
ORDER = ['crossing xy 15-30', 'crossing xy 45-90', 'crossing z', 'crossing 1:2', 'contact ending', 'contact passing',
         'gap empty', 'gap dim', 'long and dim gaps', 'bundle straight', 'kiss straight', 'kiss 3SD', 'bundle joining', 'kiss curving',
         'crossing bending', 'end to end', 'single gentle', 'single tight']
RUNS = [('R10 L0', 'alone2_m1'), ('R10 L6', 'sepext6'), ('R7.5 L6', 'sepext6_r7.5'), ('R5 L6', 'sepext6_r5'),
        ('R7.5 L8', 'sepext8_r7.5'), ('R5 L8', 'sepext8_r5')]
# the entry 2.5 SDs back when mu1 fired (-eback 2.5, FilamentResolver.ENTRY_BACK_SD), if run
RUNS += [(w, f) for w, f in [('R10 L6 E2.5', 'eback_r10_l6'), ('R7.5 L8 E2.5', 'eback_r7.5_l8'),
                             # only the heading from 2.5 SDs back (-ebackhead 2.5, FilamentResolver.ENTRY_BACK_HEADING)
                             ('R7.5 L8 H2.5', 'ebackhead_r7.5_l8')]
         if _os.path.exists(ROOT + f'd0/{f}/decisions.csv')]
REF = _sys.argv[1] if len(_sys.argv) > 1 else 'R10 L6'   # the run better/worse is counted against
pd.set_option('display.width', 250); pd.set_option('display.max_columns', 40)
ok = lambda o, x: o == OKMAP[x] or (x == 'PASS' and o == 'overshoot')
cat = lambda o, x: 'right' if ok(o, x) else 'wrong join' if o in ('turned', 'decoy') else 'stop' if o in ('stopped', 'early') else 'off'

def rd(f):
    df = pd.read_csv(ROOT + f, keep_default_na=False, na_values=['NaN'])
    for c in ['p1', 'p2', 'snr']:
        df[c] = df[c].astype(float).round(5)
    df['variant'] = df.variant.astype(str).replace('nan', '')
    for c in ['seed', 'probe']:
        df[c] = df[c].astype(int)
    return df

b = rd('r1/perclick/traces.csv')
m = b[(b.spacing == 0) & (b.role != 'PARALLEL')][KEY + ['fil', 'role', 'outcome']].rename(columns={'outcome': 'o_base'})
for w, f in RUNS:
    t = rd(f'd0/{f}/decisions.csv')
    t['dec_ms_sum'] = pd.to_numeric(t.dec_ms_sum, errors='coerce')
    m = m.merge(t[KEY + ['outcome', 'kind', 'dec_ms_sum']].rename(columns={'outcome': 'o_' + w, 'kind': 'k_' + w, 'dec_ms_sum': 't_' + w}), on=KEY)
m['grp'] = m.apply(grp, axis=1)
W = ['base'] + [w for w, _ in RUNS]
for w in W:
    m['ok_' + w] = [ok(o, x) for o, x in zip(m['o_' + w], m.role)]
    m['c_' + w] = [cat(o, x) for o, x in zip(m['o_' + w], m.role)]
print('probes', len(m), m.groupby('snr').size().to_dict())

single = m.grp.str.startswith('single'); ld = m.grp.isin(END_LIKE)
mu = m[~single & ~ld]; cl = mu[~mu.grp.isin(AMBIG)]
rows = []
for lab, s in [('multi', mu), ('clear', cl), ('single', m[single]), ('long and dim gaps', m[ld])]:
    for w in W:
        rows.append(dict(set=lab, run=w, **{f'SNR {k:g}': 100 * v for k, v in s.groupby('snr')['ok_' + w].mean().items()}))
print('\n% right (base = tracer as it is):')
print(pd.DataFrame(rows).set_index(['set', 'run']).round(1).to_string())

print('\nmulti, % by outcome, all SNRs:')
print(pd.DataFrame({w: mu['c_' + w].value_counts(normalize=True).mul(100).round(1) for w in W}).T[['right', 'wrong join', 'stop', 'off']].to_string())

tb = m.pivot_table(index='grp', values=['ok_' + w for w in W], aggfunc='mean').mul(100).round(0)
tb.columns = [c[3:] for c in tb.columns]
print('\nby situation, % right, all SNRs:')
print(tb[W].reindex([x for x in ORDER if x in tb.index]).to_string())

for w, _ in RUNS:
    if w == REF:
        continue
    ch = m['ok_' + w] != m['ok_' + REF]
    g = m[ch].assign(better=lambda d: d['ok_' + w], worse=lambda d: ~d['ok_' + w])
    t = g.groupby('grp')[['better', 'worse']].sum()
    print(f'\n{w} against {REF}: better {int(t.better.sum())}, worse {int(t.worse.sum())}')
    print(t[(t.better > 0) | (t.worse > 0)].reindex([x for x in ORDER if x in t.index]).dropna().astype(int).T.to_string())

print('\nfirst decision kind, all probes:')
print(pd.DataFrame({w: m['k_' + w].value_counts() for w, _ in RUNS}).fillna(0).astype(int).to_string())
print('\ndecision time per trace (ms), median / 90 %:')
for w, _ in RUNS:
    print(f'  {w}: {m["t_" + w].median():.0f} / {m["t_" + w].quantile(.9):.0f}')
