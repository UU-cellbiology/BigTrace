import os as _os; ROOT=_os.path.dirname(_os.path.dirname(_os.path.abspath(__file__)))+'/'  # analysis/oneclick/
import sys; sys.path.insert(0,ROOT+'r5')
import numpy as np, pandas as pd, matplotlib
matplotlib.use('Agg'); import matplotlib.pyplot as plt
from matplotlib.patches import FancyArrowPatch
import r5lib
plt.rcParams.update({'font.family':'DejaVu Sans','font.size':8,'text.color':'#191919','savefig.dpi':200})
GREY='#d0d0d0'; OWN='#257de0'; OTH='#f47230'; RED='#e4572e'; YEL='#b8860b'
D=ROOT+'r5/full/'
P=pd.read_csv(D+'probes.csv',keep_default_na=False,na_values=['NaN']); A=pd.read_csv(D+'arms.csv',keep_default_na=False,na_values=['NaN'])
C=np.array([50.,50.])
def dirv(th): a=np.radians(th); return np.array([np.cos(a),np.sin(a)])
def perp(t): return np.array([-t[1],t[0]])
def seg(c,t,h): u=np.linspace(-h,h,200); return c+u[:,None]*t
def turn(Pc,t,n,R):
    b=np.pi/4; ph=np.linspace(-b,b,80)
    arc=np.array([Pc+R*np.sin(p)*t+R*(1-np.cos(p))*n for p in ph])
    t0=np.cos(-b)*t+np.sin(-b)*n; t1=np.cos(b)*t+np.sin(b)*n
    pre=np.array([arc[0]-u*t0 for u in np.linspace(25,0,30)]); post=np.array([arc[-1]+u*t1 for u in np.linspace(0,25,30)])
    return np.vstack([pre,arc,post])
def fils(cfg,p1,p2):
    X=np.array([1.,0.]); Y=np.array([0.,1.])
    if cfg=='contact':
        e=C-Y*p2*2; u=dirv(p1); return [seg(C,X,45), np.array([e-a*u for a in np.linspace(45,0,100)])]
    if cfg=='cross_xy': return [seg(C,X,45),seg(C,dirv(p1),45)]
    if cfg=='arcs_xy': t2=dirv(p2); return [turn(C,X,Y,p1),turn(C,t2,-perp(t2),p1)]
    if cfg=='vee': g=p2*2; u=dirv(p1); return [np.array([C-X*s for s in np.linspace(45,0,100)]), np.array([C+u*s for s in np.linspace(g,45,100)])]
def get(cfg,p1,p2,ds,snr,seed,probe):
    pr=P[(P.config==cfg)&(P.p1==p1)&(P.p2==p2)&(P.variant=='')&(P.dataset==ds)&(P.snr==snr)&(P.seed==seed)&(P.probe==probe)].iloc[0]
    aa=A[(A.config==cfg)&(A.p1==p1)&(A.p2==p2)&(A.variant=='')&(A.dataset==ds)&(A.snr==snr)&(A.seed==seed)&(A.probe==probe)]
    return pr,aa
def solve_all(L,Pp=45.0):
    ms=r5lib.matchings(len(L))
    def tot(m): return sum(Pp if j is None else r5lib.pair_cost(L[i],L[j]) for i,j in m)
    def partner(m):
        for i,j in m:
            if i==0: return -1 if j is None else j
            if j==0: return i
        return -1
    ms=sorted(ms,key=tot); b=ms[0]; s=[m for m in ms if partner(m)!=partner(b)][0]
    return b,s,tot(b),tot(s)
def names(L,pr):
    nm=['E']; ko=0; kx=0
    for a in L[1:]:
        if a['cat']=='own': nm.append('O')
        elif a['cat']=='other': kx+=1; nm.append('X%d'%kx)
        else: nm.append(a['cat'])
    return nm
def bez(ax,a,b,col,ls='-',lw=2.2):
    Lg=np.linalg.norm(b['q']-a['q'])/3
    p=[a['q'][:2],a['q'][:2]-a['d'][:2]*Lg,b['q'][:2]-b['d'][:2]*Lg,b['q'][:2]]
    t=np.linspace(0,1,60)[:,None]; c=(1-t)**3*p[0]+3*(1-t)**2*t*p[1]+3*(1-t)*t**2*p[2]+t**3*p[3]
    ax.plot(c[:,0],c[:,1],color=col,ls=ls,lw=lw,zorder=3,solid_capstyle='round')
def mtext(m,L,nm):
    parts=[]; cs=[]
    for i,j in m:
        if j is None: parts.append(nm[i]+' alone'); cs.append(45)
        else: parts.append('%s–%s'%(nm[i],nm[j])); cs.append(r5lib.pair_cost(L[i],L[j]))
    return '  ,  '.join(parts), ' + '.join('%.0f'%c for c in cs)
