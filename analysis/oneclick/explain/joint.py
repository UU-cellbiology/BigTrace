import os as _os; ROOT=_os.path.dirname(_os.path.dirname(_os.path.abspath(__file__)))+'/'  # analysis/oneclick/
import numpy as np, itertools, matplotlib
matplotlib.use('Agg'); import matplotlib.pyplot as plt
from matplotlib.patches import FancyArrowPatch, Arc
plt.rcParams.update({'font.family':'DejaVu Sans','font.size':8,'axes.titlesize':8,'text.color':'#191919','savefig.dpi':200})
GREY='#d0d0d0'; OWN='#257de0'; OTH='#f47230'; ALT='#9e9e9e'
def U(v): v=np.asarray(v,float); return v/np.linalg.norm(v)
def ang(a,b): return np.degrees(np.arccos(np.clip(np.dot(U(a),U(b)),-1,1)))
def cost(A,B):
    u=B['q']-A['q']; return 0.5*(ang(-A['d'],u)+ang(B['d'],u))
def arm(name,q,d,col): return dict(name=name,q=np.array(q,float),d=U(d),col=col)
P=45
def matchings(n):
    def rec(free):
        if not free: yield []; return
        i=free[0]; rest=free[1:]
        for m in rec(rest): yield [(i,None)]+m
        for j in rest:
            for m in rec([k for k in rest if k!=j]): yield [(i,j)]+m
    return list(rec(list(range(n))))
def total(arms,m): return sum(P if j is None else cost(arms[i],arms[j]) for i,j in m)
def bez(ax,A,B,col,ls='-',lw=2.2,alpha=1):
    L=np.linalg.norm(B['q']-A['q'])/3
    p=[A['q'],A['q']-A['d']*L,B['q']-B['d']*L*-1*-1 if False else B['q']-(-B['d'])*-L,B['q']]
    p=[A['q'],A['q']-A['d']*L,B['q']+(-B['d'])*L*-1*-1,B['q']]
    p[2]=B['q']-B['d']*-L*-1  # control point behind B, i.e. q_b - d_b*L
    p[2]=B['q']-B['d']*L
    t=np.linspace(0,1,60)[:,None]
    c=(1-t)**3*p[0]+3*(1-t)**2*t*p[1]+3*(1-t)*t**2*p[2]+t**3*p[3]
    ax.plot(c[:,0],c[:,1],color=col,ls=ls,lw=lw,alpha=alpha,solid_capstyle='round',zorder=3)
def draw_arm(ax,A,label_off=(0,0)):
    ax.add_patch(FancyArrowPatch(A['q'],A['q']+2.2*A['d'],arrowstyle='-|>',mutation_scale=9,color=A['col'],lw=1.6,zorder=5))
    ax.plot(*A['q'],'o',color=A['col'],ms=5,zorder=6)
    ax.text(A['q'][0]+label_off[0],A['q'][1]+label_off[1],A['name'],fontsize=8.5,fontweight='bold',color=A['col'],ha='center',va='center',zorder=7)
def fil(ax,pts,w=9):
    pts=np.array(pts); ax.plot(pts[:,0],pts[:,1],color=GREY,lw=w,solid_capstyle='round',zorder=1)
def setup(ax,title,lim):
    ax.set_aspect('equal'); ax.set_xlim(*lim[0]); ax.set_ylim(*lim[1]); ax.axis('off'); ax.set_title(title,loc='left',fontsize=8.2,fontweight='bold')
def opts(ax,arms,lst,x0,y0,dy=2.1):
    """lst: list of matchings (by arm names); first = chosen"""
    idx={a['name']:k for k,a in enumerate(arms)}
    for k,m in enumerate(lst):
        mm=[(idx[i],None if j is None else idx[j]) for i,j in m]
        parts=[('%s alone'%i) if j is None else '%s–%s'%(i,j) for i,j in m]
        detail=' + '.join(('45' if b is None else '%.0f'%cost(arms[a],arms[b])) for a,b in mm)
        ax.text(x0,y0-k*dy,('✓ ' if k==0 else '    ')+'  ,  '.join(parts),fontsize=6.8,ha='left',va='center',fontweight='bold' if k==0 else 'normal',color='#191919' if k==0 else '#555555')
        ax.text(x0,y0-k*dy-0.85,'      = %s = %.0f°'%(detail,total(arms,mm)),fontsize=6.3,ha='left',va='center',color='#555555')
    best=min(matchings(len(arms)),key=lambda m:total(arms,m))
    return best
