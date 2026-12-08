"""D0: tubeness (Sato et al. 1998, alpha 0.5; OneClickCore.dTubenessAlpha) instead of the saliency as the tracer's line measure
everywhere (field, line point test, the resolver's fields; connectivity then reads the stored tubeness).
Runs (per click, SNR 0, 3, 6):
  d0/tub/off_ref, d0/tub/off_tub: MultiFilamentBench -perclick -snr 0,3,6 [-tubeness]          (the tracer alone)
  d0/tub/res_ref, d0/tub/res_tub: ResolverBench -arms -joins -snr 0,3,6 -perclick -preset [-tubeness]   (the plugin's resolver)
  d0/tub/off_os, d0/tub/res_os (if there): the same with -onesided (tubeness without the suppression for l1 <= 0,
  SteerableLineFilter.bTubenessOneSided: no hole at a 90 deg crossing)
The *_ref runs must equal r1/perclick and d0/ebackhead_r7.5_l8 (checked first). PASS overshoot of at most 2 SD counts as right
(as rtube_cmp.py); long and dim gaps apart."""
import os
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__))) + '/'
import pandas as pd
from d0lib import grp, KEY, END_LIKE

OKMAP = {'PASS': 'through', 'END': 'end', 'BRIDGE': 'crossed', 'SINGLE': 'complete'}
AMBIG = {'bundle joining', 'kiss curving', 'crossing bending'}
ORDER = ['crossing xy 15-30', 'crossing xy 45-90', 'crossing z', 'crossing 1:2', 'contact ending', 'contact passing',
         'gap empty', 'gap dim', 'long and dim gaps', 'bundle straight', 'kiss straight', 'kiss 3SD', 'bundle joining', 'kiss curving',
         'crossing bending', 'end to end', 'single gentle', 'single tight']
pd.set_option('display.width', 250); pd.set_option('display.max_columns', 40)
ok = lambda o, x: o == OKMAP.get(x, '') or (x == 'PASS' and o == 'overshoot')
cat = lambda o, x: 'right' if ok(o, x) else 'wrong join' if o in ('turned', 'decoy') else 'stop' if o in ('stopped', 'early') else 'off'


def rd(f):
    df = pd.read_csv(ROOT + f, keep_default_na=False, na_values=['NaN'])
    for c in ['p1', 'p2', 'snr']:
        df[c] = df[c].astype(float).round(5)
    df['variant'] = df.variant.astype(str).replace('nan', '')
    for c in ['seed', 'probe']:
        df[c] = df[c].astype(int)
    return df


def same(a, b, cols, lab):
    m = rd(a).merge(rd(b), on=KEY, suffixes=('', '_r'))
    d = {c: int((m[c].astype(str) != m[c + '_r'].astype(str)).sum()) for c in cols}
    print(f'{lab}: {len(m)} matched; differing: {({k: v for k, v in d.items() if v} or "none")}')


print('check of the reference runs:')
same('d0/tub/off_ref/traces.csv', 'r1/perclick/traces.csv', ['outcome', 'stop', 'points', 'wrong_sd'], '  off_ref against r1/perclick')
same('d0/tub/res_ref/decisions.csv', 'd0/ebackhead_r7.5_l8/decisions.csv', ['outcome', 'stop', 'points', 'wrong_sd', 'kind', 'margin'],
     '  res_ref against d0/ebackhead_r7.5_l8')

a = rd('d0/tub/off_ref/traces.csv')
a = a[(a.spacing == 0) & (a.role != 'PARALLEL')]
m = a[KEY + ['fil', 'role', 'outcome']].rename(columns={'outcome': 'o_off'})
RUNS = [('off', None), ('off tub', 'd0/tub/off_tub/traces.csv'), ('res', 'd0/tub/res_ref/decisions.csv'),
        ('res tub', 'd0/tub/res_tub/decisions.csv')]
if os.path.exists(ROOT + 'd0/tub/res_os/decisions.csv'):
    RUNS = RUNS[:2] + [('off os', 'd0/tub/off_os/traces.csv')] + RUNS[2:] + [('res os', 'd0/tub/res_os/decisions.csv')]
