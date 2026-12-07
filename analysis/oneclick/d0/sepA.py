"""D0: why the separation point comes so soon after an A trigger in some first decisions (Sato connectivity alpha 0.5 / 0.2,
10 SD tube, per click; d0/sato0.5_c0.2). The separation point is the first point of a quiet run of 2 SDs; if the stepper stops
on the way (followToSeparation), it is the start of the running quiet run, else the stepper's last point.
  specs: prints ResolverExamples probe specs for a sample of first decisions triggered by A with trigger -> separation < 2 SD
         (up to 5 per situation, random_state 1)
  (default): reads d0/sepA/sample/*.json (ResolverExamples -perclick -rtube 10 -connect 0.2 -sato 0.5 -out d0/sepA/sample <specs>;
         JunctionDecision.sepSig, OneClickCore.bJoinDiag) and says for each whether the stepper stopped before the separation point
         was found (no quiet run of 2 SDs: the trace ends less than 2 SDs past the separation point) or a quiet run ended the
         follow (and whether the stepper then stopped inside the junction, never R_TUBE + 3 SDs from the stretch), with the tracer
         as it is's stop. Correction 2026-12-07: the first version counted every stop inside the junction as a stop before the
         separation point (26 of 38); 3 of those had a full quiet run first (23 of 38)."""
import os, sys, json, glob, collections
import numpy as np, pandas as pd

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__))) + '/'
sys.path.insert(0, ROOT + 'r4')
from r4lib import grp, KEY

if sys.argv[1:] == ['specs']:
    m = pd.read_csv(ROOT + 'd0/sato0.5_c0.2/decisions.csv', keep_default_na=False)
    m['variant'] = m.variant.astype(str)
    m = m[m.role != 'PARALLEL'].copy(); m['grp'] = m.apply(grp, axis=1)
    m['follow_sd'] = pd.to_numeric(m.follow_sd, errors='coerce')
    q = m[(m.trig_why == 'A') & (m.follow_sd < 2)]
    print(len(q), 'of', (m.trig_why == 'A').sum(), 'A-triggered first decisions;', q.grp.value_counts().to_dict(), file=sys.stderr)
    s = q.groupby('grp', group_keys=False).apply(lambda x: x.sample(min(len(x), 5), random_state=1))
    for i, (k, r) in enumerate(s.iterrows()):
        print(f"s{i}:{r.dataset}:{r.family}:{r.config}:{float(r.p1):g}:{float(r.p2):g}:{r.variant}:{float(r.snr):g}:{int(r.seed)}:{int(r.probe)}")
    sys.exit()


def quiet(g):
    return not (g[1] < 0.94) and not (g[2] > 0.2) and not (g[3] > 1.25)


rows = []
for f in sorted(glob.glob(ROOT + 'd0/sepA/sample/s*.json'), key=lambda x: int(x.split('/s')[-1][:-5])):
    J = json.load(open(f)); psf = np.array(J['psf'])
    d = J['res']['dec'][0]; S = np.array(d['sepSig']); r = d['sepRow']
    i0 = int(np.where(np.abs(S[:, 0]) < 1e-9)[0][0])
    st = S[i0:r + 1, 4:7]
    far = max([np.sqrt((((st - p) / psf) ** 2).sum(1)).min() for p in S[r + 1:, 4:7]], default=0)
    others = [np.array(F['p']) for k, F in enumerate(J['fils']) if k != J['fil']]
    dO = min([np.sqrt((((O - S[r, 4:7]) / psf) ** 2).sum(1)).min() for O in others], default=np.nan)
    rows.append({'probe': os.path.basename(f)[:-5], 'case': J['case'], 'sep_sd': round(S[r, 0], 2),
                 'ended by': 'stepper stop' if S[-1, 0] - S[r, 0] < 2 else 'quiet run',
                 'stopped inside': far < J['rtube'] + 3, 'sep to other (SD)': round(dO, 1),
                 'as it is: stop': J['base']['stop'], 'as it is': J['base']['outcome']})
t = pd.DataFrame(rows)
pd.set_option('display.width', 200)
print(t.to_string(index=False))
print(t['ended by'].value_counts().to_dict())
