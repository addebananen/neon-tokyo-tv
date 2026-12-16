"""Numpy twin of the Deep Blue tide shaders (FS_MOTES + FS_TIDE in launcher/glass/NeonGlassRenderer.kt):
tune the looks here, then export them for the app from tools/video:
    python3 -c "import tide; tide.export('../../app/src/os/assets/tide/looks.json')"
Preview: python3 tide.py still.png sheet.jpg ; python3 tide_cycle.py out.mp4 (the day and seasons in 26 s).

Two passes, as on the box:
  motes (half size): plankton, snow, petals and the neon rim's glow, one channel each
  tide (full size): the film's own brightness, coloured by the look, then the motes laid on
"""
import numpy as np, cv2, sys
def hexc(h): h=h.lstrip('#'); return np.array([int(h[i:i+2],16) for i in (0,2,4)],np.float32)/255
def smooth(a,b,x): t=np.clip((x-a)/(b-a),0,1); return t*t*(3-2*t)
# --- OKLab, for blending colours between looks (done once a second on the CPU in the app)
def _lin(c): c=np.asarray(c,np.float64); return np.where(c<=.04045,c/12.92,((c+.055)/1.055)**2.4)
def _srgb(c): return np.where(c<=.0031308,c*12.92,1.055*np.power(np.maximum(c,0),1/2.4)-.055)
def to_ok(c):
    r,g,b=_lin(c); l=.4122214708*r+.5363325363*g+.0514459929*b; m=.2119034982*r+.6806995451*g+.1073969566*b; s=.0883024619*r+.2817188376*g+.6299787005*b
    l,m,s=np.cbrt([l,m,s]); return np.array([.2104542553*l+.7936177850*m-.0040720468*s,1.9779984951*l-2.4285922050*m+.4505937099*s,.0259040371*l+.7827717662*m-.8086757660*s])
def from_ok(o):
    L,a,b=o; l=(L+.3963377774*a+.2158037573*b)**3; m=(L-.1055613458*a-.0638541728*b)**3; s=(L-.0894841775*a-1.2914855480*b)**3
    return np.clip(_srgb(np.array([4.0767416621*l-3.3077115913*m+.2309699292*s,-1.2684380046*l+2.6097574011*m-.3413193965*s,-.0041960863*l-.7034186147*m+1.7076147010*s])),0,1).astype(np.float32)

# S shadow, M middle, X bridge (high middle: keeps blue -> warm from going through grey), Hh highlight,
# sun (where the light falls), rim (the neon edge on dark shapes)
COLS=('S','M','X','Hh','sun','rim')
# rays: the light's contrast inside the lit water (>1 narrower, dimmer rays; <1 broader, stronger)
# side: light leaning to the right (+) or left (-), as if the sun were low on that side
# sil: silhouettes in the lit water darkened (0..1), so the girl and the fish stay inked against warm light
NUMS=('burn','sunAmt','rimAmt','deep','expo','gamma','keep','sat','plankton','snow','petals','mix','rays','side','sil')
BASE=dict(burn=.45,gamma=1.0,keep=.15,sat=1.0,plankton=0,snow=0,petals=0,mix=1.0,rays=1.0,side=0.0,sil=0.0)
LOOKS={
 # day is the film as made (mix 0); its colours are the film's own, so a look melting into day
 # passes through the film's blues rather than through grey, and the film takes over at the very end
 'day':    dict(S='#04263F',M='#0F6E96',X='#5CC8DA',Hh='#D8FFFF',sun='#E8FFFF',rim='#7FE8FF',sunAmt=.3,rimAmt=0,deep=.8,expo=1,keep=.5,mix=0.0),
 'night':  dict(S='#010512',M='#06184A',X='#1E3E8C',Hh='#3B5FB0',sun='#9FB8F0',rim='#FF2FD0',sil=.3,sunAmt=.6,rimAmt=.5,deep=.45,expo=.7,gamma=1.35,keep=.0,plankton=1,burn=.05,sat=1.1,rays=1.6),
 'predawn':dict(S='#0A0F33',M='#262A6E',X='#6E62C8',Hh='#C9B8FF',sun='#D8CCFF',rim='#8C6CFF',sunAmt=.45,rimAmt=.45,deep=.5,expo=.8,gamma=1.15,keep=.05,plankton=.35,sat=1.2,rays=1.35,side=-.5,sil=.3),
 'dawn':   dict(S='#0B1636',M='#3F6F9E',X='#C89AA8',Hh='#FFE1C8',sun='#FFD2B4',rim='#FFA0B8',sunAmt=.55,rimAmt=.35,deep=.62,expo=1.0,keep=.12,rays=.9,side=-.7,sil=.7),
 'golden': dict(S='#081A33',M='#1F4FB8',X='#F2708E',Hh='#FFD9A8',sun='#FFC47A',rim='#FF6A3D',sunAmt=.55,rimAmt=.4,deep=.5,expo=1.0,keep=.05,sat=1.05,rays=.85,side=.6,sil=.7),
 'dusk':   dict(S='#08051A',M='#33296A',X='#B0508E',Hh='#FFB8CC',sun='#FF9AB8',rim='#FF5FA2',sunAmt=.55,rimAmt=.5,deep=.5,expo=.86,gamma=1.1,keep=.08,plankton=.25,rays=1.15,side=.6,sil=.5),
 'winter': dict(S='#0B2A4A',M='#3A6A8A',X='#9CC8DE',Hh='#EAF6FF',sun='#F4FBFF',rim='#CFF6FF',sunAmt=.45,rimAmt=.35,deep=.6,expo=.95,keep=.08,sat=.9,snow=1,rays=1.1),
 'sakura': dict(S='#0E0A26',M='#2E2C78',X='#C98FC0',Hh='#FFE3EE',sun='#FFE0EC',rim='#FF9EC4',sunAmt=.5,rimAmt=.4,deep=.4,expo=.97,keep=.04,petals=1,sil=.7),
}
def params(name):
    p=dict(BASE); p.update(LOOKS[name]); return p
