import sys; sys.path.insert(0,'.')
from r6 import *
import pickle, matplotlib; matplotlib.use('Agg'); import matplotlib.pyplot as plt
plt.rcParams.update({'font.family':'DejaVu Sans','font.size':8,'axes.titlesize':7.5,'axes.labelsize':8,'axes.spines.top':False,'axes.spines.right':False,
 'axes.linewidth':0.6,'xtick.labelsize':7,'ytick.labelsize':7,'legend.fontsize':6.5,'legend.frameon':False,
 'axes.edgecolor':'#666666','xtick.color':'#666666','ytick.color':'#666666','axes.labelcolor':'#191919','text.color':'#191919','savefig.dpi':200})
def lab(ax,c): ax.text(-0.02,1.03,c,transform=ax.transAxes,fontsize=10,fontweight='bold',va='bottom',ha='right')
p,rows=pickle.load(open(R+'prep2.pkl','rb'))
V=[('R5b, no bridge',lambda r:bridge(r,'nearest','never'),'#bdbdbd'),('bridge only if no arms pair (straightest)',lambda r:bridge(r,'straight','no paired arms'),'#f47230'),
   ('bridge, never onto a paired arm (straightest)',lambda r:bridge3(r),'#257de0')]
Q={nm:score(p,np.array([f(r) for r in rows])) for nm,f,_ in V}
G=[('empty gap','gap empty'),('dim segment','gap dim'),('crossing, 1:2','crossing 1:2'),('ending on another (stop)','contact ending'),('passing a contact','contact passing'),
   ('crossing, xy 45–90°','crossing xy 45-90'),('crossing, with z','crossing z'),('single, gentle','single gentle'),('single, tight S','single tight')]
fig=plt.figure(figsize=(7.8,4.2)); gs=fig.add_gridspec(1,2,width_ratios=[1.15,1],wspace=0.55)
ax=fig.add_subplot(gs[0,0]); y=np.arange(len(G))
for k,(nm,_,col) in enumerate(V):
    v=[100*Q[nm][Q[nm].grp==g].ok.mean() for _,g in G]
    ax.barh(y+(k-1)*0.27,v,height=0.26,color=col,label=nm)
ax.set_yticks(y); ax.set_yticklabels([g[0] for g in G]); ax.invert_yaxis(); ax.set_xlim(0,105); ax.set_xticks([0,25,50,75,100])
ax.set_xlabel('correct (% of probes; SNR 3)'); ax.spines['left'].set_visible(False); ax.tick_params(axis='y',length=0)
ax.legend(loc='upper center',bbox_to_anchor=(0.35,-0.13)); ax.set_title('bridging inside the resolver',loc='left'); lab(ax,'a')
ax=fig.add_subplot(gs[0,1]); q=Q[V[2][0]]; g=q[q.config=='gap'].copy(); g['decoy']=g.variant.str.split('_',n=1).str[1]
for dec,nm,mk in [('none','no decoy','o'),('cross_far','crossing past the gap','s'),('cross_gap','crossing inside the gap','^'),('par','parallel, 4 SDs aside','D')]:
    v=g[g.decoy==dec].groupby('p1').ok.mean()*100
    ax.plot(range(4),v.values,marker=mk,ms=3.5,lw=1.3,label=nm)
q0=Q[V[0][0]]; v0=q0[q0.config=='gap'].groupby('p1').ok.mean()*100
ax.plot(range(4),v0.values,color='#bdbdbd',lw=1.3,ls='--',label='R5b, all decoys')
ax.set_xticks(range(4)); ax.set_xticklabels(['3','5','10','20']); ax.set_xlabel('gap length (SDs)'); ax.set_ylabel('bridged to the continuation (%)'); ax.set_ylim(-4,104)
ax.legend(loc='lower left',fontsize=6); ax.set_title('empty gaps, never onto a paired arm',loc='left'); lab(ax,'b')
fig.savefig(R+'figR6_bridge.png',bbox_inches='tight')
