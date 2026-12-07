"""D0: connectivity through the junction tube (FilamentResolver.bConnect). Two of the entry and the arms may be paired only when the
image joins them inside the tube (10 SDs) without an empty voxel (saliency at most CONNECT_FRAC times the trace's reference; 0: exactly
zero); the entry joins its arm along the cheapest path through the tube (Dijkstra on saliency) instead of the Hermite curve; no bridge,
the entry left alone stops. Per click (ResolverBench -rtube 10 -arms -joins -snr 0,3,6 -perclick -connect f -out d0/connect<f>).
Against the tracer as it is (r1/perclick) and the resolver without connectivity (d0/perclick10).
First: the refactored code with the option off (d0/refactor_off) against d0/perclick10, every column but the run times.
Usage: connect.py [folder ...] (default connect0)"""
import os as _os, sys
ROOT = _os.path.dirname(_os.path.dirname(_os.path.abspath(__file__))) + '/'
sys.path.insert(0, ROOT + 'r4')
import numpy as np, pandas as pd
from d0lib import grp, KEY, END_LIKE

OKMAP = {'PASS': 'through', 'END': 'end', 'BRIDGE': 'crossed', 'SINGLE': 'complete'}
AMBIG = {'bundle joining', 'kiss curving', 'crossing bending'}
ORDER = ['crossing xy 15-30', 'crossing xy 45-90', 'crossing z', 'crossing 1:2', 'contact ending', 'contact passing',
         'gap empty', 'gap dim', 'gap empty >= 5 SD', 'gap dim 0.1x >= 5 SD', 'bundle straight', 'kiss straight', 'kiss 3SD', 'bundle joining', 'kiss curving',
         'crossing bending', 'end to end', 'single gentle', 'single tight']
TIME = {'ms', 'dec_ms', 'dec_ms_sum'}
FS = sys.argv[1:] or ['connect0']
pd.set_option('display.width', 250)

# ---- the refactor: identical with the option off
if _os.path.exists(ROOT + 'd0/refactor_off/decisions.csv'):
    print('refactored code, option off, against d0/perclick10 (text of every column but the run times):')
    for f in ['decisions.csv', 'joins.csv', 'arms.csv']:
        a = pd.read_csv(ROOT + 'd0/perclick10/' + f, dtype=str, keep_default_na=False)
        b = pd.read_csv(ROOT + 'd0/refactor_off/' + f, dtype=str, keep_default_na=False)
        cols = [c for c in a.columns if c not in TIME]
        same = len(a) == len(b) and (a[cols].values == b[cols].values).all()
        print(f'  {f}: rows {len(a)} / {len(b)}, identical: {same}')

def norm(df):
    for c in ['p1', 'p2', 'snr']:
        df[c] = df[c].astype(float).round(5)
    df['variant'] = df.variant.astype(str).replace('nan', '')
    for c in ['seed', 'probe']:
        df[c] = df[c].astype(int)
    return df

def rd(f):
    return norm(pd.read_csv(ROOT + f, keep_default_na=False, na_values=['NaN']))

b = rd('r1/perclick/traces.csv')
b = b[(b.spacing == 0) & (b.role != 'PARALLEL')][KEY + ['fil', 'role', 'outcome']].rename(columns={'outcome': 'out_base'})
W = ['res'] + FS
m = b.copy()
for w, f in zip(W, ['perclick10'] + FS):
    t = rd(f'd0/{f}/decisions.csv')
    for c in ['dec_ms', 'dec_ms_sum', 'n_arms', 'n_dec', 'ms', 'n_comp']:
        if c in t:
            t[c] = pd.to_numeric(t[c], errors='coerce')
    cs = ['outcome', 'kind', 'n_dec', 'n_arms', 'dec_ms', 'dec_ms_sum', 'ms', 'final_cat', 'arm_cats', 'stop'] + \
         [c for c in ['conn_cats', 'n_comp'] if c in t]
    m = m.merge(t[KEY + cs].rename(columns=lambda c: c if c in KEY else f'{c}_{w}'), on=KEY)
m['grp'] = m.apply(grp, axis=1)
# a PASS trace that overshoots the far end by at most 2 SDs counts as through (MultiFilamentBench "overshoot", 2026-12-07)
ok = lambda o, x: o == OKMAP[x] or (x == 'PASS' and o == 'overshoot')
m['ok_base'] = [ok(o, x) for o, x in zip(m.out_base, m.role)]
for w in W:
    m['ok_' + w] = [ok(o, x) for o, x in zip(m['outcome_' + w], m.role)]
print('\nprobes per SNR:', m.groupby('snr').size().to_dict())

