import os as _os; ROOT=_os.path.dirname(_os.path.dirname(_os.path.abspath(__file__)))+'/'  # analysis/oneclick/
exec(open(ROOT+'explain/joint.py').read().split('fig,axs=plt.subplots')[0])
YEL='#f2c14e'; RED='#e4572e'
def best_and_margin(arms):
    ms=sorted(matchings(len(arms)),key=lambda m:total(arms,m))
    b=ms[0]; pe=lambda m:[ (j if i==0 else i) for i,j in m if i==0 or j==0][0] if any(i==0 or j==0 for i,j in m) else -1
    def partner(m):
        for i,j in m:
            if i==0: return -1 if j is None else j
            if j==0: return i
        return -1
    pb=partner(b); sec=[m for m in ms if partner(m)!=pb][0]
    return b,sec,total(arms,sec)-total(arms,b)
def draw_pairs(ax,arms,m,col_fn,ls='-',lw=2.2):
    for i,j in m:
        if j is not None: bez(ax,arms[i],arms[j],col_fn(i,j),ls=ls,lw=lw)
def verdict(ax,x,y,txt,col):
    ax.text(x,y,txt,fontsize=7.2,fontweight='bold',color=col,ha='left',va='center')
fig,axs=plt.subplots(2,3,figsize=(11.5,8.4)); axs=axs.ravel()
c15,s15=np.cos(np.radians(15)),np.sin(np.radians(15))
# A: shallow contact, passing filament
ax=axs[0]; setup(ax,'A  Contact at 15°: the filament that passes',((-13,9),(-17,6)))
fil(ax,[(-13,0),(9,0)]); fil(ax,[(0,0),(10*c15,-10*s15)])
E=arm('E',(-10,0),(-1,0),OWN); O=arm('O',(-0,0),(1,0),OWN); O['q']=np.array([6.,0.]); Y=arm('Y',(6*c15,-6*s15),(c15,-s15),OTH)
arms=[E,O,Y]; b,sec,mg=best_and_margin(arms)
opts(ax,arms,[[('E','O'),('Y',None)],[('E',None),('O','Y')]],-12.5,-6.5)
draw_pairs(ax,arms,b,lambda i,j:OWN)
for A_,o in zip(arms,[(0,1),(0,1),(0,-1.1)]): draw_arm(ax,A_,o)
verdict(ax,-12.5,-12.2,'margin %.0f° < 10° → flagged'%mg,'#b8860b')
ax.text(-12.5,-14.2,'From the arms alone: "Y ends here and O continues E"\nis almost as good as "E ends here and O continues Y".',fontsize=6.6,va='center')
# B: shallow contact, ending filament
ax=axs[1]; setup(ax,'B  The same contact: the filament that ends',((-13,9),(-17,6)))
fil(ax,[(-13,0),(9,0)]); fil(ax,[(0,0),(10*c15,-10*s15)])
E=arm('E',(10*c15,-10*s15),(c15,-s15),OWN); X1=arm('X1',(-6,0),(-1,0),OTH); X2=arm('X2',(6,0),(1,0),OTH)
arms=[E,X1,X2]; b,sec,mg=best_and_margin(arms)
opts(ax,arms,[[('E',None),('X1','X2')],[('E','X1'),('X2',None)]],-12.5,-6.5)
draw_pairs(ax,arms,b,lambda i,j:OTH)
for A_,o in zip(arms,[(0,-1.1),(0,1),(0,1)]): draw_arm(ax,A_,o)
verdict(ax,-12.5,-12.2,'margin %.0f° < 10° → flagged'%mg,'#b8860b')
ax.text(-12.5,-14.2,'The ending filament could as well be the one\nthat continues: the two arms on the right differ by 15°.',fontsize=6.6,va='center')
# C: shallow crossing with the entry pulled by the merge
ax=axs[2]; setup(ax,'C  Crossing at 15°, entry heading pulled by the merge',((-14,9),(-17,6)))
fil(ax,[(-14,0),(9,0)]); fil(ax,[(-12*c15,-12*s15),(9*c15,9*s15)])
tilt=np.radians(7)
E=arm('E',(-11,0),(-np.cos(tilt),-np.sin(tilt)),OWN); O=arm('O',(7,0),(1,0),OWN)
X1=arm('X1',(-7*c15,-7*s15),(-c15,-s15),OTH); X2=arm('X2',(7*c15,7*s15),(c15,s15),OTH)
arms=[E,O,X1,X2]; b,sec,mg=best_and_margin(arms)
opts(ax,arms,[[('E','O'),('X1','X2')],[('E','X2'),('X1','O')]],-13.5,-6.5)
draw_pairs(ax,arms,b,lambda i,j:OWN if 0 in (i,j) else OTH)
for A_,o in zip(arms,[(0,1),(0,-1),(0,-1),(0,1)]): draw_arm(ax,A_,o)
E0=arm('E',(-11,0),(-1,0),OWN); _,_,mg0=best_and_margin([E0,O,X1,X2])
verdict(ax,-13.5,-12.2,'margin %.0f° < 10° → flagged  (unbiased heading: %.0f°)'%(mg,mg0),'#b8860b')
ax.text(-13.5,-14.2,'At the trigger the trace already leans 7° towards the other\nfilament (seen in the data), which brings the swap close.',fontsize=6.6,va='center')
# D: bending crossing
ax=axs[3]; setup(ax,'D  Bending crossing: both filaments turn 90°',((-13,10),(-16,10)))
Rr=3.0
th=np.linspace(-np.pi/4,np.pi/4,50)
# filament 1: along +x then turns to +y (centre (0,R)); filament 2: along +y then turns to +x (centre (R,0)) -- both through the origin
a1=np.c_[Rr*np.sin(th+np.pi/4)-Rr*np.sin(np.pi/4), Rr-Rr*np.cos(th+np.pi/4)-(Rr-Rr*np.cos(np.pi/4))]
def turnpath(t,n):
    t=np.array(t,float); n=np.array(n,float); pts=[]
    for u in np.linspace(-12,0,30): pts.append(-Rr*np.sin(np.pi/4)*t+Rr*(1-np.cos(np.pi/4))*n+u*(t*np.cos(-np.pi/4)+n*np.sin(-np.pi/4)) if False else None)
    return None
