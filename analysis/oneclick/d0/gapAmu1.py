"""D0: how far after A does mu1 fire? Before the first junction the trace is the same with all three detectors and with mu1 alone
(the trigger only observes until it fires), so for probes whose first decision (all three) was fired by A without mu1, the arc of the
first mu1 decision (mu1 alone) minus the arc of the A decision is the distance along the same path from A firing to mu1 firing
(or to the first stall). Uses d0/arms, d0/snr6 (all three) and d0/mu1, d0/mu1_snr6 (mu1 alone) via dets.py."""
import runpy, io, contextlib, os
import numpy as np, pandas as pd
pd.set_option('display.width', 220)
here = os.path.dirname(os.path.abspath(__file__))
with contextlib.redirect_stdout(io.StringIO()):
    g = runpy.run_path(os.path.join(here, 'dets.py'))
m = g['m']; ORDER = g['ORDER']
m['ta'] = pd.to_numeric(m.trig_arc_sd_all, errors='coerce')
m['tm'] = pd.to_numeric(m.trig_arc_sd_mu1, errors='coerce')
q = m[m.trig_why_all.isin(['A', 'A+B'])].copy()
q['gap'] = q.tm - q.ta
q['mu1_how'] = np.where(q.trig_why_mu1 == 'stall', 'stall', np.where(q.tm.isna(), 'none', 'mu1'))
print(f'first decisions fired by A without mu1 (all three): {len(q)} of {m.trig_why_all.ne("").sum()} probes with a decision')
print('\nwhat comes first after A on the same path (mu1 alone run):')
print(pd.crosstab(q.grp, q.mu1_how).reindex([x for x in ORDER if x in set(q.grp)]).to_string())
f = q[q.mu1_how == 'mu1']
print('\ndistance from A to mu1 (SDs) where mu1 fires: all situations, quantiles 10/25/50/75/90:',
      f.gap.quantile([.1, .25, .5, .75, .9]).round(1).tolist())
t = f.groupby('grp').gap.describe(percentiles=[.25, .5, .75])[['count', '25%', '50%', '75%']].round(1)
t['within 4 SD'] = f.groupby('grp').gap.apply(lambda s: (s <= 4).mean()).round(2)
t['ok all'] = f.groupby('grp').ok_all.mean().round(2)
t['ok mu1'] = f.groupby('grp').ok_mu1.mean().round(2)
print(t.reindex([x for x in ORDER if x in t.index]).to_string())
print('\nby SNR (median gap, SDs):', f.groupby('snr').gap.median().round(1).to_dict())
f.to_csv('/tmp/claude-1000/-home-eugene-workspace-BigTrace/55b0aca7-2888-46a4-903c-b0ebdec99b8c/scratchpad/gap.csv', index=False)
