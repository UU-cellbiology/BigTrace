import os as _os; ROOT=_os.path.dirname(_os.path.dirname(_os.path.abspath(__file__)))+'/'  # analysis/oneclick/
import numpy as np, pandas as pd, matplotlib, warnings
warnings.filterwarnings('ignore'); matplotlib.use('Agg')
import matplotlib.pyplot as plt
R=ROOT+'r4/'
plt.rcParams.update({'font.family':'DejaVu Sans','font.size':8,'axes.titlesize':7.5,'axes.labelsize':8,'axes.spines.top':False,'axes.spines.right':False,
 'axes.linewidth':0.6,'xtick.labelsize':7,'ytick.labelsize':7,'legend.fontsize':6.5,'legend.frameon':False,
 'axes.edgecolor':'#666666','xtick.color':'#666666','ytick.color':'#666666','axes.labelcolor':'#191919','text.color':'#191919','savefig.dpi':200})
def lab(ax,c): ax.text(-0.02,1.05,c,transform=ax.transAxes,fontsize=10,fontweight='bold',va='bottom',ha='right')
o=pd.read_csv(R+'full/choices.csv',keep_default_na=False,na_values=['NaN']); o=o[o.snr==3]
f=o[o.role.isin(['PASS','BRIDGE'])&(o.own_found==1)]
G=[('crossing, xy 15–30°','crossing xy 15-30'),('crossing, xy 45–90°','crossing xy 45-90'),('crossing, with z','crossing z'),('crossing, 1:2 brightness','crossing 1:2'),
   ('passing a contact','contact passing'),('dim segment','gap dim'),('empty gap','gap empty'),('kissing, 3 SDs','kiss 3SD'),('kissing, straight one','kiss straight'),
   ('bundle, straight one','bundle straight'),('crossing, bending','crossing bending'),('bundle, joining one','bundle joining'),('kissing, curving one','kiss curving')]
RU=[('straight line','straight continuation of the entry','#257de0',-0.27),('joint, P 45','joint assignment of the arms','#f47230',0),('brightness','brightness match','#bdbdbd',0.27)]
fig=plt.figure(figsize=(7.6,5.4)); gs=fig.add_gridspec(2,2,width_ratios=[1.3,1],height_ratios=[1,1],wspace=0.5,hspace=0.6)
ax=fig.add_subplot(gs[:,0]); y=np.arange(len(G))
for r,lb,col,off in RU:
    v=[100*(f[f.grp==g][r]=='own').mean() for _,g in G]
    ax.barh(y+off,v,height=0.26,color=col,label=lb)
for yy,(_,g) in zip(y,G): ax.text(102,yy,'n %d'%(f.grp==g).sum(),va='center',fontsize=6,color='#666666')
ax.axhline(9.5,color='#666666',lw=0.6,ls='--'); 
ax.set_yticks(y); ax.set_yticklabels([g[0] for g in G]); ax.invert_yaxis(); ax.set_xlim(0,112); ax.set_xticks([0,25,50,75,100])
ax.set_xlabel('own exit chosen (% of probes where it was found)'); ax.spines['left'].set_visible(False); ax.tick_params(axis='y',length=0)
ax.legend(loc='upper center',bbox_to_anchor=(0.4,-0.08)); ax.set_title('SNR 3: which exit each rule chooses',loc='left'); lab(ax,'a')
ax=fig.add_subplot(gs[0,1])
e=o[(o.grp=='contact ending')]; pz=o[(o.grp=='contact passing')&(o.own_found==1)]
rows=[('ending filament:\nstops',[100*(e[r]=='stop').mean() for r,_,_,_ in RU[:2]]),('ending filament:\ncontinues onto the other',[100*(e[r]=='other').mean() for r,_,_,_ in RU[:2]]),
      ('passing filament:\nown exit',[100*(pz[r]=='own').mean() for r,_,_,_ in RU[:2]])]
yy=np.arange(len(rows))
for k,(r,lb,col,off) in enumerate(RU[:2]):
    v=[rw[1][k] for rw in rows]; ax.barh(yy+(-0.2 if k==0 else 0.2),v,height=0.38,color=col)
    for a,b in zip(yy,v): ax.text(b+2,a+(-0.2 if k==0 else 0.2),'%.0f'%b,va='center',fontsize=6)
ax.set_yticks(yy); ax.set_yticklabels([r[0] for r in rows],fontsize=6.5); ax.invert_yaxis(); ax.set_xlim(0,112); ax.set_xticks([0,50,100])
ax.set_xlabel('probes (%)'); ax.spines['left'].set_visible(False); ax.tick_params(axis='y',length=0)
ax.set_title('T and Y contacts (n %d ending, %d passing)'%(len(e),len(pz)),loc='left'); lab(ax,'b')
ax=fig.add_subplot(gs[1,1]); b=o[(o.family=='bundle')&(o.grp=='bundle joining')&(o.own_found==1)]
for cfg,nm,mk,ls in [('bundle_x','leaves on the other side','o','-'),('bundle','leaves on the same side','s','--'),('bundle_s','leaves on the same side, smooth','^',':')]:
    v=[100*(b[(b.config==cfg)&(b.p1==a)]['straight line']=='own').mean() for a in [10,20,30]]
    ax.plot([10,20,30],v,marker=mk,ls=ls,color='#257de0',ms=3.5,lw=1.3,label=nm)
ax.set_xticks([10,20,30]); ax.set_xlabel('joining angle (°)'); ax.set_ylabel('own exit chosen (%)'); ax.set_ylim(-4,104)
ax.legend(loc='upper center',bbox_to_anchor=(0.5,-0.25),fontsize=6); ax.set_title('bundle, joining filament: straight continuation',loc='left'); lab(ax,'c')
fig.savefig(R+'figR4_choice.png',bbox_inches='tight')