def arcpath(t,n):
    t=np.array(t,float); n=np.array(n,float)
    ph=np.linspace(-np.pi/4,np.pi/4,60)
    arcp=np.array([Rr*np.sin(p)*t+Rr*(1-np.cos(p))*n for p in ph])
    t0=np.cos(-np.pi/4)*t+np.sin(-np.pi/4)*n; t1=np.cos(np.pi/4)*t+np.sin(np.pi/4)*n
    pre=np.array([arcp[0]-u*t0 for u in np.linspace(12,0,20)]); post=np.array([arcp[-1]+u*t1 for u in np.linspace(0,12,20)])
    return np.vstack([pre,arcp,post]),arcp[0],t0,arcp[-1],t1
P1,a10,t10,a11,t11=arcpath((1,0),(0,1))
P2,a20,t20,a21,t21=arcpath((0,1),(1,0))
fil(ax,P1); fil(ax,P2)
E=arm('E',a10-7*t10,-t10,OWN); O=arm('O',a11+5*t11,t11,OWN); Xi=arm('X1',a20-5*t20,-t20,OTH); Xo=arm('X2',a21+5*t21,t21,OTH)
arms=[E,O,Xi,Xo]; b,sec,mg=best_and_margin(arms)
opts(ax,arms,[[('E','X2'),('X1','O')],[('E','O'),('X1','X2')]],-12.5,-9.5)
draw_pairs(ax,arms,b,lambda i,j:RED)
for A_,o in zip(arms,[(-1,0.8),(1,0.6),(1.2,0),(0.6,-1)]): draw_arm(ax,A_,o)
verdict(ax,-12.5,-15,'wrong, margin %.0f°: straight through is cheaper'%mg,RED)
# E: end to end, other arm found
ax=axs[4]; setup(ax,'E  End to end, 60° kink: the other arm is found',((-13,10),(-16,9)))
c60,s60=np.cos(np.radians(60)),np.sin(np.radians(60))
fil(ax,[(-13,0),(0,0)]); fil(ax,[(0,0),(10*c60,10*s60)])
E=arm('E',(-9,0),(-1,0),OWN); X=arm('X',(6*c60,6*s60),(c60,s60),OTH)
arms=[E,X]; b,sec,mg=best_and_margin(arms)
opts(ax,arms,[[('E','X')],[('E',None),('X',None)]],-12.5,-5.5)
draw_pairs(ax,arms,b,lambda i,j:RED)
for A_,o in zip(arms,[(0,1),(1.1,0)]): draw_arm(ax,A_,o)
verdict(ax,-12.5,-11.5,'wrong: continues onto the other filament (margin %.0f°)'%mg,RED)
ax.text(-12.5,-13.6,'With two arms, pairing them (half the kink) always beats\nleaving both alone (2 × 45°), whatever the kink.',fontsize=6.6,va='center')
# F: what would be needed
ax=axs[5]; ax.axis('off'); ax.set_title('F  What each case lacks',loc='left',fontsize=8.2,fontweight='bold')
txt=('A, B  Shallow contacts. The arms of the passing filament and of the\n'
     '         ending one differ by the contact angle only. Which filament ends\n'
     '         is decided inside the junction; flagging is the honest answer.\n\n'
     'C      Shallow crossings. The trigger fires inside the start of the\n'
     '         merge, so the entry heading is already biased. A heading taken\n'
     '         further back would restore the margin (not tested yet).\n\n'
     'D      Bending crossings. Both filaments turn where they cross;\n'
     '         two straight filaments explain the arms better. The prior of\n'
     '         smooth direction is wrong here: no rule on the arms can tell.\n\n'
     'E      End-to-end kinks. One foreign arm only, so nothing competes\n'
     '         with it. A limit on how sharp a pairing may turn (a kink of\n'
     '         60° costs 30°) would stop these, at the price of tight bends.')
ax.text(0.0,0.95,txt,transform=ax.transAxes,fontsize=7,va='top',family='DejaVu Sans')
plt.tight_layout(h_pad=2.0,w_pad=1.0)
fig.savefig(ROOT+'explain/joint_failures.png',bbox_inches='tight')
