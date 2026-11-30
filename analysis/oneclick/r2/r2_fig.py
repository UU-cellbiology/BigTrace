import os as _os; ROOT=_os.path.dirname(_os.path.dirname(_os.path.abspath(__file__)))+'/'  # analysis/oneclick/
import numpy as np, pandas as pd, matplotlib, warnings
warnings.filterwarnings('ignore')
matplotlib.use('Agg')
import matplotlib.pyplot as plt
R=ROOT+'r2/'
plt.rcParams.update({'font.family':'DejaVu Sans','font.size':8,'axes.titlesize':7.5,'axes.labelsize':8,'axes.spines.top':False,'axes.spines.right':False,
 'axes.linewidth':0.6,'xtick.labelsize':7,'ytick.labelsize':7,'legend.fontsize':6.5,'legend.frameon':False,
 'axes.edgecolor':'#666666','xtick.color':'#666666','ytick.color':'#666666','axes.labelcolor':'#191919','text.color':'#191919','savefig.dpi':200})
def lab(ax,c): ax.text(-0.02,1.09,c,transform=ax.transAxes,fontsize=10,fontweight='bold',va='bottom',ha='right')
t=pd.read_csv(R+'full/traces.csv')
W=t[t.outcome.isin(['turned','decoy','midline','mixed'])&(t.snr==3)]
G=[('crossing, straight xy',W[(W.config=='cross_xy')]),('crossing, plane with z',W[W.config=='cross_xz']),('crossing, passing in z',W[W.config=='pass_z']),
   ('crossing, bending',W[W.config.isin(['arcs_xy','arcs_3d','s_arc'])]),
   ('ending on another (T, Y)',W[W.config.isin(['contact','contact_xz'])&(W.role=='END')]),('passing a contact',W[W.config.isin(['contact','contact_xz'])&(W.role=='PASS')]),
   ('end to end',W[W.config=='vee']),('bundle',W[W.family=='bundle']),('kissing pair',W[W.family=='kiss']),('gap or dim segment',W[W.family=='gap']),
   ('parallel, 3 SDs or more',W[W.config.str.startswith('par')&(W.p1>=3)]),('parallel, under 3 SDs',W[W.config.str.startswith('par')&(W.p1<3)])]
fig=plt.figure(figsize=(7.6,4.6)); gs=fig.add_gridspec(1,2,width_ratios=[1.45,0.8],wspace=0.75)
ax=fig.add_subplot(gs[0,0]); y=np.arange(len(G))
v=[100*(q[q.err_arc_sd>3].caught==1).mean() if (q.err_arc_sd>3).any() else 0 for _,q in G]
ax.barh(y,v,color=['#257de0' if x>=90 else ('#f47230' if x>=40 else '#bdbdbd') for x in v],height=0.7)
for yy,(lb,q),x in zip(y,G,v):
    ne=(q.err_arc_sd>3).sum(); ni=len(q)-ne
    ax.text(min(x,100)+1.5,yy,('%.0f%%  (n %d'%(x,ne) if ne else 'n 0')+(', +%d start inside)'%ni if ni else ')') if ne else ('starts inside: %d'%ni),va='center',fontsize=6.3,color='#191919')
ax.set_yticks(y); ax.set_yticklabels([g[0] for g in G]); ax.invert_yaxis(); ax.set_xlim(0,175); ax.set_xticks([0,25,50,75,100])
ax.set_xlabel('wrong traces caught before they leave their filament (%)'); ax.spines['left'].set_visible(False); ax.tick_params(axis='y',length=0)
ax.set_title('SNR 3: traces that end on another filament or between two',loc='left'); lab(ax,'a')
ax=fig.add_subplot(gs[0,1])
s=t[(t.family=='single')]
rows=[]
for snr in [0,3]:
    for tight in [False,True]:
        x=s[(s.snr==snr)&(s.config.str.contains('tight')==tight)]
        rows.append(('%s, %s'%('tight S' if tight else 'gentle',('noise-free' if snr==0 else 'SNR 3')),100*x.calls.sum()/x.arc_sd.sum(),100*x.calls_inner.sum()/max(x.arc_inner_sd.sum(),1e-9)))
yy=np.arange(len(rows))
ax.barh(yy-0.18,[r[1] for r in rows],height=0.34,color='#bdbdbd',label='whole trace (the filament end included)')
ax.barh(yy+0.18,[r[2] for r in rows],height=0.34,color='#257de0',label='4 SDs or more from the filament ends')
ax.set_yticks(yy); ax.set_yticklabels([r[0] for r in rows]); ax.invert_yaxis()
ax.set_xlabel('trigger calls per 100 SDs of trace'); ax.legend(loc='upper center',bbox_to_anchor=(0.4,-0.14)); lab(ax,'b')
ax.set_title('single filaments: trigger calls',loc='left'); ax.spines['left'].set_visible(False); ax.tick_params(axis='y',length=0)
fig.savefig(R+'figR2_trigger.png',bbox_inches='tight')
for r in rows: print(r)
print([(lb,len(q),(q.err_arc_sd>3).sum(),round(100*(q[q.err_arc_sd>3].caught==1).mean(),1),q.lead_sd.median()) for lb,q in G])
