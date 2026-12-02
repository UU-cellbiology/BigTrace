"""D0: the tube radius the arms are found on, 5, 7.5 and 10 SDs (ResolverBench -rtube r -arms -snr 0,3,6 -out d0/tube<r>; the
three run in parallel, so their times compare). Whole traces against the tracer as it is (r1/baseline, r1/snr6), the arms of the first
decision (how many, whether the own continuation is among them, merged arms) and the decision time."""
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
RS = sys.argv[1:] or ['5', '7.5', '10']  # radii (folder suffixes d0/tube<r>), e.g. 5 7.5 10 12.5 15 or 10b 12.5 15
pd.set_option('display.width', 230)

def norm(df):
    for c in ['p1', 'p2', 'snr']:
        df[c] = df[c].astype(float).round(5)
    df['variant'] = df.variant.astype(str).replace('nan', '')
    for c in ['seed', 'probe']:
        df[c] = df[c].astype(int)
    return df

def rd(*fs):
    return pd.concat([norm(pd.read_csv(ROOT + f, keep_default_na=False, na_values=['NaN'])) for f in fs])

b = rd('r1/baseline/traces.csv', 'r1/snr6/traces.csv')
b = b[(b.spacing == 0) & (b.role != 'PARALLEL')][KEY + ['fil', 'role', 'outcome']].rename(columns={'outcome': 'out_base'})
m = b.copy()
for r in RS:
    t = rd(f'd0/tube{r}/decisions.csv')
    for c in ['dec_ms', 'dec_ms_sum', 'n_arms', 'n_dec', 'ms']:
        t[c] = pd.to_numeric(t[c], errors='coerce')
    t['own_arm'] = t.arm_cats.astype(str).str.split().apply(lambda x: 'own' in x)
    m = m.merge(t[KEY + ['outcome', 'kind', 'n_dec', 'n_arms', 'dec_ms', 'dec_ms_sum', 'ms', 'own_arm', 'final_cat']]
                .rename(columns=lambda c: c if c in KEY else f'{c}_{r}'), on=KEY)
m['grp'] = m.apply(grp, axis=1)
m['ok_base'] = [o == OKMAP[x] for o, x in zip(m.out_base, m.role)]
for r in RS:
    m['ok_' + r] = [o == OKMAP[x] for o, x in zip(m['outcome_' + r], m.role)]
print('probes per SNR:', m.groupby('snr').size().to_dict())

rows = []
for snr, q in m.groupby('snr'):
    mu = q[~q.grp.str.startswith('single')]; cl = mu[~mu.grp.isin(AMBIG)]; si = q[q.grp.str.startswith('single')]
    r_ = {'SNR': snr, 'multi as it is': 100 * mu.ok_base.mean(), 'clear as it is': 100 * cl.ok_base.mean()}
    for r in RS:
        r_['multi ' + r] = 100 * mu['ok_' + r].mean()
    for r in RS:
        r_['clear ' + r] = 100 * cl['ok_' + r].mean()
    for r in RS:
        r_['single ' + r] = 100 * si['ok_' + r].mean()
    rows.append(r_)
print('\nwhole traces (% correct; clear = without the three ambiguous situations), tube radius ' + ' / '.join(RS) + ' SDs:')
print(pd.DataFrame(rows).set_index('SNR').T.round(1).to_string())

tb = m.pivot_table(index='grp', columns='snr', values=['ok_base'] + ['ok_' + r for r in RS], aggfunc='mean')
tb = (tb * 100).round(0)
tb.columns = [f"{v[3:]}|{int(s)}" for v, s in tb.columns]
tb = tb[[f'{w}|{s}' for w in ['base'] + RS for s in [0, 3, 6]]]
print('\nby situation (% correct; base = as it is; then tube ' + ', '.join(RS) + '), SNR 0 / 3 / 6:')
print(tb.reindex([x for x in ORDER if x in tb.index]).to_string())

for r in RS[1:]:
    ch = m[m['ok_' + RS[0]] != m['ok_' + r]]
    print(f'\ntube {r} against {RS[0]}: {len(ch)} outcomes differ; better {(ch["ok_" + r] & ~ch["ok_" + RS[0]]).sum()}, worse {(~ch["ok_" + r] & ch["ok_" + RS[0]]).sum()}')
    print(pd.crosstab(ch.grp, ch['ok_' + r].map({True: 'better', False: 'worse'})).to_string())

print('\nfirst decision: arms found (mean) and the own continuation among them (share of PASS/BRIDGE probes with a decision):')
pb = m[m.role.isin(['PASS', 'BRIDGE']) & m['n_arms_' + RS[0]].notna()]
t2 = pd.DataFrame({**{f'arms {r}': pb.groupby('grp')['n_arms_' + r].mean() for r in RS},
                   **{f'own {r}': pb.groupby('grp')['own_arm_' + r].mean() for r in RS}}).round(2)
print(t2.reindex([x for x in ORDER if x in t2.index]).to_string())

print('\ndecision time (ms, all probes with a decision): first decision median / 90th percentile; per trace, all decisions, median / 90th')
for r in RS:
    q = m[m['dec_ms_' + r].notna()]
    print(f'  tube {r:>3}: first {q["dec_ms_" + r].median():.0f} / {q["dec_ms_" + r].quantile(.9):.0f};'
          f'  all decisions per trace {q["dec_ms_sum_" + r].median():.0f} / {q["dec_ms_sum_" + r].quantile(.9):.0f};'
          f'  whole trace {q["ms_" + r].median():.0f} / {q["ms_" + r].quantile(.9):.0f};  decisions per probe {q["n_dec_" + r].mean():.2f}')
for ds in ['A', 'D2']:
    q = m[(m.dataset == ds) & m['dec_ms_' + RS[0]].notna()]
    print(f'  {ds}: first decision median ' + ', '.join(f'{r}: {q["dec_ms_" + r].median():.0f}' for r in RS))

# arms of the first decision by where they lie, per radius
for r in RS:
    a = rd(f'd0/tube{r}/arms.csv')
    a['cls'] = np.select([a.n_fil_near >= 2, (a.n_fil_near == 1) & (a.d_end >= 0) & (a.d_end <= 2), a.n_fil_near == 1],
                         ['merged', 'filament end', 'one filament'], 'nothing')
    print(f'\ntube {r}: arms {len(a)}, by class (share):', a.cls.value_counts(normalize=True).round(3).to_dict())
