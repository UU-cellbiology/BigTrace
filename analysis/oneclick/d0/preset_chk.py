"""D0: the plugin's resolver setting (FilamentResolver.setUserPreset) gives the same first decisions and outcomes as the bench run it
comes from. ResolverBench -family kiss,contact,bundle -arms -joins -snr 0,3,6 -perclick -preset -out d0/preset_chk against
d0/ebackhead_r7.5_l8 (-rtube 7.5 ... -sepext 8 -ebackhead 2.5), every column the two files share."""
import pandas as pd
a = pd.read_csv('d0/preset_chk/decisions.csv', keep_default_na=False, dtype=str)
b = pd.read_csv('d0/ebackhead_r7.5_l8/decisions.csv', keep_default_na=False, dtype=str)
KEY = ['family', 'config', 'p1', 'p2', 'variant', 'dataset', 'snr', 'seed', 'probe']
b = b[b.family.isin(a.family.unique())]
C = [c for c in a.columns if c in b.columns and c not in KEY]
m = a.merge(b, on=KEY, suffixes=('', '_ref'))
print(f'probes: preset {len(a)}, reference {len(b)}, matched {len(m)}')
skip = {'ms', 'dec_ms', 'dec_ms_sum'}
bad = {c: int((m[c] != m[c + '_ref']).sum()) for c in C if c not in skip}
print('columns compared:', len(bad), '(times left out)')
print('differing:', {c: n for c, n in bad.items() if n} or 'none')