def options(ax,arms,show,x0,y0,dy=1.55):
    """list options sorted by total cost; draw the best solid"""
    ms=sorted(matchings(len(arms)),key=lambda m:total(arms,m))
    lines=[]
    for m in ms[:show]:
        parts=[]
        for i,j in m:
            parts.append(('%s alone'%arms[i]['name']) if j is None else '%s–%s'%(arms[i]['name'],arms[j]['name']))
        detail=' + '.join(('45' if j is None else '%.0f'%cost(arms[i],arms[j])) for i,j in m)
        lines.append(('  ,  '.join(parts),detail,total(arms,m)))
    for k,(t,d,tot) in enumerate(lines):
        ax.text(x0,y0-k*dy,('✓ ' if k==0 else '    ')+t,fontsize=6.8,ha='left',va='center',fontweight='bold' if k==0 else 'normal',color='#191919' if k==0 else '#555555')
        ax.text(x0,y0-k*dy-0.7,'      = %s = %.0f°'%(d,tot),fontsize=6.3,ha='left',va='center',color='#555555')
    return ms[0]
fig,axs=plt.subplots(2,3,figsize=(11.5,8.2)); axs=axs.ravel()
# --- A: the cost of joining two arms
ax=axs[0]; setup(ax,'A  The cost of joining two arms a and b',((-7,9),(-7,7)))
a=arm('a',(-5,-2),(-1,-0.25),OWN); b=arm('b',(5,1.5),(0.8,0.6),OWN)
bez(ax,a,b,OWN,lw=1.2,alpha=0.35)
ax.annotate('',xy=b['q'],xytext=a['q'],arrowprops=dict(arrowstyle='-|>',color='#555555',lw=1,ls='--'))
ax.text(0,-1.3,'u (chord)',fontsize=7,color='#555555',ha='center')
draw_arm(ax,a,(0,0.9)); draw_arm(ax,b,(0,-0.9))
ax.add_patch(FancyArrowPatch(a['q'],a['q']-2.2*a['d'],arrowstyle='-|>',mutation_scale=8,color=OWN,lw=1,ls=':',zorder=4))
ax.text(a['q'][0]+1.2,a['q'][1]-0.7,'α',fontsize=9,color='#191919'); ax.text(b['q'][0]-0.2,b['q'][1]+0.9,'β',fontsize=9,color='#191919')
ax.text(-6.8,-4.3,'Each arm: a position q and a direction d pointing\naway from the junction.\n\ncost(a, b) = ½ (α + β)\nα = angle between −d_a and the chord u\nβ = angle between d_b and u\n\nstraight through: 0      a turn by θ: ≈ θ/2\nan arm left alone: P = 45°',fontsize=6.8,va='top')
ax.text(-6.8,6.4,'here: α = %.0f°, β = %.0f°, cost = %.0f°'%(ang(-a['d'],b['q']-a['q']),ang(b['d'],b['q']-a['q']),cost(a,b)),fontsize=7,va='top')
# --- B: crossing
ax=axs[1]; setup(ax,'B  Crossing at 90°',((-12,9),(-15,8)))
fil(ax,[(-12,0),(9,0)]); fil(ax,[(0,-8),(0,8)])
ax.plot(-2,0,marker='o',ms=0)
E=arm('E',(-10,0),(-1,0),OWN); O=arm('O',(6,0),(1,0),OWN); X1=arm('X1',(0,6),(0,1),OTH); X2=arm('X2',(0,-6),(0,-1),OTH)
arms=[E,O,X1,X2]; best=opts(ax,arms,[[('E','O'),('X1','X2')],[('E','X1'),('O','X2')],[('E','X2'),('O','X1')]],-11.5,-9.3)
for i,j in best:
    if j is not None: bez(ax,arms[i],arms[j],arms[i]['col'])
for A_,o in zip(arms,[(0,1),(0,1),(1.1,0),(1.1,0)]): draw_arm(ax,A_,o)
ax.text(-10,1.6,'trigger point',fontsize=6,color='#666666',ha='center')
# --- C: T contact, ending filament
ax=axs[2]; setup(ax,'C  T/Y contact: the filament that ends',((-10,10),(-17,6)))
fil(ax,[(-10,0),(10,0)]); fil(ax,[(0,0),(-5,-8.66)])
E=arm('E',(-5,-8.66),(-0.5,-0.866),OWN); X1=arm('X1',(-6,0),(-1,0),OTH); X2=arm('X2',(6,0),(1,0),OTH)
arms=[E,X1,X2]; best=opts(ax,arms,[[('E',None),('X1','X2')],[('E','X2'),('X1',None)],[('E','X1'),('X2',None)]],-9.5,-10.8)
for i,j in best:
    if j is not None: bez(ax,arms[i],arms[j],arms[i]['col'])
