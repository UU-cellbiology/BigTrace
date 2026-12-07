"""D0: contact ending with the heading from 2.5 SDs back: the probes that change against R 7.5 + L 8 (d0/sepext8_r7.5,
d0/ebackhead_r7.5_l8, d0/eback_r7.5_l8), and right of n by angle and gap. Run from analysis/oneclick; writes d0/ebz/hce/changed.csv."""
import sys; sys.path.insert(0, __import__('os').path.dirname(__import__('os').path.abspath(__file__)))
import pandas as pd
from d0lib import grp, KEY
pd.set_option('display.width', 250); pd.set_option('display.max_columns', 40)
OKMAP = {'PASS': 'through', 'END': 'end', 'BRIDGE': 'crossed', 'SINGLE': 'complete'}
def rd(f):
    df = pd.read_csv(f, keep_default_na=False, na_values=['NaN'])
    for c in ['p1', 'p2', 'snr']: df[c] = df[c].astype(float).round(5)
    df['variant'] = df.variant.astype(str).replace('nan', '')
    return df
C = ['outcome', 'kind', 'arm_cats', 'stepper_cat', 'final_cat', 'margin', 'trig_why', 'trig_arc_sd', 'follow_sd', 'sep_ext_sd', 'n_dec']
a = rd('d0/sepext8_r7.5/decisions.csv'); h = rd('d0/ebackhead_r7.5_l8/decisions.csv'); e = rd('d0/eback_r7.5_l8/decisions.csv')
m = a[KEY + ['fil', 'role'] + C].merge(h[KEY + C], on=KEY, suffixes=('', '_h')).merge(e[KEY + C], on=KEY, suffixes=('', '_e'))
m['grp'] = m.apply(grp, axis=1)
ok = lambda o, r: (o == r.map(OKMAP)) | ((r == 'PASS') & (o == 'overshoot'))
m['ok'] = ok(m.outcome, m.role); m['ok_h'] = ok(m.outcome_h, m.role); m['ok_e'] = ok(m.outcome_e, m.role)
ce = m[m.grp == 'contact ending'].copy()
for c in ['margin', 'margin_h']: ce[c] = pd.to_numeric(ce[c], errors='coerce')
print(ce.groupby(['role'])[['ok', 'ok_h', 'ok_e']].sum(), len(ce))
d = ce[ce.ok != ce.ok_h]
d.to_csv('d0/ebz/hce/changed.csv', index=False)
for _, r in d.iterrows():
    print(f"\n{r.config} {r.p1} {r.p2} {r.variant} {r.dataset} snr{r.snr} s{r.seed} probe{r.probe} fil{r.fil} {r.role}  ok {r.ok} -> H {r.ok_h} (E {r.ok_e})")
    for s in ['', '_h', '_e']:
        print('   ', s or 'off', ' | '.join(f"{c}={r[c + s]}" for c in C))

print('\ncontact ending, right of n, by angle (p1) and gap (p2, SDs); off / heading only / full entry-back:')
t = ce.groupby(['config', 'p1', 'p2']).agg(n=('ok', 'size'), off=('ok', 'sum'), H=('ok_h', 'sum'), E=('ok_e', 'sum'),
                                          margin_off=('margin', 'median'), margin_H=('margin_h', 'median'))
print(t.to_string())
