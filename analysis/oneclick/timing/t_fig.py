import os as _os; ROOT=_os.path.dirname(_os.path.dirname(_os.path.abspath(__file__)))+'/'  # analysis/oneclick/
import numpy as np, pandas as pd, matplotlib, warnings
warnings.filterwarnings('ignore'); matplotlib.use('Agg')
import matplotlib.pyplot as plt
R=ROOT+'timing/'
plt.rcParams.update({'font.family':'DejaVu Sans','font.size':8,'axes.titlesize':7.5,'axes.labelsize':8,'axes.spines.top':False,'axes.spines.right':False,
 'axes.linewidth':0.6,'xtick.labelsize':7,'ytick.labelsize':7,'legend.fontsize':6.5,'legend.frameon':False,
 'axes.edgecolor':'#666666','xtick.color':'#666666','ytick.color':'#666666','axes.labelcolor':'#191919','text.color':'#191919','savefig.dpi':200})
def lab(ax,c): ax.text(-0.02,1.04,c,transform=ax.transAxes,fontsize=10,fontweight='bold',va='bottom',ha='right')
P=pd.read_csv(R+'probes.csv',keep_default_na=False,na_values=['NaN',''])
for c in ['rel_A','rel_mu1','rel_B','nd_A','nd_mu1','nd_B']: P[c]=pd.to_numeric(P[c],errors='coerce')
P=P[P.snr==3]
ab=((P.rel_A<=2)|(P.rel_B<=2)); m=(P.rel_mu1<=2)
P['cls']=np.where(ab,'A or B',np.where(m,'mu1 only','none'))
F=[('crossing, xy 45–90°','crossing xy 45-90'),('crossing, xy 15–30°','crossing xy 15-30'),('crossing, with z','crossing z'),('crossing, bending','crossing bending'),
   ('crossing 1:2, dimmer one','crossing 1:2, dimmer'),('crossing 1:2, brighter one','crossing 1:2, brighter'),('ending on another','contact ending'),('passing a contact','contact passing'),
   ('kissing, curving one','kiss curving'),('kissing, straight one','kiss straight'),('bundle, joining one','bundle joining'),('bundle, straight one','bundle straight')]
N=[('empty gap','gap empty'),('dim segment','gap dim'),('end to end','end to end'),('single, gentle (end)','single gentle'),('single, tight S (end)','single tight'),
   ('parallel, 3 SDs or more','parallel >=3 SD'),('parallel, under 3 SDs','parallel <3 SD'),('kissing, 3 SDs','kiss 3SD')]
CA,CM,CB='#f47230','#257de0','#2a9d8f'
fig=plt.figure(figsize=(7.6,7.6)); gs=fig.add_gridspec(2,2,width_ratios=[1.35,1],height_ratios=[len(F),len(N)+1.5],wspace=0.08,hspace=0.42)
ax=fig.add_subplot(gs[0,0]); y=np.arange(len(F))
for k,(sig,col,lb,off) in enumerate([('A',CA,'A, forward contrast',-0.22),('B',CB,'B, brightness',0),('mu1',CM,'μ1, orientation tensor',0.22)]):
    for yy,(_,g) in zip(y,F):
        v=P[P.grp==g]['rel_'+sig].dropna(); v=v[v<=2]
        if len(v)<3: continue
        q1,md,q3=np.percentile(v,[25,50,75])
        ax.plot([q1,q3],[yy+off]*2,color=col,lw=1.6,solid_capstyle='round'); ax.plot(md,yy+off,'o',color=col,ms=4,label=lb if yy==0 else None)
ax.axvline(0,color='#999999',lw=0.6,ls='--'); ax.text(0.3,-0.9,'junction',fontsize=6,color='#666666',va='center')
ax.set_yticks(y); ax.set_yticklabels([f[0] for f in F]); ax.invert_yaxis(); ax.set_xlim(-22,4); ax.set_ylim(len(F)-0.4,-1.3)
ax.set_xlabel('first firing, SDs of trace from the junction (median, quartiles)'); ax.spines['left'].set_visible(False); ax.tick_params(axis='y',length=0)
ax.legend(loc='upper center',bbox_to_anchor=(0.75,-0.13),ncol=3,fontsize=6.5); ax.set_title('SNR 3: where each signal first fires, at another filament',loc='left'); lab(ax,'a')
ax2=fig.add_subplot(gs[0,1],sharey=ax)
for k,(sig,col,off) in enumerate([('A',CA,-0.22),('B',CB,0),('mu1',CM,0.22)]):
    for yy,(_,g) in zip(y,F):
        x=P[(P.grp==g)&(P['rel_'+sig]<=2)]['nd_'+sig].dropna()
        if len(x)<3: continue
        q1,md,q3=np.percentile(x,[25,50,75])
        ax2.plot([q1,q3],[yy+off]*2,color=col,lw=1.6,solid_capstyle='round'); ax2.plot(md,yy+off,'o',color=col,ms=4)
ax2.set_xlim(0,6); ax2.axvspan(0,3,color='#eeeeee',zorder=0); ax2.text(1.5,-0.9,'merged ridge (M1)',fontsize=6,color='#666666',ha='center',va='center')
ax2.set_xlabel('distance to the other filament (PSF SDs)'); ax2.tick_params(axis='y',length=0,labelleft=False); ax2.spines['left'].set_visible(False)
ax2.set_title('… and how far the other filament is then',loc='left'); lab(ax2,'b')
# c: signatures
ax3=fig.add_subplot(gs[1,:]); G=F+N; yy=np.arange(len(G))
sh={c:[(P[P.grp==g].cls==c).mean() for _,g in G] for c in ['A or B','mu1 only','none']}
left=np.zeros(len(G))
for c,col,lb in [('A or B','#f47230','A or B fired (another filament)'),('mu1 only','#257de0','only μ1 fired'),('none','#d9d9d9','none fired')]:
    ax3.barh(yy,100*np.array(sh[c]),left=left,color=col,height=0.72,label=lb,edgecolor='white',linewidth=0.8); left+=100*np.array(sh[c])
ax3.set_yticks(yy); ax3.set_yticklabels([g[0] for g in G],fontsize=6.8); ax3.invert_yaxis(); ax3.set_xlim(0,100)
ax3.axhline(len(F)-0.5,color='#666666',lw=0.6)
ax3.set_xlabel('probes (%), signals that fired up to 2 SDs past the junction, gap start or filament end')
ax3.legend(loc='upper center',bbox_to_anchor=(0.5,-0.22),ncol=3); ax3.spines['left'].set_visible(False); ax3.tick_params(axis='y',length=0)
ax3.set_title('which signals fire: another filament (above the line) or an end, gap, bend or parallel neighbour (below)',loc='left'); lab(ax3,'c')
fig.savefig(R+'figR4_timing.png',bbox_inches='tight')