for A_,o in zip(arms,[(1.1,0),(0,1),(0,1)]): draw_arm(ax,A_,o)
ax.text(0,3.8,'E is left alone → the trace stops',fontsize=7,ha='center',color=OWN,fontweight='bold')
# --- D: T contact, passing filament
ax=axs[3]; setup(ax,'D  The same contact: the filament that passes',((-12,9),(-17,6)))
fil(ax,[(-12,0),(9,0)]); fil(ax,[(0,0),(-5,-8.66)])
E=arm('E',(-10,0),(-1,0),OWN); O=arm('O',(6,0),(1,0),OWN); Y=arm('Y',(-3,-5.2),(-0.5,-0.866),OTH)
arms=[E,O,Y]; best=opts(ax,arms,[[('E','O'),('Y',None)],[('E',None),('O','Y')],[('E','Y'),('O',None)]],-11.5,-10.3)
for i,j in best:
    if j is not None: bez(ax,arms[i],arms[j],arms[i]['col'])
for A_,o in zip(arms,[(0,1),(0,1),(1.1,0.3)]): draw_arm(ax,A_,o)
ax.text(-1,3.8,'E pairs with O → continues on its own filament',fontsize=7,ha='center',color=OWN,fontweight='bold')
# --- E: V bundle, arms as found now
ta=np.tan(np.radians(20)); c20,s20=np.cos(np.radians(20)),np.sin(np.radians(20))
def bundle_fils(ax):
    fil(ax,[(-17,0),(15,0)])
    xs=np.linspace(-17,15,200); ys=[(x+7.5)*ta if x<-7.5 else (-(x-7.5)*ta if x>7.5 else 0) for x in xs]
    fil(ax,np.c_[xs,np.array(ys)-0.0]*[1,1],w=9)
ax=axs[4]; setup(ax,'E  V-shaped bundle (20°): the arms found now',((-17,15),(-14,5)))
bundle_fils(ax)
E=arm('E',(-14.5,-7*ta),(-c20,-s20),OWN); So=arm('S_out',(12.5,0),(1,0),OTH); Jo=arm('J_out',(12.5,-5*ta),(c20,-s20),OWN)
arms=[E,So,Jo]; best=opts(ax,arms,[[('E','S_out'),('J_out',None)],[('E','J_out'),('S_out',None)]],-16,-5.0,dy=2.4)
for i,j in best:
    if j is not None: bez(ax,arms[i],arms[j],OTH)
for A_,o in zip(arms,[(0,1),(0,1),(0,-1)]): draw_arm(ax,A_,o)
ax.text(-1,2.2,'shared stretch, 15 SDs',fontsize=6.5,ha='center',color='#666666')
ax.text(-1,-12.6,'The other filament\'s incoming arm is not among the arms,\nso joint = "which exit continues E best": the wrong one.',fontsize=6.6,ha='center',color='#191919')
# --- F: V bundle with S_in
ax=axs[5]; setup(ax,'F  Same bundle + the other filament\'s incoming arm',((-17,15),(-14,5)))
bundle_fils(ax)
Si=arm('S_in',(-14.5,0),(-1,0),OTH)
arms=[E,So,Jo,Si]
ms=sorted(matchings(4),key=lambda m:total(arms,m))
right=[m for m in ms if (0,2) in m or (2,0) in m][0]; swap=[m for m in ms if (0,1) in m][0]
for i,j in swap:
    if j is not None: bez(ax,arms[i],arms[j],ALT,ls='--',lw=1.6)
for i,j in right:
    if j is not None: bez(ax,arms[i],arms[j],arms[i]['col'] if arms[i]['name'] in('E','J_out') else OTH,lw=2.2)
for A_,o in zip(arms,[(0,-1),(0,1),(0,-1),(0,1)]): draw_arm(ax,A_,o)
ax.text(-16,-7.2,'correct:  E–J_out + S_in–S_out = %.0f + %.0f = %.0f°'%(cost(E,Jo),cost(Si,So),total(arms,right)),fontsize=6.8,fontweight='bold')
ax.text(-16,-9.4,'swapped:  E–S_out + S_in–J_out = %.0f + %.0f = %.0f°   (dashed)'%(cost(E,So),cost(Si,Jo),total(arms,swap)),fontsize=6.8,color='#555555')
ax.text(-16,-12.0,'Both interpretations cost the same: the image cannot tell them\napart → flag as ambiguous (stop or ask) instead of guessing.',fontsize=6.6)
plt.tight_layout(h_pad=2.0,w_pad=1.0)
fig.savefig(ROOT+'explain/joint_assignment.png',bbox_inches='tight')
