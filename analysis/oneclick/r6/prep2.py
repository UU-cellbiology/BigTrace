import os as _os; ROOT=_os.path.dirname(_os.path.dirname(_os.path.abspath(__file__)))+'/'  # analysis/oneclick/
import sys; sys.path.insert(0,ROOT+'r6')
from r6 import *
import pickle
# arms, pairings and bridge candidates of every probe, for r6_fig.py and the bridge3 rule
p,a,c=load(); rows=prepare2(p,a,c); pickle.dump((p,rows),open(R+'prep2.pkl','wb'))
