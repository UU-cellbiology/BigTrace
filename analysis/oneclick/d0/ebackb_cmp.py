"""D0: the heading taken 2.5 SDs back also when the trigger was B alone (FilamentResolver.ENTRY_BACK_B), per line measure
(saliency, tubeness, one-sided tubeness). Runs (per click, SNR 0, 3, 6; d0/trig):
  res_<m>:    ResolverBench -snr 0,3,6 -perclick -preset -tube [-tubeness|-onesided]
  ebfull_<m>: the same with -ebackb
  res_os_p05, ebfull_os_p05: one-sided with -mu1pow 0.5 (the mu1 weight is the measure to the power 0.5), without and with -ebackb
The tracer alone: d0/tub/off_ref. PASS overshoot of at most 2 SD counts as right (as tubeness_cmp.py); long and dim gaps apart.
Writes d0/trig/ebackb_changed.csv (the probes whose outcome changed, per measure)."""
import os, sys
import pandas as pd
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from d0lib import grp, KEY, END_LIKE

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__))) + '/'
OKMAP = {'PASS': 'through', 'END': 'end', 'BRIDGE': 'crossed', 'SINGLE': 'complete'}
AMBIG = {'bundle joining', 'kiss curving', 'crossing bending'}
ORDER = ['crossing xy 15-30', 'crossing xy 45-90', 'crossing z', 'crossing 1:2', 'contact ending', 'contact passing',
         'gap empty', 'gap dim', 'long and dim gaps', 'bundle straight', 'kiss straight', 'kiss 3SD', 'bundle joining', 'kiss curving',
         'crossing bending', 'end to end', 'single gentle', 'single tight']
pd.set_option('display.width', 250); pd.set_option('display.max_columns', 40)
ok = lambda o, x: o == OKMAP.get(x, '') or (x == 'PASS' and o == 'overshoot')


def rd(f):
    df = pd.read_csv(ROOT + f, keep_default_na=False, na_values=['NaN'])
    for c in ['p1', 'p2', 'snr']:
        df[c] = df[c].astype(float).round(5)
    df['variant'] = df.variant.astype(str).replace('nan', '')
    for c in ['seed', 'probe']:
        df[c] = df[c].astype(int)
    return df

M = [('ref', 'saliency'), ('tub', 'tubeness'), ('os', 'one-sided')]
if os.path.exists(ROOT + 'd0/trig/ebfull_os_p05/decisions.csv'):
    M.append(('os_p05', 'one-sided mu1^0.5'))      # -onesided -mu1pow 0.5 (FilamentTrigger.MU1_POWER)
a = rd('d0/tub/off_ref/traces.csv')
a = a[(a.spacing == 0) & (a.role != 'PARALLEL')]
m = a[KEY + ['fil', 'role', 'outcome']].rename(columns={'outcome': 'o_off'})
W = ['off']
for k, name in M:
    for v, f in [('', f'd0/trig/res_{k}/decisions.csv'), (' +B', f'd0/trig/ebfull_{k}/decisions.csv')]:
        w = name + v
        t = rd(f)
        m = m.merge(t[KEY + ['outcome', 'trig_why', 'kind']].rename(columns={'outcome': 'o_' + w, 'trig_why': 'why_' + w,
                                                                           'kind': 'k_' + w}), on=KEY)
        W.append(w)
m['grp'] = m.apply(grp, axis=1)
for w in W:
    m['ok_' + w] = [ok(o, x) for o, x in zip(m['o_' + w], m.role)]
print('probes', len(m))
single = m.grp.str.startswith('single'); ld = m.grp.isin(END_LIKE)
mu = m[~single & ~ld]; cl = mu[~mu.grp.isin(AMBIG)]
rows = []
for lab, s in [('multi', mu), ('clear', cl), ('single', m[single]), ('long and dim gaps', m[ld])]:
    rows.append(dict(set=lab, **{w: 100 * s['ok_' + w].mean() for w in W}))
print('\n% right:')
print(pd.DataFrame(rows).set_index('set').round(1).to_string())
tb = m.pivot_table(index='grp', values=['ok_' + w for w in W], aggfunc='mean').mul(100).round(0)
tb.columns = [c[3:] for c in tb.columns]
print('\nby situation, % right:')
print(tb[W].reindex([x for x in ORDER if x in tb.index]).to_string())
ch = []
for k, name in M:
    w, r = name + ' +B', name
    c = m['ok_' + w] != m['ok_' + r]
    g = m[c].assign(better=lambda d: d['ok_' + w], worse=lambda d: ~d['ok_' + w])
    t = g.groupby('grp')[['better', 'worse']].sum()
    print(f'\n{name}: +B against the preset: better {int(t.better.sum())}, worse {int(t.worse.sum())}; by SNR (better/worse):',
          {s: (int(v.better.sum()), int(v.worse.sum())) for s, v in g.groupby('snr')})
    print(t[(t.better > 0) | (t.worse > 0)].reindex([x for x in ORDER if x in t.index]).dropna().astype(int).T.to_string())
    ch.append(g[KEY + ['fil', 'role', 'grp', 'better']].assign(measure=name, o_preset=g['o_' + r], o_B=g['o_' + w],
                                                                why=g['why_' + r], k_preset=g['k_' + r], k_B=g['k_' + w]))
    n_b = int((m['why_' + r] == 'B').sum())
    print(f'  first decisions triggered by B alone: {n_b} of {len(m)}')
pd.concat(ch).to_csv(os.path.dirname(os.path.abspath(__file__)) + '/trig/ebackb_changed.csv', index=False)