def panel(ax,title,cfg,p1,p2,ds,snr,seed,probe,lim,verdict,vcol,note):
    pr,aa=get(cfg,p1,p2,ds,snr,seed,probe); L=r5lib.arms_of(pr,aa); nm=names(L,pr)
    for f in fils(cfg,p1,p2): ax.plot(f[:,0],f[:,1],color=GREY,lw=8,solid_capstyle='round',zorder=1)
    b,s,tb,ts=solve_all(L)
    own_fil=pr.fil
    for i,j in s:
        if j is not None: bez(ax,L[i],L[j],'#9e9e9e',ls='--',lw=1.4)
    for i,j in b:
        if j is not None: bez(ax,L[i],L[j],vcol if 0 in (i,j) else OTH)
    for a,n in zip(L,nm):
        col=OWN if n in('E','O') else OTH
        ax.add_patch(FancyArrowPatch(a['q'][:2],a['q'][:2]+4*a['d'][:2],arrowstyle='-|>',mutation_scale=9,color=col,lw=1.6,zorder=5))
        ax.plot(*a['q'][:2],'o',color=col,ms=5,zorder=6)
        off=np.array([-a['d'][1],a['d'][0]])*3.0
        ax.text(*(a['q'][:2]+off),n,fontsize=8.5,fontweight='bold',color=col,ha='center',va='center',zorder=7)
    ax.set_aspect('equal'); ax.set_xlim(*lim[0]); ax.set_ylim(*lim[1]); ax.axis('off')
    ax.set_title(title,loc='left',fontsize=8.2,fontweight='bold')
    ax.plot([lim[0][1]-12,lim[0][1]-2],[lim[1][0]+2]*2,color='#666666',lw=1.2); ax.text(lim[0][1]-7,lim[1][0]+3.2,'5 SDs',fontsize=6,ha='center',color='#666666')
    t1,c1=mtext(b,L,nm); t2,c2=mtext(s,L,nm)
    ax.text(0.0,-0.02,'✓ '+t1+'   = '+c1+' = %.0f°'%tb,transform=ax.transAxes,fontsize=6.9,fontweight='bold',va='top')
    ax.text(0.0,-0.10,'    '+t2+'   = '+c2+' = %.0f°  (dashed)'%ts,transform=ax.transAxes,fontsize=6.6,color='#555555',va='top')
    mg=ts-tb
    if mg<10: verdict,vcol='flagged as ambiguous (margin %.0f°)\nwithout the flag it would %s'%(mg,verdict),YEL
    else: verdict=verdict+'  (margin %.0f°)'%mg
    ax.text(0.0,-0.19,verdict,transform=ax.transAxes,fontsize=7.2,fontweight='bold',color=vcol,va='top')
    ax.text(0.0,-0.33,note,transform=ax.transAxes,fontsize=6.6,va='top')
    return pr
fig,axs=plt.subplots(2,3,figsize=(11.8,9.6)); axs=axs.ravel()
panel(axs[0],'A  Contact at 15°, the filament that passes (A, noise-free)','contact',15.0,0.0,'A',0.0,1,0,((14,80),(30,62)),'stop',YEL,
      'E and the ending filament\'s arm X1 come from the same\nside, 15° apart, and there is one exit O: from the arms,\neither filament could be the one that continues.')
panel(axs[1],'B  The same contact, the filament that ends (A, SNR 3)','contact',15.0,0.0,'A',3.0,2,2,((14,80),(30,62)),'continue onto the other filament',RED,
      'The mirror image of A: E turning 15° onto X1 costs 6°,\nas much as X2–X1, the passing filament itself (6° with\nnoise), so stopping and continuing tie.')
panel(axs[2],'C  Crossing at 15° (A, SNR 3)','cross_xy',15.0,0.0,'A',3.0,1,3,((14,86),(30,66)),'stop',YEL,
      'The trigger fired 3 SDs after the click, so the tube\nreaches behind the start of the trace and finds the own\nfilament again ("back"); O pairs with it and E is left alone.')
panel(axs[3],'D  Bending crossing, radius 2 SDs, 30° (A, noise-free)','arcs_xy',4.0,30.0,'A',0.0,1,0,((20,82),(28,82)),'wrong: continues onto the other filament',RED,
      'Both filaments turn by 90° inside the junction.\nThe arms are explained better by straight\ncontinuations; the margin is large.')
panel(axs[4],'E  End to end, 60° kink, 1 SD apart (A, SNR 3)','vee',60.0,1.0,'A',3.0,1,0,((14,80),(36,80)),'wrong: continues onto the other filament',RED,
      'One foreign arm only: pairing E with it costs half\nthe kink, leaving both alone 2 × 45°.')
ax=axs[5]; ax.axis('off'); ax.set_title('Real probes from the R5 run',loc='left',fontsize=8.2,fontweight='bold')
ax.text(0,0.95,('Grey bands: the true filaments. Blue: the own filament\'s\n'
 'arms, E (the entry at the trigger point) and O (its exit).\n'
 'Orange: the other filament\'s arms as found on the tube\n'
 'around the merged stretch. Solid: the pairing chosen;\n'
 'dashed: the best pairing that gives E another partner\n'
 '(or leaves it alone). Costs are the R4/R5 pair costs.\n\n'
 'Not drawn: most end-to-end kinks at 30–60°. There the\n'
 'trigger fires only at the far end of the other filament,\n'
 'about 20 SDs after the trace turned onto it: too late.\n\n'
 '"back": the own filament behind the event (C).'),transform=ax.transAxes,fontsize=7,va='top')
plt.tight_layout(h_pad=7.5,w_pad=1.0)
fig.savefig(ROOT+'explain/joint_failures_real.png',bbox_inches='tight')
