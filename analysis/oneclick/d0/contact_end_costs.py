"""Contact ending losses with heading only: the entry heading against filament 2 (own) and the pair costs of the first decision."""
import json, numpy as np
ang = lambda a, b: np.degrees(np.arccos(np.clip(np.dot(a, b) / np.linalg.norm(a) / np.linalg.norm(b), -1, 1)))
def pc(a, b):  # pair cost: a, b = (p, d) arms pointing outward
    u = np.array(b[:3]) - np.array(a[:3])
    return (ang(-np.array(a[3:]), u) + ang(np.array(b[3:]), u)) / 2
for n in 'abcdef':
    for v in ['off', 'h']:
        d = json.load(open(f'd0/ebz/hce/{v}/{n}.json'))
        f2 = np.array(d['fils'][1]['p']); own = f2[-1] - f2[-200]
        dc = d['res']['dec'][0] if 'dec' in d['res'] else d['res']['decisions'][0]
        p0, t0 = np.array(dc['p0']), np.array(dc['t0'])
        vx = np.array(d['vox'])
        E = list(p0) + list(-t0)
        arms = dc['arms']
        # distance of entry from fil 1 (y = 50) and to own end
        s = f"{n} {d['dataset']} {v:3s} kind={dc['kind']} margin={dc['margin']:.1f} stepper={dc['stepper']} choice={dc['choice']} " \
            f"| t0 vs own {ang(t0, own):5.1f}, toward fil1 {np.degrees(np.arcsin(t0[1]/np.linalg.norm(t0))):5.1f} | end-p0 {np.linalg.norm(f2[-1]-p0)/2:.1f} SD, y {p0[1]:.1f}"
        print(s)
        for i, a in enumerate(arms):
            print(f"      arm{i} p=({a[0]:.1f},{a[1]:.1f},{a[2]:.1f}) d=({a[3]:.2f},{a[4]:.2f},{a[5]:.2f})  E-pair {pc(E, a):5.1f}  " +
                  '  '.join(f"a{j}-pair {pc(a, b):5.1f}" for j, b in enumerate(arms) if j > i))
