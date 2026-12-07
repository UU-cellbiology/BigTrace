"""D0: the PASS outcome "overshoot" (MultiFilamentBench.overshoot, 2026-12-07): a trace that reached the far end of its own filament
and ran on past it, off any filament, for at most 2 SDs of arc (the END tolerance); before, scored "off". The six folders compared
so far were run again with the new scoring (d0/os/<folder>, r1/perclick as d0/os/perclick). Check: every column identical except
the run times and the outcome, and the outcome changes only from off to overshoot.
Usage: overshoot_check.py"""
import os
import pandas as pd

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__))) + '/'
TIME = {'ms', 'dec_ms', 'dec_ms_sum'}
PAIRS = [('r1/perclick', 'd0/os/perclick', ['traces.csv'])] + \
        [(f'd0/{f}', f'd0/os/{f}', ['decisions.csv', 'joins.csv', 'arms.csv'])
         for f in ['perclick10', 'sato0.5_c0.2', 'alone1', 'alone2_m1.5', 'alone2_m1']]
for old, new, files in PAIRS:
    for f in files:
        a = pd.read_csv(ROOT + old + '/' + f, dtype=str, keep_default_na=False)
        b = pd.read_csv(ROOT + new + '/' + f, dtype=str, keep_default_na=False)
        cols = [c for c in a.columns if c not in TIME and c != 'outcome']
        same = len(a) == len(b) and list(a.columns) == list(b.columns) and (a[cols].values == b[cols].values).all()
        ch = a.outcome != b.outcome if len(a) == len(b) else pd.Series([True])
        kinds = pd.Series(list(zip(a.outcome[ch], b.outcome[ch]))).value_counts().to_dict() if len(a) == len(b) else 'rows differ'
        print(f'{old}/{f}: rows {len(a)} / {len(b)}, other columns identical: {same}, outcome changes: {kinds}')
