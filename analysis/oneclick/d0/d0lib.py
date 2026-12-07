"""D0: situations of the synthetic set. As r4lib.grp, but gaps that look like the end of the filament over the image are situations
of their own (2026-12-07): an empty gap of 5 SDs or more ('gap empty >= 5 SD') and a dim segment at 0.1x of 5 SDs or more
('gap dim 0.1x >= 5 SD'). They are left out of the multi-filament summaries and reported apart (END_LIKE); 'gap empty' keeps
only the 3 SD gaps, 'gap dim' the rest of the dim segments."""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))) + '/r4')
from r4lib import grp as _grp, KEY

LONG_GAP = 'gap empty >= 5 SD'
LONG_DIM = 'gap dim 0.1x >= 5 SD'
END_LIKE = {LONG_GAP, LONG_DIM}


def grp(r):
    g = _grp(r)
    if g == 'gap empty' and float(r.p1) >= 5:
        return LONG_GAP
    if g == 'gap dim' and float(r.p1) >= 5 and abs(float(r.p2) - 0.1) < 1e-6:
        return LONG_DIM
    return g
