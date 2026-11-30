import os as _os; ROOT=_os.path.dirname(_os.path.dirname(_os.path.abspath(__file__)))+'/'  # analysis/oneclick/
import numpy as np, pandas as pd, matplotlib, warnings, sys
warnings.filterwarnings('ignore')
matplotlib.use('Agg')
import matplotlib.pyplot as plt
R=ROOT+'r1/'
plt.rcParams.update({'font.family':'DejaVu Sans','font.size':8,'axes.titlesize':8,'axes.labelsize':8,'axes.spines.top':False,'axes.spines.right':False,
 'axes.linewidth':0.6,'xtick.labelsize':7,'ytick.labelsize':7,'legend.fontsize':6.8,'legend.frameon':False,
 'axes.edgecolor':'#666666','xtick.color':'#666666','ytick.color':'#666666','axes.labelcolor':'#191919','text.color':'#191919','savefig.dpi':200})
t=pd.read_csv(R+'baseline/traces.csv')
CAT={'through':'ok','end':'ok','crossed':'ok','own':'ok','complete':'ok',
     'turned':'wrong','decoy':'wrong','midline':'wrong',
     'stopped':'stop','early':'stop','incomplete':'stop',
     'off':'off','mixed':'wrong','no_start':'off'}
t['cat']=t.outcome.map(CAT)
def sel(**kw):
    q=t
    for k,v in kw.items():
        if callable(v): q=q[v(q)]
        else: q=q[q[k]==v]
    return q
xy=lambda q:q.config=='cross_xy'
G=[('Crossings',[
    ('straight xy, 15–45°', sel(config='cross_xy',variant=np.nan) if False else t[(t.config=='cross_xy')&t.variant.isna()&(t.p1<=45)]),
    ('straight xy, 60–90°', t[(t.config=='cross_xy')&t.variant.isna()&(t.p1>=60)]),
    ('straight, plane with z', t[t.config=='cross_xz']),
    ('passing in z', t[t.config=='pass_z']),
    ('two arcs, xy and 3D', t[t.config.isin(['arcs_xy','arcs_3d'])]),
    ('S and arc', t[t.config=='s_arc']),
    ('1 : 2, own filament brighter', None),('1 : 2, own filament dimmer', None)]),
   ('Contacts',[
    ('ending, 15–60°, 0–1 SD short', t[(t.config=='contact')&(t.role=='END')&(t.p1<=60)&(t.p2<=1)]),
    ('ending, 15–60°, 2–3 SDs short', t[(t.config=='contact')&(t.role=='END')&(t.p1<=60)&(t.p2>=2)]),
    ('ending, 90°', t[(t.config=='contact')&(t.role=='END')&(t.p1==90)]),
    ('ending, plane with z', t[(t.config=='contact_xz')&(t.role=='END')]),
    ('end to end', t[t.config=='vee']),
    ('passing filament', t[t.config.isin(['contact','contact_xz'])&(t.role=='PASS')])]),
   ('Parallel pairs, bundles',[
    ('parallel, under 3 SDs', t[t.config.str.startswith('par')&(t.p1<3)]),
    ('parallel, 3 SDs or more', t[t.config.str.startswith('par')&(t.p1>=3)]),
    ('bundle, straight filament', t[(t.family=='bundle')&(t.fil==0)]),
    ('bundle, joining filament', t[(t.family=='bundle')&(t.fil==1)]),
    ('kissing 1–2 SDs, straight', t[(t.config=='kiss')&(t.p1<=2)&(t.fil==0)]),
    ('kissing 1–2 SDs, curving', t[(t.config=='kiss')&(t.p1<=2)&(t.fil==1)]),
    ('kissing 3 SDs', t[(t.config=='kiss')&(t.p1==3)])]),
   ('Gaps',[
    ('empty, no decoy', t[(t.config=='gap')&t.variant.str.endswith('_none')]),
    ('empty, parallel decoy', t[(t.config=='gap')&t.variant.str.endswith('_par')]),
    ('empty, crossing past it', t[(t.config=='gap')&t.variant.str.endswith('_cross_far')]),
    ('empty, crossing inside it', t[(t.config=='gap')&t.variant.str.endswith('_cross_gap')]),
    ('dim 0.1×', t[(t.config=='dim')&(t.p2==0.1)]),
    ('dim 0.25×', t[(t.config=='dim')&(t.p2==0.25)]),
    ('dim 0.5×', t[(t.config=='dim')&(t.p2==0.5)])]),
   ('Single filaments',[
    ('gentle curves, straight, helix', t[(t.family=='single')&~t.config.str.contains('tight')]),
    ('tight S curves', t[(t.family=='single')&t.config.str.contains('tight')])])]
# brightness ratio rows: own filament brighter / dimmer
rr=t[(t.config=='cross_xy')&t.variant.notna()].copy()
own_b=np.where(rr.variant=='ratio2.0',rr.fil==1,rr.fil==0)
G[0][1][6]=('1 : 2, own filament brighter',rr[own_b]); G[0][1][7]=('1 : 2, own filament dimmer',rr[~own_b])
snr=float(sys.argv[1]) if len(sys.argv)>1 else 3
rows=[]
for sec,items in G:
    rows.append((sec,None))
    for lb,q in items: rows.append((lb,q[q.snr==snr]))
COLS=[('ok','#257de0','correct'),('wrong','#f47230','onto another filament, or (partly) between two'),('stop','#191919','stopped'),('off','#bdbdbd','off')]
fig,ax=plt.subplots(figsize=(7.6,8.2))
y=0; yt=[]; yl=[]; out=[]
for lb,q in rows:
    if q is None:
        ax.text(-1,y-0.1,lb,fontsize=7.5,fontweight='bold',ha='right',va='center',transform=ax.get_yaxis_transform()) if False else None
        yt.append(y); yl.append(lb); y+=1; continue
    left=0
    for c,cl,_ in COLS:
        v=100*(q.cat==c).mean() if len(q) else 0
        ax.barh(y,v,left=left,color=cl,height=0.72,edgecolor='white',lw=0.3); left+=v
    ax.text(101,y,'%d'%len(q),fontsize=6,va='center',color='#666666')
    yt.append(y); yl.append(lb); out.append((lb,len(q),100*(q.cat=='ok').mean(),100*(q.cat=='wrong').mean(),q.wrong_sd.mean()))
    y+=1
ax.set_yticks(yt); ax.set_yticklabels(yl)
for tl,(lb,q) in zip(ax.get_yticklabels(),rows):
    if q is None: tl.set_fontweight('bold'); tl.set_fontsize(7.5)
ax.invert_yaxis(); ax.set_xlim(0,100); ax.set_xlabel('traces (%)')
ax.spines['left'].set_visible(False); ax.tick_params(axis='y',length=0)
from matplotlib.patches import Patch
ax.legend([Patch(color=c) for _,c,_ in COLS],[l for _,_,l in COLS],loc='upper center',bbox_to_anchor=(0.42,-0.05),ncol=4)
ax.text(101,-1.1,'n',fontsize=6,color='#666666')
fig.tight_layout(); fig.savefig(R+'figR1_baseline_snr%g.png'%snr,bbox_inches='tight')
pd.DataFrame(out,columns=['group','n','correct','wrong','wrong_sd']).round(1).to_csv(R+'r1_groups_snr%g.csv'%snr,index=False)
print(pd.DataFrame(out,columns=['group','n','correct','wrong','wrong_sd']).round(1).to_string())
