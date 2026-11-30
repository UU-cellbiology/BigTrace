import numpy as np, matplotlib
matplotlib.use('Agg'); import matplotlib.pyplot as plt
from matplotlib.patches import FancyArrowPatch
plt.rcParams.update({'font.family':'DejaVu Sans','font.size':8,'savefig.dpi':200})
SD=2.0
def seg_img(segs,ext=(-30,30,-20,40),h=0.25):
    x=np.arange(ext[0],ext[1],h); y=np.arange(ext[2],ext[3],h); X,Y=np.meshgrid(x,y); I=np.zeros_like(X)
    for a,b in segs:
        a=np.array(a,float); b=np.array(b,float); d=b-a; L=np.linalg.norm(d); u=d/L
        t=np.clip(((X-a[0])*u[0]+(Y-a[1])*u[1]),0,L); px=a[0]+t*u[0]; py=a[1]+t*u[1]
        I=np.maximum(I,np.exp(-((X-px)**2+(Y-py)**2)/(2*SD**2)))
    return I,ext
fig,axs=plt.subplots(1,4,figsize=(11,3.6))
cases=[(30,0),(60,0),(90,0),(60,1)]
for ax,(phi,g) in zip(axs,cases):
    u=np.array([np.cos(np.radians(phi)),np.sin(np.radians(phi))])
    gap=g*SD
    segs=[((-30,0),(0,0)),(tuple(u*gap),tuple(u*45))]
    I,ext=seg_img(segs)
    ax.imshow(I,origin='lower',extent=ext,cmap='gray_r',vmin=0,vmax=1.4)
    # filament 1 click and expected stop
    ax.plot(-24,0,'o',color='#257de0',ms=6); ax.text(-24,-4.5,'click',color='#257de0',ha='center',fontsize=7)
    ax.add_patch(FancyArrowPatch((-24,0),(-3,0),arrowstyle='-|>',mutation_scale=9,color='#257de0',lw=1.8))
    ax.plot(0,0,marker='x',color='#257de0',ms=9,mew=2.2)
    # what the tracer does
    p=[(-3,0),(0,0)]+[tuple(u*s) for s in np.linspace(gap if gap>0 else 1,26,12)]
    p=np.array(p); ax.plot(p[:,0],p[:,1]+0.0,color='#e4572e',lw=1.6,ls='--')
    ax.add_patch(FancyArrowPatch(tuple(u*22),tuple(u*28),arrowstyle='-|>',mutation_scale=9,color='#e4572e',lw=1.6))
    ax.set_xlim(-30,30); ax.set_ylim(-12,38); ax.set_aspect('equal'); ax.set_xticks([]); ax.set_yticks([])
    for s in ax.spines.values(): s.set_visible(False)
    ax.set_title('kink %d°%s'%(phi,', ends 1 SD apart' if g else ', ends touching'),fontsize=8,loc='left')
    ax.plot([16,26],[-9,-9],color='#666666',lw=1.2); ax.text(21,-11.5,'5 SDs',fontsize=6,ha='center',color='#666666')
fig.text(0.01,0.02,'Blue: the trace from the click should stop at the end of its own filament (×). Red dashed: what the tracer does instead — it goes round the kink and continues on the second filament.',fontsize=7.5)
plt.tight_layout(rect=(0,0.05,1,1))
fig.savefig('end_to_end.png',bbox_inches='tight')
