"""D0: situations of the synthetic set. As r4lib.grp, but an empty gap of 5 SDs or more is a situation of its own ('gap empty
>= 5 SD', 2026-12-07): over the image it looks like the end of the filament, so it is left out of the multi-filament summaries
and reported apart; 'gap empty' keeps only the 3 SD gaps."""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))) + '/r4')
from r4lib import grp as _grp, KEY

LONG_GAP = 'gap empty >= 5 SD'


def grp(r):
    g = _grp(r)
    return LONG_GAP if g == 'gap empty' and float(r.p1) >= 5 else g
