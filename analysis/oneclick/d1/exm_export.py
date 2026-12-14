"""Writes one-click replays (OneClickReplay JSON, trace 1) as BigTrace LineTrace ROIs in a BigTrace ROI CSV (voxel coordinates, both
directions joined: direction 2 reversed, then direction 1), to load over the image in BigTrace (2026-12-14).
Usage: exm_export.py out.csv name=run_dir ..."""
import json, sys
import numpy as np
OUT = sys.argv[1]; RUNS = [a.split('=', 1) for a in sys.argv[2:]]
def trace(run):
    j = json.load(open(run + '/trace001.json'))
    vox = np.array(j['vox'], float)
    d1, d2 = [np.array(d['p'], float) / vox for d in j['dirs'][:2]]
    if len(d1) and len(d2) and np.allclose(d1[0], d2[0]):
        d2 = d2[1:]
    return np.vstack([d2[::-1], d1]) if len(d2) else d1, vox
cols = [((37, 125, 224), 'blue'), ((244, 114, 48), 'orange'), ((60, 179, 113), 'green'), ((189, 189, 189), 'grey')]
rois = [(n,) + trace(r) for n, r in RUNS]
vox = rois[0][2]
w = ['BigTrace_groups,version,1.0.0', 'GroupsNumber,1', 'BT_Group,1', 'Name,*undefined*', 'PointSize,2', 'PointColor,51,255,51,255',
     'LineThickness,15', 'LineColor,0,0,255,255', 'RenderType,2', 'End of BigTrace Groups', 'BigTrace_ROIs,version,1.0.0', 'ImageUnits,micron',
     f'ImageVoxelWidth,{vox[0]:g}', f'ImageVoxelHeight,{vox[1]:g}', f'ImageVoxelDepth,{vox[2]:g}', 'TimeUnits,sec', 'FrameInterval,0',
     'Intensity Interpolation,1', 'ROI Shape Interpolation,2', 'Rotation min frame type,0', 'Smooth window,5', f'ROIsNumber,{len(rois)}']
f = lambda q: f'{q[0]:.3f},{q[1]:.3f},{q[2]:.3f},'
for k, (name, P, _) in enumerate(rois):
    c = cols[k % len(cols)][0]
    iv = list(range(0, len(P) - 1, 10)) + [len(P) - 1]
    w += [f'BT_Roi,{k + 1}', 'Type,LineTrace', f'Name,{name}', 'GroupInd,0', 'TimePoint,0', 'PointSize,2', 'PointColor,51,255,51,255',
          'LineThickness,7.2', f'LineColor,{c[0]},{c[1]},{c[2]},255', 'RenderType,2', f'Vertices,{len(iv)}'] + [f(P[i]) for i in iv]
    w.append(f'SegmentsNumber,{len(iv) - 1}')
    for s in range(len(iv) - 1):
        seg = P[iv[s]:iv[s + 1] + 1]
        w.append(f'Segment,{s + 1},Points,{len(seg)}'); w += [f(q) for q in seg]
w.append('End of BigTrace ROIs')
open(OUT, 'w').write('\n'.join(w) + '\n')
print(OUT, [(n, len(P)) for n, P, _ in rois])
