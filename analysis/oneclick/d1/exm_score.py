"""Scores OneClickReplay JSONs of one trace against the semi-auto ROI of a BigTrace ROI CSV: share of the trace within 1.5 SDs of the
reference, length off it, share of the reference covered, and the decisions. Usage: exm_score.py roi.csv vox sdxy run_dir..."""
import json, sys, numpy as np
csv, VOX, SDV = sys.argv[1], float(sys.argv[2]), float(sys.argv[3])
L = open(csv).read().split('\n')
i = next(n for n, l in enumerate(L) if l.startswith('Name,semi-auto')); k = i
while not L[k].startswith('SegmentsNumber'): k += 1
ref = np.array([[float(v) for v in l.strip(',').split(',')] for l in L[k+1:] if l and not l.startswith(('Segment', 'End'))])
def dmin(a, b):
    out = np.empty(len(a))
    for s in range(0, len(a), 500):
        out[s:s+500] = np.min(np.linalg.norm(a[s:s+500, None, :] - b[None], axis=2), axis=1)
    return out
for run in sys.argv[4:]:
    j = json.load(open(run + '/trace001.json'))
    P = [np.array(d['p']) / VOX for d in j['dirs']]
    allp = np.vstack(P)
    d = dmin(allp, ref)
    seg = np.r_[0, np.linalg.norm(np.diff(allp, axis=0), axis=1)]
    on = d <= 1.5 * SDV
    cov = dmin(ref, allp) <= 1.5 * SDV
    off_len = sum(np.linalg.norm(np.diff(p, axis=0), axis=1)[(dmin(p, ref)[1:] > 1.5 * SDV)].sum() for p in P) / SDV
    tot_len = sum(np.linalg.norm(np.diff(p, axis=0), axis=1).sum() for p in P) / SDV
    print(f"== {run.split('/')[-1]}: trace {tot_len:.0f} SDs, on the reference {on.mean()*100:.0f}% of points, off it {off_len:.1f} SDs; "
          f"reference covered {cov.mean()*100:.0f}% (x {ref[cov][:,0].min():.0f}-{ref[cov][:,0].max():.0f}); "
          f"stops {[dd['stop'] for dd in j['dirs']]}, decision time {sum(dc['ms'] for dd in j['dirs'] for dc in dd['dec'])/1000:.1f} s")
    for kk, dd in enumerate(j['dirs']):
        for n, dc in enumerate(dd['dec']):
            st = np.array(dc['stretch']) / VOX
            sl = np.linalg.norm(np.diff(st, axis=0), axis=1).sum() / SDV if len(st) > 1 else 0
            p0 = np.array(dc['p0']) / VOX
            arms = np.array(dc['arms']) / VOX if dc['arms'] else np.zeros((0, 3))
            ch = dc['choice']
            armtxt = ', '.join(f"{'*' if a == dc['arm'] else ''}({r[0]:.0f},{r[1]:.0f},{r[2]:.0f}){'R' if dmin(r[None, :3], ref)[0] <= 1.5 * SDV else ''}" for a, r in enumerate(arms))
            print(f"   {kk+1}.{n+1} {dc['kind']:6s} {dc['why']:6s} entry ({p0[0]:.0f},{p0[1]:.0f},{p0[2]:.0f}) stretch {sl:5.1f} SD salRef {dc.get('salRef', float('nan')):5.2f} "
                  f"arms [{armtxt}] {dc['ms']:.0f} ms")