for w, f in RUNS[1:]:
    t = rd(f)
    cols = {'outcome': 'o_' + w}
    if 'kind' in t:
        t['dec_ms_sum'] = pd.to_numeric(t.dec_ms_sum, errors='coerce')
        cols.update({'kind': 'k_' + w, 'dec_ms_sum': 't_' + w})
    m = m.merge(t[KEY + list(cols)].rename(columns=cols), on=KEY)
m['grp'] = m.apply(grp, axis=1)
W = [w for w, _ in RUNS]
for w in W:
    m['ok_' + w] = [ok(o, x) for o, x in zip(m['o_' + w], m.role)]
    m['c_' + w] = [cat(o, x) for o, x in zip(m['o_' + w], m.role)]
print('\nprobes', len(m), m.groupby('snr').size().to_dict())

single = m.grp.str.startswith('single'); ld = m.grp.isin(END_LIKE)
mu = m[~single & ~ld]; cl = mu[~mu.grp.isin(AMBIG)]
rows = []
for lab, s in [('multi', mu), ('clear', cl), ('single', m[single]), ('long and dim gaps', m[ld])]:
    for w in W:
        rows.append(dict(set=lab, run=w, **{f'SNR {k:g}': 100 * v for k, v in s.groupby('snr')['ok_' + w].mean().items()},
                         all=100 * s['ok_' + w].mean()))
print('\n% right (off: the tracer alone, res: with the resolver preset; tub: tubeness; os: one-sided tubeness):')
print(pd.DataFrame(rows).set_index(['set', 'run']).round(1).to_string())

print('\nmulti, % by outcome, all SNRs:')
print(pd.DataFrame({w: mu['c_' + w].value_counts(normalize=True).mul(100).round(1) for w in W}).T
      .reindex(columns=['right', 'wrong join', 'stop', 'off']).fillna(0).to_string())

tb = m.pivot_table(index='grp', values=['ok_' + w for w in W], aggfunc='mean').mul(100).round(0)
tb.columns = [c[3:] for c in tb.columns]
print('\nby situation, % right, all SNRs:')
print(tb[W].reindex([x for x in ORDER if x in tb.index]).to_string())

PAIRS = [('off tub', 'off'), ('res tub', 'res')]
if 'res os' in W:
    PAIRS += [('off os', 'off'), ('res os', 'res'), ('off os', 'off tub'), ('res os', 'res tub')]
for w, r in PAIRS:
    ch = m['ok_' + w] != m['ok_' + r]
    g = m[ch].assign(better=lambda d: d['ok_' + w], worse=lambda d: ~d['ok_' + w])
    t = g.groupby('grp')[['better', 'worse']].sum()
    print(f'\n{w} against {r}: better {int(t.better.sum())}, worse {int(t.worse.sum())}; by SNR (better/worse):',
          {k: (int(v.better.sum()), int(v.worse.sum())) for k, v in g.groupby('snr')})
    print(t[(t.better > 0) | (t.worse > 0)].reindex([x for x in ORDER if x in t.index]).dropna().astype(int).T.to_string())
    g[KEY + ['role', 'grp', 'o_' + r, 'o_' + w]].to_csv(ROOT + f'd0/tub/changed_{r.replace(" ", "_")}_{w.replace(" ", "_")}.csv', index=False)

print('\nfirst decision kind, all probes:')
print(pd.DataFrame({w: m['k_' + w].value_counts() for w in W if w.startswith('res')}).fillna(0).astype(int).to_string())
print('\ndecision time per trace (ms), median / 90 %:')
for w in [w for w in W if w.startswith('res')]:
    print(f'  {w}: {m["t_" + w].median():.0f} / {m["t_" + w].quantile(.9):.0f}')

print('\nfirst trigger includes mu1 (% of first decisions):')
TR = {w: rd(f) for w, f in RUNS if f and 'decisions' in f}
print(pd.DataFrame({w: t.groupby('family').trig_why.apply(lambda x: 100 * x.astype(str).str.contains('mu1').mean()) for w, t in TR.items()})
      .round(0).to_string())
