import os as _os; ROOT=_os.path.dirname(_os.path.dirname(_os.path.abspath(__file__)))+'/'  # analysis/oneclick/
import numpy as np, pandas as pd, matplotlib, warnings
warnings.filterwarnings('ignore'); matplotlib.use('Agg')
import matplotlib.pyplot as plt
R=ROOT+'r3/'
exec(open(R+'r3.py').read().split("for snr in")[0])
plt.rcParams.update({'font.family':'DejaVu Sans','font.size':8,'axes.titlesize':7.5,'axes.labelsize':8,'axes.spines.top':False,'axes.spines.right':False,
 'axes.linewidth':0.6,'xtick.labelsize':7,'ytick.labelsize':7,'legend.fontsize':6.5,'legend.frameon':False,
 'axes.edgecolor':'#666666','xtick.color':'#666666','ytick.color':'#666666','axes.labelcolor':'#191919','text.color':'#191919','savefig.dpi':200})
def lab(ax,c): ax.text(-0.02,1.06,c,transform=ax.transAxes,fontsize=10,fontweight='bold',va='bottom',ha='right')
q=e[e.snr==3]; own=q[q.role.isin(['PASS','BRIDGE'])]
H='#f47230'; F='#257de0'
G=[('crossing, xy 15–30°','crossing xy 15-30'),('crossing, xy 45–90°','crossing xy 45-90'),('crossing, with z','crossing z'),('crossing, bending','crossing bending'),
   ('crossing, 1:2 brightness','crossing 1:2'),('passing a contact','contact passing'),('kissing, 3 SDs','kiss 3SD'),('kissing, straight one','kiss straight'),
   ('kissing, curving one','kiss curving'),('bundle, straight one','bundle straight'),('bundle, joining one','bundle joining'),('dim segment','gap dim'),('empty gap','gap empty')]
fig=plt.figure(figsize=(7.6,6.4)); gs=fig.add_gridspec(2,2,width_ratios=[1.3,1],height_ratios=[1.35,1],wspace=0.55,hspace=0.55)
ax=fig.add_subplot(gs[:,0]); y=np.arange(len(G))
for k,(sr,col,lb,off) in enumerate([('half 9',H,'half shell ahead at the trigger, R 9 SDs',-0.2),('follow 5',F,'follow to the separation point, shell R 5 SDs',0.2)]):
    v=[100*own[(own.grp==g)&(own.sr==sr)].own_found.mean() for _,g in G]
    ax.barh(y+off,v,height=0.38,color=col,label=lb)
    for yy,x in zip(y,v): ax.text(x+1.5,yy+off,'%.0f'%x,va='center',fontsize=6,color='#191919')
ax.set_yticks(y); ax.set_yticklabels([g[0] for g in G]); ax.invert_yaxis(); ax.set_xlim(0,112); ax.set_xticks([0,25,50,75,100])
ax.set_xlabel("own filament's exit found (% of probes)"); ax.spines['left'].set_visible(False); ax.tick_params(axis='y',length=0)
ax.legend(loc='upper center',bbox_to_anchor=(0.4,-0.07)); ax.set_title('SNR 3: the exit the trace should take',loc='left'); lab(ax,'a')
# b: crossing angle
ax=fig.add_subplot(gs[0,1]); x=own[(own.config=='cross_xy')&own.variant.isna()]
ang=[15,30,45,60,90]
for sr,col,ls,mk in [('half 3',H,':','o'),('half 6',H,'--','o'),('half 9',H,'-','o'),('follow 3',F,'--','s'),('follow 5',F,'-','s')]:
    v=[100*x[(x.p1==a)&(x.sr==sr)].own_found.mean() for a in ang]
    ax.plot(ang,v,ls=ls,color=col,marker=mk,ms=3.5,lw=1.4,label=sr.replace('half','half R').replace('follow','follow R'))
ax.set_xticks(ang); ax.set_xlabel('crossing angle (°), xy'); ax.set_ylabel('own exit found (%)'); ax.set_ylim(-4,104)
ax.legend(loc='lower right',ncol=1,fontsize=6); ax.set_title('crossings in xy',loc='left'); lab(ax,'b')
# c: gaps
ax=fig.add_subplot(gs[1,1]); Gs=[3,5,10,20]
for cfg,mk,nm in [('gap','o','empty'),('dim','^','dim')]:
    x=own[own.config==cfg]
    for sr,col,ls in [('half 9',H,'-'),('follow 5',F,'-')]:
        v=[100*x[(x.p1==g)&(x.sr==sr)].own_found.mean() for g in Gs]
        ax.plot(range(4),v,color=col,ls='-' if cfg=='gap' else '--',marker=mk,ms=3.5,lw=1.4,label='%s, %s'%(nm,sr.replace('half','half R').replace('follow','follow R')))
ax.set_xticks(range(4)); ax.set_xticklabels([str(g) for g in Gs]); ax.set_xlabel('gap or dim segment length (SDs)'); ax.set_ylabel('own exit found (%)'); ax.set_ylim(-4,104)
ax.legend(loc='upper right',fontsize=6); ax.set_title('gaps and dim segments',loc='left'); lab(ax,'c')
fig.savefig(R+'figR3_exits.png',bbox_inches='tight')
# back-trace figure
fig,ax=plt.subplots(figsize=(5.2,3.0))
B=[('crossing, xy 45–90°','crossing xy 45-90'),('crossing, with z','crossing z'),('crossing, bending','crossing bending'),('crossing, 1:2 brightness','crossing 1:2'),
   ('passing a contact','contact passing'),('ending on another','contact ending'),('end to end','end to end'),('kissing, straight one','kiss straight'),('dim segment','gap dim'),('empty gap','gap empty')]
h=q[q.sr=='half 9']; y=np.arange(len(B))
v1=[]; v2=[]
for _,g in B:
    a=h[(h.grp==g)&h.role.isin(['PASS','BRIDGE'])&(h.own_found==1)]
    v1.append(100*(a.own_connect==1).mean() if len(a) else np.nan)
    v2.append(100*(h[h.grp==g].other_connect>0).mean())
ax.barh(y-0.2,v1,height=0.38,color='#257de0',label="from the own exit (given it was found)")
ax.barh(y+0.2,v2,height=0.38,color='#9e9e9e',label='from an arm of another filament (share of probes)')
for yy,a,b in zip(y,v1,v2):
    ax.text((0 if np.isnan(a) else a)+1.5,yy-0.2,'–' if np.isnan(a) else '%.0f'%a,va='center',fontsize=6)
    ax.text(b+1.5,yy+0.2,'%.0f'%b,va='center',fontsize=6)
ax.set_yticks(y); ax.set_yticklabels([b[0] for b in B]); ax.invert_yaxis(); ax.set_xlim(0,112); ax.set_xticks([0,25,50,75,100])
ax.set_xlabel('back-trace reaches the trace (%)'); ax.spines['left'].set_visible(False); ax.tick_params(axis='y',length=0)
ax.legend(loc='upper center',bbox_to_anchor=(0.35,-0.2)); ax.set_title('SNR 3, half shell R 9 SDs: back-traces from the line points found',loc='left')
fig.savefig(R+'figR3_backtrace.png',bbox_inches='tight')
print(list(zip([b[0] for b in B],np.round(v1),np.round(v2))))
