"""D0: the arms of the first decision (ResolverBench -arms -out d0/arms). Which arms lie where filaments merge (within 1.5 SDs of two
or more known filaments), at a filament end, on one filament, or on nothing; what mu1, brightness and the number of branches
leaving a sphere around the arm point say about that; and whether the decisions that go wrong are the ones with such arms.
Prints the tables and writes d0/arms/arms_fig.png/.pdf."""
import os as _os, sys
ROOT = _os.path.dirname(_os.path.dirname(_os.path.abspath(__file__))) + '/'  # analysis/oneclick/
for s in ['r8', 'r6', 'r5', 'r4']:
    sys.path.insert(0, ROOT + s)
import numpy as np, pandas as pd, matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
import r8
from r8 import prep, evaluate, decide_all
from r4lib import grp, KEY

D = _os.environ.get('ARMS_DIR', ROOT + 'd0/arms/')
OWN, OTHER, GREY = '#257de0', '#f47230', '#bdbdbd'
OKMAP = {'PASS': 'through', 'END': 'end', 'BRIDGE': 'crossed', 'SINGLE': 'complete'}
CLASSES = ['one filament', 'filament end', 'merged', 'nothing']
COL = {'one filament': OWN, 'filament end': GREY, 'merged': OTHER, 'nothing': 'k'}
pd.set_option('display.width', 200)

def norm(df):
    for c in ['p1', 'p2', 'snr']:
        df[c] = df[c].astype(float).round(5)
    df['variant'] = df.variant.astype(str).replace('nan', '')
    for c in ['seed', 'probe']:
        df[c] = df[c].astype(int)
    return df

a = norm(pd.read_csv(D + 'arms.csv', keep_default_na=False, na_values=['NaN']))
t = norm(pd.read_csv(D + 'decisions.csv', keep_default_na=False, na_values=['NaN']))
a['cls'] = np.select([a.n_fil_near >= 2, (a.n_fil_near == 1) & (a.d_end >= 0) & (a.d_end <= 2), a.n_fil_near == 1],
                     ['merged', 'filament end', 'one filament'], 'nothing')

# decision level (the first decision scored as r8.py does) and the whole trace
p, rows = prep('at')
fin = dict(zip([tuple(r) for r in t[KEY].values], t.final_cat.fillna('')))
pk = norm(p[KEY].copy())
seq = iter([fin.get(tuple(r)) or 'keep' for r in pk.values])
r8.decide_all = lambda r, **kw: next(seq)
dl = pd.concat([norm(evaluate(p, rows, snr=s)) for s in [3]])
r8.decide_all = decide_all
t = t.merge(dl[KEY + ['fin']].rename(columns={'fin': 'ok_d'}), on=KEY, how='left')
t['ok_r'] = [o == OKMAP.get(r, '') for o, r in zip(t.outcome, t.role)]
t['grp'] = t.apply(grp, axis=1)

print(f'arms {len(a)} of {a.groupby(KEY).ngroups} first decisions')
for snr in [0, 3]:
    q = a[a.snr == snr]
    print(f'\nSNR {snr}: arms by class (share)')
    print(q.cls.value_counts(normalize=True).reindex(CLASSES).round(3).to_string())

q = a[a.snr == 3]
print('\nSNR 3, per class: median (25th-75th percentile)')
rows_ = []
for c in CLASSES:
    s = q[q.cls == c]
    r_ = {'class': c, 'n': len(s)}
    for f in ['mu1', 'bright', 'sal_rel']:
        r_[f] = f'{s[f].median():.2f} ({s[f].quantile(.25):.2f}-{s[f].quantile(.75):.2f})'
    for f in ['nb2', 'nb3', 'nb4']:
        r_[f + ' >=3'] = f'{(s[f] >= 3).mean():.0%}'
    rows_.append(r_)
print(pd.DataFrame(rows_).to_string(index=False))

print('\nSNR 3, branches at 3 SDs by class (share):')
print(pd.crosstab(q.cls, q.nb3.clip(upper=5), normalize='index').reindex(CLASSES).round(2).to_string())

# simple separations of merged arms from the rest
print('\nSNR 3, merged against the rest (arms on a filament):')
on = q[q.cls != 'nothing']
for name, m in [('mu1 < 0.94', on.mu1 < 0.94), ('brightness > 1.35', on.bright > 1.35), ('branches at 3 SDs >= 3', on.nb3 >= 3),
                ('brightness > 1.35 or branches >= 3', (on.bright > 1.35) | (on.nb3 >= 3))]:
    tp = (m & (on.cls == 'merged')).sum(); fp = (m & (on.cls != 'merged')).sum(); n = (on.cls == 'merged').sum()
    print(f'  {name:38s} finds {tp}/{n} merged arms ({tp / max(n, 1):.0%}), flags {fp}/{(on.cls != "merged").sum()} others')