def mixof(ma,mb,f):
    """How much of the relight shows between two looks: into the film as made only at the very end."""
    if ma==mb: return ma
    if mb==0: return ma*(1-smooth(.85,1.0,f))
    if ma==0: return mb*smooth(0.0,.15,f)
    return ma*(1-f)+mb*f
def blend(a,b,f):
    """Two looks' parameters mixed: colours in OKLab, numbers straight."""
    out={}
    for k in NUMS: out[k]=a[k]*(1-f)+b[k]*f
    out['mix']=mixof(a['mix'],b['mix'],f)
    for k in COLS: out[k]=from_ok(to_ok(hexc(a[k]))*(1-f)+to_ok(hexc(b[k]))*f)
    return out
def resolve(p):
    q=dict(p)
    for k in COLS:
        if isinstance(q[k],str): q[k]=hexc(q[k])
    return q
def down(img,f):
    h,w=img.shape[:2]; return cv2.resize(img,(max(1,w//f),max(1,h//f)),interpolation=cv2.INTER_AREA)
def up(img,w,h): return cv2.resize(img,(w,h),interpolation=cv2.INTER_LINEAR)
def lum(c): return c[...,0]*.299+c[...,1]*.587+c[...,2]*.114
def fract(x): return x-np.floor(x)
def hash2(ix,iy,k): return fract(np.sin(ix*127.1+np.mod(iy,256.)*311.7+k*74.7)*43758.5453)

def motes(u,v,t,a,n,r,speed,amp,dens,sway=0.0,hz=.3,size_var=0.0,blur=0.0,pulse=0.0,petal=False,spin=0.0,jit=.4,drift=0.0,tip=None,tail=.25,flash=0.0):
    """Soft motes on a grid of cells, n cells high; each cell has at most one, and a pixel looks at
    the 2x2 cells nearest it, so a mote may reach half a cell past its own. r in cells; speed in
    cells a second (+ sinks, - rises); sway in cells; pulse: a glow that comes and goes (seconds)."""
    x=u*n*a-t*drift; y=v*n-t*speed
    total=0
    for ox in (0,1):
        for oy in (0,1):
            ix=np.floor(x-.5)+ox; iy=np.floor(y-.5)+oy
            h1,h2,h3,h4,h5=(hash2(ix,iy,k) for k in (1.,2.,3.,4.,5.))
            cx=ix+.5-jit/2+jit*h1+sway*np.sin(t*6.28*hz*(.7+.6*h4)+6.28*h5); cy=iy+.5-jit/2+jit*h2
            dx=x-cx; dy=y-cy
            rr=r*(1+size_var*(h5*2-1))
            if petal:
                ang=6.28*h4+t*spin*(.5+h1)
                ca,sa=np.cos(ang),np.sin(ang)
                # tumbling: the petal turns edge-on and back as it falls
                px=(dx*ca-dy*sa)/rr; py=(dx*sa+dy*ca)/(rr*.6*(.25+.75*np.abs(np.cos(1.3*t+6.28*h2))))
                # a teardrop: narrow at the stem, wide at the notched tip
                py=py/np.maximum(.55+.45*px,.12)
                d=np.sqrt(px*px+py*py)
                body=smooth(1.0+.3*blur,.6-.3*blur,d)
                notch=smooth(.2,.45,np.hypot(px-.9,py*1.4))
                m=body*notch+.25*np.exp(-d*d*1.2)*(1-body)
                if tip is not None: tip.append((h3<dens)*m*amp*smooth(-.8,.9,px))
            else:
                d2=(dx*dx+dy*dy)/(rr*rr)
                k=2.0/(1+blur)
                m=np.exp(-d2*k)+tail*np.exp(-d2*k/9)
            g=amp*(1+blur*.0)
            if pulse>0:
                per=pulse*(1+.75*h4)
                g=g*(.35+.65*np.sin(3.14159*t/per+6.28*h1)**2)
            if flash>0:
                # now and then a mote flares, as plankton do when touched
                fp=8+4*h4; ph=fract(t/fp+h1)*fp
                g=g*(1+flash*(h5<.3)*np.clip(1-np.abs(ph-.2)/.2,0,1))
            total=total+(h3<dens)*m*g
    return total

def edge_glow(qimg,W,H,llf,lq):
    """The neon rim's glow, on the water's side: where a quarter-size pixel has a dark shape beside it."""
    h,w=qimg.shape[:2]; l=lum(qimg)
    mn=l.copy()
    for dx,dy in ((-1,-1),(0,-1),(1,-1),(-1,0),(1,0),(-1,1),(0,1),(1,1)):
        M=np.float32([[1,0,dx*3.0],[0,1,dy*3.0]])
        mn=np.minimum(mn,cv2.warpAffine(l,M,(w,h),borderMode=cv2.BORDER_REPLICATE))
    e=np.clip((l-mn)/.1,0,1)*(1-smooth(.25,.45,mn))
    return up(e,W,H)

def tide(c,p,t=0.0,center=(.53,.33)):
    p=resolve(p); H,W=c.shape[:2]
    if p['mix']<=0: return c
    q=down(c,2)                       # stands for the box's 1/4 of 4K (960 wide)
    l16=up(down(c,16),W,H); l32=up(down(c,32),W,H)
    l=lum(c); ll=lum(l16)
    halo=smooth(.35,.9,lum(l32))
    sunMask=smooth(.55,.9,l)*smooth(.35,.8,ll)
    v,u=np.mgrid[0:H,0:W]; u=(u+.5)/W; v=(v+.5)/H; a=W/H
    deep=smooth(.15,.95,np.hypot((u-center[0]-p['side']*.06)*a*.7,np.maximum(0,v-center[1])*1.4))
    S,M,X,Hh,sun,rim=(p[k] for k in COLS)
    g=l[...,None]
    tint=S+(M-S)*smooth(0,.45,g)
    tint=tint+(X-tint)*smooth(.4,.72,g)
    tint=tint+(Hh-tint)*smooth(.68,1,g)
    tint=tint+(sun-tint)*(sunMask*p['sunAmt'])[...,None]
    T=np.power(np.clip(l,0,1),p['gamma'])*p['expo']
    # the light itself: rays narrower and dimmer (rays > 1) or broader (< 1) in the lit water
    T=T+(np.power(np.clip(T,0,1),p['rays'])-T)*smooth(.2,.75,ll)
    # and leaning to one side, as if the sun were low there
    T=T*np.clip(1+p['side']*(u-.5)*2.2*smooth(.1,.6,ll),.4,1.6)
    T=T[...,None]
    out=tint/np.maximum(lum(tint),1e-3)[...,None]*T
    out=out+(T-out)*smooth(.88,1.0,T)*p['burn']
    out=out+(c-g)*p['keep']
    out=out*(1+.6*(l-ll))[...,None]
    # silhouettes inked against the lit water
    ink=(p['sil']*(1-smooth(.2,.55,l))*smooth(.35,.8,ll))[...,None]
    out=out+(S*.6-out)*np.clip(ink*1.07,0,1)
    # neon rim: a soft glow where a dark shape meets brighter water (the girl, the fish)
    e=edge_glow(q,W,H,ll,None)
    e=e*smooth(.4,.65,l)*(1-sunMask)
    rimGlow=rim*(e*np.maximum(halo,.35)*p['rimAmt']*1.6*(1+.5*smooth(.8,1,e)))[...,None]
    out=out+(S*T-out)*((1-p['deep'])*deep)[...,None]
    gy=lum(out)[...,None]; out=gy+(out-gy)*p['sat']
    # the rim after the deep water and the grade, so it stays neon
    out=1-(1-np.clip(out,0,1))*(1-np.clip(rimGlow,0,1))
    out=np.clip(out,0,1)
    if p['plankton']>0:
        pl=(motes(u,v,t,a,14,.04,-.25,1.1,.16,sway=.05,hz=.15,size_var=.3,pulse=4.0,jit=.1,flash=1.5)
            +motes(u,v,t,a,14,.2,-.25,.45,.16,sway=.05,hz=.15,size_var=.3,pulse=4.0,jit=.1,tail=0.0,flash=1.5)
            +motes(u,v,t,a,26,.04,-.15,.5,.08,sway=.1,hz=.1,size_var=.3,pulse=5.0))
        where=np.maximum(smooth(.45,.8,v),smooth(.22,.42,np.abs(u-.53)))
        pl=pl*where*(1-.85*sunMask)*p['plankton']
        # cyan cores, a blue bloom round them
        col=hexc('#1A8CFF')+(hexc('#3CFFD8')-hexc('#1A8CFF'))*smooth(.12,.5,pl)[...,None]
        out=1-(1-out)*(1-np.clip(col*pl[...,None],0,1))
    if p['snow']>0:
        sn=(motes(u,v,t,a,34,.065,.22,.5,.2,sway=.1,hz=.1,size_var=.4,blur=.5)
            +motes(u,v,t,a,16,.05,.18,.5,.12,sway=.1,hz=.12,size_var=.3,blur=1.5)
            +motes(u,v,t,a,3,.09,.08,.35,.45,sway=.04,hz=.1,size_var=.4,blur=2.0,tail=.0))
        sn=sn*(.4+.6*deep)*p['snow']
        out=out+(hexc('#F4FBFF')-out)*np.clip(sn,0,1)[...,None]*.85
    if p['petals']>0:
        tips=[]
        pt=(motes(u,v,t,a,7,.09,.3,1.0,.35,sway=.1,hz=.25,size_var=.2,petal=True,spin=1.0,drift=.1,tip=tips)
            +motes(u,v,t,a,3,.07,.15,.9,.33,sway=.05,hz=.2,size_var=.2,petal=True,spin=.8,drift=.04,tip=tips)
            +motes(u,v,t,a,2,.09,.12,.5,.6,sway=.03,hz=.15,size_var=.2,petal=True,spin=.5,drift=.03,blur=1.0,tip=tips))
        tp=sum(tips)
        frac=np.clip(tp/np.maximum(pt,1e-4),0,1)[...,None]
        pt=np.clip(pt*p['petals'],0,1)[...,None]
        lit=sunMask[...,None]
        # pale at the base, pink at the tip; against the sun lit through, with a deeper edge
        petal=hexc('#FFC2D6')+(hexc('#FFF6FA')-hexc('#FFC2D6'))*frac
        petal=hexc('#E07AA6')+(petal-hexc('#E07AA6'))*smooth(.25,.7,pt)
        back=hexc('#C06090')+(hexc('#FFD6E6')-hexc('#C06090'))*pt
        col=petal*(1-lit)+back*lit
        out=out+(col-out)*pt*.8
    out=np.clip(out,0,1)
    return c+(out-c)*p['mix']

def export(path):
    import json
    out={k:{kk:params(k)[kk] for kk in COLS+NUMS} for k in LOOKS}
    json.dump(out,open(path,'w'),indent=1)

if __name__=='__main__':
    src=cv2.cvtColor(cv2.imread(sys.argv[1]),cv2.COLOR_BGR2RGB).astype(np.float32)/255
    tiles=[]
    for k in LOOKS:
        o=tide(src,params(k),t=3.0)
        tt=cv2.cvtColor((o*255).astype(np.uint8),cv2.COLOR_RGB2BGR)
        tt=cv2.resize(tt,(640,360),interpolation=cv2.INTER_AREA)
        cv2.putText(tt,k,(14,30),cv2.FONT_HERSHEY_SIMPLEX,.8,(255,255,255),2,cv2.LINE_AA); tiles.append(tt)
        print(k,'mean luma %.0f'%(lum(o).mean()*255))
    while len(tiles)%3: tiles.append(np.zeros_like(tiles[0]))
    cv2.imwrite(sys.argv[2],np.vstack([np.hstack(tiles[i:i+3]) for i in range(0,len(tiles),3)]),[cv2.IMWRITE_JPEG_QUALITY,88])
