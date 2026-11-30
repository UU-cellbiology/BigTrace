import sys; sys.path.insert(0,'.')
from r6 import *
import pickle
p,a,c=load(); rows=prepare(p,a,c)
pickle.dump((p,rows),open(R+'prep.pkl','wb'))
pd.set_option('display.width',250)
res={}
for nm,kw in [('R5b (no bridge)',dict(rule='nearest',gate='never')),('nearest, always',dict(rule='nearest',gate='always')),('nearest, no arms',dict(rule='nearest',gate='no arms')),
              ('nearest, no paired arms',dict(rule='nearest',gate='no paired arms')),('straight, no paired arms',dict(rule='straight',gate='no paired arms')),
              ('straight+bright, no paired arms',dict(rule='straight+bright',gate='no paired arms')),('nearest+bwin, no paired arms',dict(rule='nearest',gate='no paired arms',bwin=(0.5,2)))]:
    ch=np.array([bridge(r,**kw) for r in rows]); q=score(p,ch); res[nm]=q.groupby('grp').ok.mean()
print(pd.DataFrame(res).round(2).to_string())
