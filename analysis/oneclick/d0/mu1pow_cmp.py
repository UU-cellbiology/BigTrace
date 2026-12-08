"""D0: the weight of mu1 (FilamentTrigger.MU1_POWER) with one-sided tubeness as the line measure: the measure to the power 1, 0.75,
0.5 against the saliency. Runs (per click, SNR 0, 3, 6; d0/trig): TriggerTimingBench -family crossing,contact,bundle,kiss,single
-snr 0,3,6 -perclick [-onesided -mu1pow p] -out d0/trig/pw_ref | pw_os<p>.
Per group: how often mu1 crosses 0.94 in time (from 3 SDs of trace on, before the trace first leaves its own filament), where
(SDs from the event, median), how often it is the first of mu1, A (> 0.20), B (> 1.25), the lowest mu1 within 3 SDs of the
event (median). Single curves: the share of traces where mu1 fires at all (false alarms) and where A or B do."""
import os, sys
import numpy as np, pandas as pd
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from d0lib import grp, KEY

D = os.path.dirname(os.path.abspath(__file__)) + '/trig/'
RUNS = [('saliency', 'pw_ref'), ('one-sided p1', 'pw_os1'), ('one-sided p0.75', 'pw_os0.75'), ('one-sided p0.5', 'pw_os0.5')]
GRPS = ['crossing xy 15-30', 'crossing xy 45-90', 'crossing z', 'crossing 1:2', 'contact ending', 'contact passing', 'bundle straight',
        'bundle joining', 'kiss straight', 'kiss curving', 'kiss 3SD', 'crossing bending', 'single gentle', 'single tight']
TK = KEY + ['fil', 'role']
pd.set_option('display.width', 250); pd.set_option('display.max_columns', 40); pd.set_option('display.max_rows', 300)


def firsts(s):
    s = s[s.arc_sd >= 3]
    s = s.assign(on=s.nd_own <= 1.5, c_mu1=s.mu1 < 0.94, c_A=s.A > 0.20, c_B=s.B > 1.25)
    out = []
    for keys, t in s.groupby(TK, sort=False):
        row = dict(zip(TK, keys))
        on = t[t.on.cummin().astype(bool)]
        for sig in ['mu1', 'A', 'B']:
            hit = on[on['c_' + sig]]
            row['first_' + sig] = hit.rel_sd.iloc[0] if len(hit) else np.nan
            row['arc_' + sig] = hit.arc_sd.iloc[0] if len(hit) else np.nan
        f = [row['arc_' + x] for x in ['mu1', 'A', 'B']]
        row['mu1_first'] = not np.isnan(f[0]) and f[0] <= np.nanmin(f)
        near = t[(t.rel_sd >= -3) & (t.rel_sd <= 3)]
        row['mu1_min'] = near.mu1.min() if len(near) else np.nan
        out.append(row)
    F = pd.DataFrame(out)
    F['grp'] = F.apply(grp, axis=1)
    return F


rows = []
for name, d in RUNS:
    f = D + d + '/signals.csv'
    if not os.path.exists(f):
        continue
    F = firsts(pd.read_csv(f, keep_default_na=False, na_values=['NaN']))
    for g, t in F.groupby('grp'):
        rows.append({'grp': g, 'run': name, 'n': len(t), 'mu1 %': 100 * t.first_mu1.notna().mean(), 'mu1 at': t.first_mu1.median(),
                     'mu1 first %': 100 * t.mu1_first.mean(), 'mu1 min': t.mu1_min.median(),
                     'A or B %': 100 * (t.first_A.notna() | t.first_B.notna()).mean()})
T = pd.DataFrame(rows)
T = T[T.grp.isin(GRPS)]
T['grp'] = pd.Categorical(T.grp, GRPS, ordered=True)
T['run'] = pd.Categorical(T.run, [r for r, _ in RUNS], ordered=True)
print('mu1 in time (%), where (SDs from the event), first signal (%), lowest mu1 near the event; single curves: any firing = false alarm')
print(T.sort_values(['grp', 'run']).set_index(['grp', 'run']).round(2).to_string())
