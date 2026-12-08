"""D0: the trigger and the junction tube with the saliency (ref), tubeness (tub, Sato alpha 0.5) and one-sided tubeness (os, no
suppression for l1 <= 0) as the line measure of the one-click tracer. Runs (per click, SNR 0, 3, 6; d0/trig):
  sig_<m>: TriggerTimingBench -family crossing,contact,bundle,kiss -snr 0,3,6 -perclick [-tubeness|-onesided]
           (the tracer alone with the trigger observing; mu1, A, B at every trace point, relative to the event)
  res_<m>: ResolverBench -snr 0,3,6 -perclick -preset -tube [-tubeness|-onesided]
           (the first decision's tube against the junction, the expected arms (known filaments crossing the shell) and those found)
Trigger rule (FilamentTrigger): mu1 < 0.94, A > 0.20 or B > 1.25, from 3 SDs of trace on. "In time": while the trace is on its own
filament (within 1.5 SDs)."""
import os, sys
import numpy as np, pandas as pd
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from d0lib import grp, KEY

D = os.path.dirname(os.path.abspath(__file__)) + '/trig/'
M = ['ref', 'tub', 'os']
NAME = {'ref': 'saliency', 'tub': 'tubeness', 'os': 'one-sided'}
GRPS = ['crossing xy 15-30', 'crossing xy 45-90', 'crossing z', 'crossing 1:2', 'contact ending', 'contact passing', 'bundle straight',
        'bundle joining', 'kiss straight', 'kiss curving', 'kiss 3SD', 'crossing bending']
pd.set_option('display.width', 250); pd.set_option('display.max_columns', 40); pd.set_option('display.max_rows', 200)
TK = KEY + ['fil', 'role']


def rd(f):
    df = pd.read_csv(f, keep_default_na=False, na_values=['NaN'])
    for c in ['p1', 'p2', 'snr']:
        df[c] = df[c].astype(float).round(5)
    df['variant'] = df.variant.astype(str).replace('nan', '')
    return df


# ---------------------------------------------------------------- trigger
S = {m: rd(D + f'sig_{m}/signals.csv') for m in M if os.path.exists(D + f'sig_{m}/signals.csv')}
if S:
    print('TRIGGER (the tracer alone, trigger observing)')
    first = []
    for m, s in S.items():
        s = s[s.arc_sd >= 3]
        s = s.assign(on=s.nd_own <= 1.5, c_mu1=s.mu1 < 0.94, c_A=s.A > 0.20, c_B=s.B > 1.25)
        for keys, t in s.groupby(TK, sort=False):
            row = dict(zip(TK, keys)); row['m'] = m
            on = t[t.on.cummin().astype(bool)]          # the points before the trace first leaves its own filament
            for sig in ['mu1', 'A', 'B']:
                hit = on[on['c_' + sig]]
                row['first_' + sig] = hit.rel_sd.iloc[0] if len(hit) else np.nan
            row['first_any'] = np.nanmin([row['first_mu1'], row['first_A'], row['first_B']]) if any(
                not np.isnan(row['first_' + x]) for x in ['mu1', 'A', 'B']) else np.nan
            near = t[(t.rel_sd >= -3) & (t.rel_sd <= 3)]
            row['mu1_min'] = near.mu1.min() if len(near) else np.nan
            row['mu1_ev'] = t.mu1.iloc[int(np.argmin(np.abs(t.rel_sd.values)))] if len(t) else np.nan
            first.append(row)
    F = pd.DataFrame(first)
    F['grp'] = F.apply(grp, axis=1)
    F = F[F.grp.isin(GRPS)]
    F.to_csv(D + 'trigger_first.csv', index=False)
    print('\nshare of traces where the signal crosses its threshold in time (%), and its median position relative to the event (SDs):')
    rows = []
    for (g, m), t in F.groupby(['grp', 'm']):
        r = {'grp': g, 'm': NAME[m], 'n': len(t)}
        for sig in ['mu1', 'A', 'B', 'any']:
            r[sig + ' %'] = 100 * t['first_' + sig].notna().mean()
            r[sig + ' at'] = t['first_' + sig].median()
        r['first is mu1 %'] = 100 * ((t.first_mu1 == t.first_any) & t.first_mu1.notna()).mean()
        r['mu1 min'] = t.mu1_min.median()
        r['mu1 at ev'] = t.mu1_ev.median()
        rows.append(r)
    T = pd.DataFrame(rows)
    T['grp'] = pd.Categorical(T.grp, GRPS, ordered=True)
    T['m'] = pd.Categorical(T.m, [NAME[m] for m in M], ordered=True)
    print(T.sort_values(['grp', 'm']).set_index(['grp', 'm']).round(2).to_string())

    # mu1 profile around the event, kissing and bundle straight
    print('\nmedian mu1 by position relative to the event (SDs), straight kissing pairs and straight bundles:')
    for g in ['kiss straight', 'bundle straight', 'contact passing', 'crossing xy 45-90']:
        rows = {}
        for m, s in S.items():
            s = s.assign(grp=s.apply(grp, axis=1))
            s = s[(s.grp == g) & (s.nd_own <= 1.5)]
            b = (s.rel_sd / 1.0).round().clip(-10, 6)
            rows[NAME[m]] = s.groupby(b).mu1.median()
        print(' ', g); print(pd.DataFrame(rows).T.round(3).to_string())

