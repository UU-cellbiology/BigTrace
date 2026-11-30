import os as _os; ROOT=_os.path.dirname(_os.path.dirname(_os.path.abspath(__file__)))+'/'  # analysis/oneclick/
import numpy as np, pandas as pd, matplotlib, warnings
warnings.filterwarnings('ignore'); matplotlib.use('Agg')
import matplotlib.pyplot as plt
R=ROOT+'r5/'
plt.rcParams.update({'font.family':'DejaVu Sans','font.size':8,'axes.titlesize':7.5,'axes.labelsize':8,'axes.spines.top':False,'axes.spines.right':False,
 'axes.linewidth':0.6,'xtick.labelsize':7,'ytick.labelsize':7,'legend.fontsize':6.5,'legend.frameon':False,
 'axes.edgecolor':'#666666','xtick.color':'#666666','ytick.color':'#666666','axes.labelcolor':'#191919','text.color':'#191919','savefig.dpi':200})
def lab(ax,c): ax.text(-0.02,1.03,c,transform=ax.transAxes,fontsize=10,fontweight='bold',va='bottom',ha='right')
o=pd.read_csv(R+'full/choices.csv',keep_default_na=False,na_values=['NaN']); o=o[o.snr==3]
rel=o[(o.role.isin(['PASS','BRIDGE'])&(o.own_found==1))|(o.role=='END')].copy()
def res(df,v,m=None):
    ch=df[v].values; corr=np.where(df.role=='END',ch=='stop',ch=='own')
    r=np.where(corr,'correct','wrong')
    if m is not None: r=np.where(df[v+' margin'].values.astype(float)<m,'ask',r)
    return r
G=[('crossing, xy 45–90°','crossing xy 45-90'),('crossing, xy 15–30°','crossing xy 15-30'),('crossing, with z','crossing z'),('crossing, 1:2','crossing 1:2'),
   ('passing a contact','contact passing'),('ending on another','contact ending'),('dim segment','gap dim'),('empty gap','gap empty'),
   ('bundle, straight one','bundle straight'),('bundle, joining one','bundle joining'),('kissing, straight one','kiss straight'),('kissing, curving one','kiss curving'),('kissing, 3 SDs','kiss 3SD'),
   ('crossing, bending','crossing bending'),('end to end','end to end')]
C=[('R4: exits at the separation point, joint','R4 joint',None),('R5: all arms of the junction, joint, flag if margin < 10°','tube',10),('R5 + curvature match (600° per 1/unit), flag < 10°','tube, curvature match 600',10)]
fig=plt.figure(figsize=(7.8,6.6)); gs=fig.add_gridspec(1,2,width_ratios=[1.55,1],wspace=0.08)
ax=fig.add_subplot(gs[0,0]); y=np.arange(len(G)); h=0.26
for k,(nm,v,m) in enumerate(C):
    rr=res(rel,v,m); rel['_r']=rr
    off=(k-1)*0.29
    for yy,(_,g) in zip(y,G):
        s=rel[rel.grp==g]['_r'].value_counts(normalize=True)
        left=0
        for cat,col in [('correct','#257de0'),('ask','#f2c14e'),('wrong','#e4572e')]:
            w=100*s.get(cat,0); ax.barh(yy+off,w,left=left,height=h,color=col,edgecolor='white',linewidth=0.4); left+=w
        if yy==0: ax.text(101,yy+off,['R4','R5','R5+κ'][k],fontsize=5.8,va='center',color='#555555')
for yy in [7.5,12.5]: ax.axhline(yy,color='#999999',lw=0.5,ls='--')
ax.set_yticks(y); ax.set_yticklabels([g[0] for g in G]); ax.invert_yaxis(); ax.set_xlim(0,108); ax.set_xticks([0,25,50,75,100])
ax.set_xlabel('probes (%)'); ax.spines['left'].set_visible(False); ax.tick_params(axis='y',length=0)
from matplotlib.patches import Patch
ax.legend(handles=[Patch(color='#257de0',label='correct (own exit; stop at an end)'),Patch(color='#f2c14e',label='flagged as ambiguous'),Patch(color='#e4572e',label='wrong')],
          loc='upper center',bbox_to_anchor=(0.45,-0.07),ncol=3)
ax.set_title('SNR 3: outcome per junction; bars from top: R4, R5, R5 + curvature',loc='left'); lab(ax,'a')
ax=fig.add_subplot(gs[0,1],sharey=ax)
for yy,(_,g) in zip(y,G):
    x=rel[rel.grp==g]['tube margin'].astype(float).clip(upper=60).values
    jit=(np.random.RandomState(1).rand(len(x))-0.5)*0.5
    corr=res(rel[rel.grp==g],'tube')=='correct'
    ax.scatter(x[corr],yy+jit[corr],s=4,color='#257de0',alpha=0.6,lw=0)
    ax.scatter(x[~corr],yy+jit[~corr],s=4,color='#e4572e',alpha=0.6,lw=0)
ax.axvline(10,color='#666666',lw=0.7,ls='--'); ax.text(11,-0.9,'flag < 10°',fontsize=6,color='#666666')
ax.set_xlim(-2,62); ax.set_xlabel('margin: second-best − best total cost (°, capped at 60)')
ax.tick_params(axis='y',length=0,labelleft=False); ax.spines['left'].set_visible(False)
ax.set_title('R5 margin per probe (blue: best pairing correct)',loc='left'); lab(ax,'b')
fig.savefig(R+'figR5_junction.png',bbox_inches='tight')
