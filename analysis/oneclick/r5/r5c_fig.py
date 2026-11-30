import sys; sys.path.insert(0,'.')
from r5e import *
import matplotlib; matplotlib.use('Agg'); import matplotlib.pyplot as plt
plt.rcParams.update({'font.family':'DejaVu Sans','font.size':8,'axes.titlesize':7.5,'axes.labelsize':8,'axes.spines.top':False,'axes.spines.right':False,
 'axes.linewidth':0.6,'xtick.labelsize':7,'ytick.labelsize':7,'legend.fontsize':6.5,'legend.frameon':False,
 'axes.edgecolor':'#666666','xtick.color':'#666666','ytick.color':'#666666','axes.labelcolor':'#191919','text.color':'#191919','savefig.dpi':200})
def lab(ax,c): ax.text(-0.02,1.03,c,transform=ax.transAxes,fontsize=10,fontweight='bold',va='bottom',ha='right')
dets=['all','A','mu1','B']
p0=run_dir('dets',dets); p1=run_dir('eback',dets); ref=pd.concat([p0,p1])
t0=per_group(p0,dets,ref); t1=per_group(p1,dets,ref)
G=[('crossing, xy 45–90°','crossing xy 45-90'),('crossing, xy 15–30°','crossing xy 15-30'),('crossing, with z','crossing z'),('crossing, 1:2','crossing 1:2'),
   ('passing a contact','contact passing'),('ending on another','contact ending'),('dim segment','gap dim'),('empty gap','gap empty'),
   ('bundle, straight one','bundle straight'),('kissing, straight one','kiss straight'),('kissing, 3 SDs','kiss 3SD'),('single, gentle','single gentle'),('single, tight S','single tight')]
COL={'all':'#191919','A':'#f47230','mu1':'#257de0','B':'#2a9d8f'}; LB={'all':'all three','A':'A','mu1':'μ1','B':'B'}
fig,axs=plt.subplots(1,2,figsize=(7.8,4.6),sharey=True,gridspec_kw=dict(wspace=0.08))
y=np.arange(len(G))
for ax,t,title,l in [(axs[0],t0,'entry at the trigger point','a'),(axs[1],t1,'entry 2.5 SDs of trace before it','b')]:
    for k,d in enumerate(dets):
        v=[100*t[d].get(g,np.nan) for _,g in G]
        ax.scatter(v,y+(k-1.5)*0.16,color=COL[d],s=14,label=LB[d],zorder=3)
    for yy in y: ax.axhline(yy,color='#eeeeee',lw=0.6,zorder=0)
    ax.set_xlim(-3,103); ax.set_xlabel('correct (% of probes; SNR 3)'); ax.set_title(title,loc='left'); lab(ax,l)
    ax.spines['left'].set_visible(False); ax.tick_params(axis='y',length=0)
axs[0].set_yticks(y); axs[0].set_yticklabels([g[0] for g in G]); axs[0].invert_yaxis()
axs[0].legend(title='trigger on',loc='upper center',bbox_to_anchor=(1.0,-0.12),ncol=4,title_fontsize=6.5)
fig.savefig(R+'figR5c_detectors.png',bbox_inches='tight')
print(pd.concat({'at trigger':t0,'2.5 back':t1},axis=1).round(2).to_string())