rows = []
for snr, q in m.groupby('snr'):
    mu = q[~q.grp.str.startswith('single') & ~q.grp.isin(END_LIKE)]; cl = mu[~mu.grp.isin(AMBIG)]
    si = q[q.grp.str.startswith('single')]; lg = q[q.grp.isin(END_LIKE)]
    r_ = {'SNR': snr}
    for lab, s in [('multi', mu), ('clear', cl), ('single', si), ('end-like gaps', lg)]:
        for w in ['base'] + W:
            r_[f'{lab} {w}'] = 100 * s['ok_' + w].mean()
    rows.append(r_)
print('\nwhole traces (% correct; base = tracer as it is, res = resolver 10 SD; clear = without the three ambiguous situations; '
      'multi and clear without the end-like gaps (empty or 0.1x, 5 SD or more), reported apart):')
print(pd.DataFrame(rows).set_index('SNR').T.round(1).to_string())

tb = m.pivot_table(index='grp', columns='snr', values=['ok_' + w for w in ['base'] + W], aggfunc='mean')
tb = (tb * 100).round(0)
tb.columns = [f"{v[3:]}|{int(s)}" for v, s in tb.columns]
tb = tb[[f'{w}|{s}' for w in ['base'] + W for s in [0, 3, 6]]]
print('\nby situation (% correct), SNR 0 / 3 / 6:')
print(tb.reindex([x for x in ORDER if x in tb.index]).to_string())

for w in FS:
    ch = m[m['ok_res'] != m['ok_' + w]]
    print(f'\n{w} against the resolver: {len(ch)} outcomes differ; better {(ch["ok_" + w] & ~ch.ok_res).sum()}, '
          f'worse {(~ch["ok_" + w] & ch.ok_res).sum()}')
    print(pd.crosstab([ch.grp], [ch.snr, ch['ok_' + w].map({True: 'better', False: 'worse'})]).reindex(
        [x for x in ORDER if x in set(ch.grp)]).to_string())
    print(f'\n{w}: first decision, kind (rows: resolver, columns: {w}), probes with a decision in both:')
    q = m[m.kind_res.astype(str).ne('') & m['kind_' + w].astype(str).ne('')]
    print(pd.crosstab(q.kind_res, q['kind_' + w], margins=True).to_string())
    q = m[m['n_comp_' + w].notna()]
    print(f'\n{w}: first decision, components among the entry and the arms, by situation (mean); own arm found and connected to the entry'
          ' (share of PASS/BRIDGE probes whose first decision has the own arm):')
    pb = q[q.role.isin(['PASS', 'BRIDGE'])].copy()
    pb['own'] = pb['arm_cats_' + w].astype(str).str.split().apply(lambda x: 'own' in x)
    pb['own_conn'] = pb['conn_cats_' + w].astype(str).str.split().apply(lambda x: 'own' in x)
    pb['other_conn'] = pb['conn_cats_' + w].astype(str).str.split().apply(lambda x: 'other' in x)
    t2 = pd.DataFrame({'comps': q.groupby('grp')['n_comp_' + w].mean().round(2),
                       'own found': pb.groupby('grp').own.mean().round(2),
                       'own conn | found': pb[pb.own].groupby('grp').own_conn.mean().round(2),
                       'other conn': pb.groupby('grp').other_conn.mean().round(2)})
    print(t2.reindex([x for x in ORDER if x in t2.index]).to_string())

# joins: the dark stretch along the join (Hermite curve against the path)
print('\njoins (ARM, BRIDGE, any decision): target right (own), longest dark stretch along the join (SDs, median / 90 %), by kind')
for w, f in zip(W, ['perclick10'] + FS):
    j = rd(f'd0/{f}/joins.csv')
    j['join_dark_sd'] = pd.to_numeric(j.join_dark_sd, errors='coerce')
    j['right'] = j.target_cat == 'own'
    g = j.groupby(['kind', 'right']).join_dark_sd
    print(f'  {w}: {len(j)} joins, right {j.right.mean():.1%}')
    print(pd.DataFrame({'n': g.size(), 'dark median': g.median().round(1), 'dark 90%': g.quantile(.9).round(1),
                        'dark > 3 SD': g.apply(lambda s: (s > 3).mean()).round(2)}).to_string())

print('\ndecision time (ms): first decision median / 90 %; all decisions per trace median / 90 %')
for w in W:
    q = m[m['dec_ms_' + w].notna()]
    print(f'  {w:>10}: first {q["dec_ms_" + w].median():.0f} / {q["dec_ms_" + w].quantile(.9):.0f};  per trace '
          f'{q["dec_ms_sum_" + w].median():.0f} / {q["dec_ms_sum_" + w].quantile(.9):.0f};  decisions per probe {q["n_dec_" + w].mean():.2f}')