# ---------------------------------------------------------------- tube and arms
T = {m: rd(D + f'res_{m}/tube.csv') for m in M if os.path.exists(D + f'res_{m}/tube.csv')}
if T:
    print('\n\nTUBE (first decision; positions along the own filament relative to the event, SDs; + = beyond it)')
    A = pd.concat([t.assign(m=NAME[m]) for m, t in T.items()])
    A['grp'] = A.apply(grp, axis=1)
    A = A[A.grp.isin(GRPS)]
    A['own_hit'] = np.where(A.n_exp_own > 0, A.n_hit_own / A.n_exp_own.where(A.n_exp_own > 0), np.nan)
    A['other_hit'] = np.where(A.n_exp_other > 0, A.n_hit_other / A.n_exp_other.where(A.n_exp_other > 0), np.nan)
    agg = A.groupby(['grp', 'm'], observed=True).agg(n=('probe', 'size'), entry=('p0_rel_sd', 'median'), sep=('pS_rel_sd', 'median'),
                                                     sep_off=('pS_off_sd', 'median'), ev_axis=('ev_axis_sd', 'median'),
                                                     stretch=('stretch_sd', 'median'), arms=('n_arms', 'mean'),
                                                     exp_own=('n_exp_own', 'mean'), exp_other=('n_exp_other', 'mean'),
                                                     own_found=('own_hit', 'mean'), other_found=('other_hit', 'mean'),
                                                     spurious=('n_unmatched', 'mean'))
    agg = agg.reset_index()
    agg['grp'] = pd.Categorical(agg.grp, GRPS, ordered=True)
    agg['m'] = pd.Categorical(agg.m, [NAME[m] for m in M], ordered=True)
    agg['own_found'] *= 100; agg['other_found'] *= 100
    print(agg.sort_values(['grp', 'm']).set_index(['grp', 'm']).round(2).to_string())

    Sh = pd.concat([rd(D + f'res_{m}/shell.csv').assign(m=NAME[m]) for m in T])
    Sh['grp'] = Sh.apply(grp, axis=1)
    Sh = Sh[Sh.grp.isin(GRPS) & (Sh.near_trace == 0) & (Sh.inside_image == 1) & Sh.cat.isin(['own', 'other'])]
    for c in ['arm', 'arm_sal_rel', 'arm_angle_deg', 'angle_deg']:
        Sh[c] = pd.to_numeric(Sh[c], errors='coerce')
    Sh['found'] = Sh.arm >= 0
    Sh['steep'] = Sh.angle_deg > 45
    print('\nexpected arms (shell crossings away from the trace before the entry, inside the image): found %, by the angle between the '
          'filament and the outward normal')
    print(Sh.pivot_table(index=['cat', 'steep'], columns='m', values='found', aggfunc=['mean', 'size']).round(3).to_string())
    print('\nmissed arms (not steep) by group, count:')
    ms = Sh[~Sh.found & ~Sh.steep]
    print(ms.pivot_table(index=['grp', 'cat'], columns='m', values='probe', aggfunc='size').fillna(0).astype(int).to_string())
    print('\nfound arms: saliency relative to the trace reference (median) and angle arm/filament (median, deg):')
    print(Sh[Sh.found].groupby(['cat', 'm']).agg(sal=('arm_sal_rel', 'median'), ang=('arm_angle_deg', 'median'), n=('probe', 'size'))
          .round(2).to_string())