# the decisions: the class of the arm the trace continued on (ARM/KEEP), against the decision being right
tk = a[a.is_taken == 1][KEY + ['cls', 'mu1', 'bright', 'nb3']]
m = t[t.snr == 3].merge(tk, on=KEY, how='left')
m['taken'] = m.cls.fillna(m.kind.map({'STOP': 'stop', 'BRIDGE': 'bridge'})).fillna('no decision')
m['any_merged'] = m[KEY].apply(tuple, axis=1).isin(set(a[(a.snr == 3) & (a.cls == 'merged')][KEY].apply(tuple, axis=1)))
multi = m[~m.grp.str.startswith('single')]
print('\nSNR 3, multi-filament probes: the arm taken at the first decision, and how often the decision / the trace is right')
g = multi.groupby('taken')
print(pd.DataFrame({'n': g.size(), 'decision ok': g.ok_d.mean().round(2), 'trace ok': g.ok_r.mean().round(2)}).to_string())
print('\nSNR 3, multi-filament probes: decision ok, by whether any arm of the first decision is merged')
g = multi.groupby('any_merged')
print(pd.DataFrame({'n': g.size(), 'decision ok': g.ok_d.mean().round(2), 'trace ok': g.ok_r.mean().round(2)}).to_string())
wrong = multi[multi.ok_d == False]
print(f'\nwrong first decisions: {len(wrong)}; taken arm merged {(wrong.taken == "merged").sum()}, any arm merged {wrong.any_merged.sum()}')
print(pd.crosstab(wrong.grp, wrong.taken).to_string())
print('\nSNR 3, taken merged arms by situation (decision ok share, n):')
mm = multi[multi.taken == 'merged']
print(mm.groupby('grp').agg(n=('ok_d', 'size'), ok=('ok_d', 'mean')).round(2).to_string())

# figure
plt.rcParams.update({'font.size': 7, 'axes.spines.top': False, 'axes.spines.right': False, 'axes.linewidth': 0.6,
                     'xtick.major.width': 0.6, 'ytick.major.width': 0.6, 'xtick.major.size': 2, 'ytick.major.size': 2})
fig, axs = plt.subplots(1, 3, figsize=(7.2, 2.3))
cl = CLASSES[:3]
for ax, f, lab, thr in [(axs[0], 'mu1', 'mu1 at the arm point', 0.94), (axs[1], 'bright', 'brightness (x the trace\'s)', 1.35)]:
    for i, c in enumerate(cl):
        v = q[q.cls == c][f].dropna().values
        if len(v) == 0:
            continue
        ax.violinplot(v, positions=[i], widths=0.7, showextrema=False).get('bodies')[0].set(facecolor=COL[c], alpha=0.5, edgecolor='none')
        ax.plot([i - 0.2, i + 0.2], [np.median(v)] * 2, color='k', lw=0.8)
    ax.axhline(thr, color='k', lw=0.5, ls=':')
    ax.set_xticks(range(len(cl)), [c.replace(' ', '\n') for c in cl])
    ax.set_ylabel(lab)
ct = pd.crosstab(q.cls, q.nb3.clip(upper=5), normalize='index').reindex(cl).fillna(0)
w = 0.25
for i, c in enumerate(cl):
    axs[2].bar(ct.columns + (i - 1) * w, ct.loc[c].values, width=w, color=COL[c], label=c)
axs[2].set_xlabel('branches at 3 SDs'); axs[2].set_ylabel('share of arms'); axs[2].legend(frameon=False, fontsize=6)
for ax, l in zip(axs, 'abc'):
    ax.annotate(l, xy=(0, 1), xycoords='axes fraction', xytext=(-22, 4), textcoords='offset points', fontsize=9, fontweight='bold', va='bottom')
fig.subplots_adjust(left=0.08, right=0.99, top=0.9, bottom=0.2, wspace=0.4)
fig.savefig(D + 'arms_fig.png', dpi=300)
fig.savefig(D + 'arms_fig.pdf')
print('\nfigure written')

print('\nSNR 3, taken merged arms: low mu1 (< 0.94, a crossing spot) or not (filaments running together), by situation')
mm = mm.assign(spot=np.where(mm.mu1 < 0.94, 'mu1 < 0.94', 'mu1 >= 0.94'))
print(mm.groupby(['spot', 'grp']).agg(n=('ok_d', 'size'), decision_ok=('ok_d', 'mean'), trace_ok=('ok_r', 'mean')).round(2).to_string())
