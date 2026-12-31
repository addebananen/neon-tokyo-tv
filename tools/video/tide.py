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
COLS=('S','M','X','Hh','sun','rim','far')
# rays: the light's contrast inside the lit water (>1 narrower, dimmer rays; <1 broader, stronger)
# side: light leaning to the right (+) or left (-), as if the sun were low on that side
# sil: silhouettes in the lit water darkened (0..1), so the girl and the fish stay inked against warm light
# far + neon: a faint neon wash in the far dark water, the rim colour on the left, far on the right
# lights: the plankton turned to warm fairy lights (0 cyan plankton .. 1 gold), for the holiday look
# bursts: New Year's Eve fireworks seen through the water (drawn by the GPU only, NeonGlassRenderer FS_TIDE)
# aurora: northern lights over the surface on a clear winter night (FS_TIDE aurora(); aurora() here for the stills)
# beam: the full moon's one cold shaft down through the surface to the girl (FS_TIDE moonBeam(); moon_beam() here)
NUMS=('burn','sunAmt','rimAmt','deep','expo','gamma','keep','sat','plankton','snow','petals','mix','rays','side','sil','neon','lights','bursts','aurora','beam')
BASE=dict(burn=.45,gamma=1.0,keep=.15,sat=1.0,plankton=0,snow=0,petals=0,mix=1.0,rays=1.0,side=0.0,sil=0.0,far='#000000',neon=0.0,lights=0.0,bursts=0.0,aurora=0.0,beam=0.0)
LOOKS={
 # day is the film as made (mix 0); its colours are the film's own, so a look melting into day
 # passes through the film's blues rather than through grey, and the film takes over at the very end
 'day':    dict(S='#04263F',M='#0F6E96',X='#5CC8DA',Hh='#D8FFFF',sun='#E8FFFF',rim='#7FE8FF',sunAmt=.3,rimAmt=0,deep=.8,expo=1,keep=.5,mix=0.0),
 'night':  dict(S='#010512',M='#06184A',X='#1E3E8C',Hh='#3F8CF0',sun='#9FE8FF',rim='#33E6FF',far='#7A3CFF',neon=.24,sil=.55,sunAmt=.5,rimAmt=.5,deep=.45,expo=.8,gamma=1.35,keep=.0,plankton=1,burn=.05,sat=1.1,rays=2.2),
 'predawn':dict(S='#0A0F33',M='#262A6E',X='#6E62C8',Hh='#C9B8FF',sun='#D8CCFF',rim='#8C6CFF',far='#33C8FF',neon=.2,sunAmt=.45,rimAmt=.45,deep=.5,expo=.88,gamma=1.25,keep=.05,plankton=.35,sat=1.2,rays=1.35,side=-.5,sil=.3),
 'dawn':   dict(S='#0B1636',M='#3F6F9E',X='#C89AA8',Hh='#FFE1C8',sun='#FFD2B4',rim='#FFA0B8',sunAmt=.55,rimAmt=.35,deep=.62,expo=1.0,keep=.12,rays=.9,side=-.7,sil=.85),
 # (amber, not pink: with a magenta bridge it read as Dawn's twin, round 17)
 'golden': dict(S='#081A33',M='#2A6798',X='#E8925A',Hh='#FFDDA0',sun='#FFC46A',rim='#FFB04A',sunAmt=.55,rimAmt=.4,deep=.5,expo=1.0,keep=.05,sat=.92,rays=.85,side=.4,sil=.85),
 'dusk':   dict(S='#08051A',M='#33296A',X='#B0508E',Hh='#FFB8CC',sun='#FF9AB8',rim='#FF3FA4',far='#2E6BFF',neon=.22,sunAmt=.55,rimAmt=.5,deep=.5,expo=.86,gamma=1.1,keep=.08,plankton=.25,rays=1.15,side=.6,sil=.85),
 # Winter days (Dec-Feb): steel-blue water under a white sun, the turquoise of the film drained out so it
 # reads as cold beside day (round 16 saw them alike), narrower shafts and more snow
 'winter': dict(S='#071530',M='#2C5A8F',X='#9CC8EE',Hh='#F4FAFF',sun='#FFFFFF',rim='#D6F0FF',far='#8C8CFF',neon=.14,sunAmt=.5,rimAmt=.4,deep=.58,expo=.94,gamma=1.05,keep=.05,sat=.88,snow=1.4,rays=1.35),
 # Christmas nights (18-26 Dec) under the sea: midnight water, warm fairy lights drifting, snow, red and gold neon
 # (round 21: too like Night: candle-warm light in the middle now, the corners redder, more lights;
 #  round 22: the middle still read khaki, so the highlight and sun went to candle amber, about 2700 K;
 #  round 23: still mustard-grey where the amber met the violet bridge: a wine-red bridge, red and gold)
 # (round 36: olive-ochre/khaki: gold-white core, gold neon, blue shadows; neon wash .1 so the corners stay blue)
 # (round 37: the core read sand-ochre at value .82: now a warm white core over a gold falloff)
 # (round 38: the field read flat ultramarine (27,60,167): Deep Blue's navy now, a little teal, fewer lights)
 'holiday':dict(S='#050A14',M='#12304E',X='#365682',Hh='#FFFBF0',sun='#FFD98A',rim='#FFD27A',far='#2E5A8C',neon=.1,sil=.62,sunAmt=.62,rimAmt=.3,deep=.45,expo=1.0,gamma=1.15,keep=.0,plankton=.9,lights=1.0,snow=.95,burn=.06,sat=.95,rays=1.8),
 # New Year's Eve (31 Dec evening to 03:00 on 1 Jan): midnight water lit by fireworks above the surface,
 # champagne-gold plankton rising, magenta and gold neon at the edges
 # (round 39: read as Winter's mid-blue and as Holiday's twin: a deeper navy now, silver light and
 #  cool plankton, so Holiday keeps the gold and the red and green)
 'newyear':dict(S='#02030B',M='#0A1230',X='#1A2152',Hh='#E4DAFF',sun='#BBA4FF',rim='#A48EF4',far='#6C5CC8',neon=.12,sil=.62,sunAmt=.56,rimAmt=.4,deep=.72,expo=.76,gamma=1.26,keep=.0,plankton=.7,lights=.0,burn=.1,sat=.88,rays=1.6,bursts=1.0),
 # Clear winter nights (Dec-Feb, a clear sky by the weather): northern lights folding over the surface,
 # their green running down the shafts, violet in the far water, the plankton thinned so the sky leads
 'aurora': dict(S='#010814',M='#04213F',X='#1A5A72',Hh='#7FF2C8',sun='#B8FFE0',rim='#3DFFB0',far='#9A5CFF',neon=.3,sil=.6,sunAmt=.45,rimAmt=.6,deep=.45,expo=.82,gamma=1.3,keep=.0,plankton=.45,snow=.3,burn=.05,sat=1.12,rays=2.0,aurora=1.0),
 # Nights within a day and a half of the full moon (not grey, not a clear winter night, which has the aurora):
 # the moon's silver shaft through the surface, the colour drained to blue-grey, white rims, fewer plankton
 'moon':   dict(S='#020A18',M='#0D2752',X='#46699E',Hh='#F2F6FF',sun='#EAF1FF',rim='#CFE2FF',far='#6F8CFF',neon=.1,sil=.7,sunAmt=.5,rimAmt=.5,deep=.5,expo=.64,gamma=1.45,keep=.02,plankton=.3,burn=.05,sat=.9,rays=1.7,side=.25,beam=1.0),
 'sakura': dict(S='#0E0A26',M='#2E2C78',X='#D07FC8',Hh='#FFD0E8',sun='#FFD8EA',rim='#FF3FA4',far='#6A4CFF',neon=.15,sunAmt=.5,rimAmt=.4,deep=.4,expo=.97,keep=.04,petals=1,sil=.85),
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

def motes(u,v,t,a,n,r,speed,amp,dens,sway=0.0,hz=.3,size_var=0.0,blur=0.0,pulse=0.0,petal=False,spin=0.0,jit=.4,drift=0.0,tip=None,tail=.25,flash=0.0,vary=0.0,clus=0.0,bokeh=False):
    """Soft motes on a grid of cells, n cells high; each cell has at most one, and a pixel looks at
    the 2x2 cells nearest it, so a mote may reach half a cell past its own. r in cells; speed in
    cells a second (+ sinks, - rises); sway in cells; pulse: a glow that comes and goes (seconds)."""
    x=u*n*a-t*drift; y=v*n-t*speed
    total=0
    for ox in (0,1):
        for oy in (0,1):
            ix=np.floor(x-.5)+ox; iy=np.floor(y-.5)+oy
            h1,h2,h3,h4,h5,h6=(hash2(ix,iy,k) for k in (1.,2.,3.,4.,5.,6.))
            # clusters: the density swells and thins in slow drifting patches
            # (asked for the cell, never the pixel: a mote on a patch's border stood cut in half)
            dd=dens*(1+clus*(np.sin((ix+.5+t*drift)/(n*a)*5.0+t*.11)*np.sin((iy+.5+t*speed)/n*4.0-t*.07)*1.4)) if clus>0 else dens
            there=smooth(0,.05,dd-h3) if clus>0 else (h3<dd)
            cx=ix+.5-jit/2+jit*h1+sway*np.sin(t*6.28*hz*(.7+.6*h4)+6.28*h5); cy=iy+.5-jit/2+jit*h2
            dx=x-cx; dy=y-cy
            rr=r*(1+size_var*(h5*2-1))
            if vary>0: rr=rr*(1-vary+vary*(.35+1.9*h5**3))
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
                if tip is not None: tip.append((h3<dd)*m*amp*smooth(-.8,.9,px))
            elif bokeh:
                # an out-of-focus flake: a flat disc with a brighter ring at its edge
                d=np.sqrt(dx*dx+dy*dy)/rr
                m=smooth(1.0,.88,d)*.7+np.exp(-((d-.9)/.07)**2)*.35
            else:
                d2=(dx*dx+dy*dy)/(rr*rr)
                k=2.0/(1+blur)
                m=np.exp(-d2*k)+tail*np.exp(-d2*k/9)
            g=amp
            if vary>0: g=g*(1-vary+vary*(.3+1.7*h6*h6))
            if pulse>0:
                per=pulse*(1+.75*h4)
                g=g*(.35+.65*np.sin(3.14159*t/per+6.28*h1)**2)
            if flash>0:
                # now and then a mote flares, as plankton do when touched
                fp=9+5*h4; ph=fract(t/fp+h1)*fp
                env=np.where(ph<.6,ph/.6,np.exp(-(ph-.6)/.9))
                g=g*(1+flash*(h6>.94)*env)
            total=total+there*m*g
    return total

def edge_glow(qimg,W,H,llf,lq):
    """The neon rim: in the water just above or beside the top of a dark shape (lit from above),
    two reaches so it starts right at the edge and fades out."""
    h,w=qimg.shape[:2]; l=lum(qimg)
    e=np.zeros_like(l)
    for rad,wt in ((1.0,1.0),(2.0,.6)):
        for dx,dy in ((-1,1),(0,1),(1,1)):
            M=np.float32([[1,0,-dx*rad],[0,1,-dy*rad]])
            nb=cv2.warpAffine(l,M,(w,h),borderMode=cv2.BORDER_REPLICATE)
            e=np.maximum(e,wt*np.clip((l-nb)/.1,0,1)*(1-smooth(.25,.45,nb)))
    return up(e,W,H)

def nearness(d):
    """A depth map (0 far .. 1 near, as Depth Anything gives it, normalised) as the layers read it:
    a shape in front of the water round it counts as near even when it is far from the camera
    (the girl, the fish), and the whale close by stays near."""
    d=d.astype(np.float32); h,w=d.shape
    # (8: at 5 the girl's lit dress stood at half near, and her torso kept the water's blue, round 20)
    loc=np.clip((d-cv2.GaussianBlur(d,(0,0),w/40))*8,0,1)
    return cv2.GaussianBlur(np.maximum(np.power(d,.6),loc),(0,0),.8)

def layers(out,rimGlow,depth,p,S,T,wide,rim,far,u,W,H):
    """The film in layers by its depth: the near shapes (the girl, the rock) inked and rimmed in the
    look's neon, the far water hazed into the look's own deep colour, so the light reads as
    behind the girl rather than painted over her."""
    d=up(depth.astype(np.float32),W,H)
    near=smooth(.45,.8,d)
    farw=1-smooth(.15,.55,d)
    # just outside a near shape, in the water: a tight line and a softer bloom
    o1=np.clip((cv2.GaussianBlur(d,(0,0),W/480)-d)*9,0,1)
    o2=np.clip((cv2.GaussianBlur(d,(0,0),W/140)-d)*5,0,1)
    outer=np.maximum(o1,o2*.55)*(1-near)
    # near shapes inked against lit water, harder in warm looks (sil)
    # (the painting's own blue taken out of them first, and inked further in: round 20 saw a bright
    # blue core in the girl's dress, where the water round her lit the edges' ink but not the middle's)
    gy0=lum(out)[...,None]
    # (round 21: a faint blue core still lit Golden's torso: greyer and inked deeper)
    out=out+(gy0-out)*(near*.85)[...,None]
    inkn=(near*smooth(.25,.5,wide)*(.6+.4*p['sil'])*.95)[...,None]
    out=out+(S*.55-out)*np.clip(inkn,0,1)
    # the far water hazes into the deep colour, more where the look wants its depth (1 - deep)
    hz=(farw*(1-p['deep'])*.5*(1-smooth(.1,.32,wide)))[...,None]
    out=out+(S*np.minimum(T,.6)+(far*p['neon'])-out)*hz
    # the neon rim round the near shapes, only on the edges that face the light (FS_TIDE: all the
    # way round it read as a sticker outline on the whale, round 17); outward is down the depth's slope
    ds=cv2.GaussianBlur(d,(0,0),W/640)
    gx=cv2.Sobel(ds,cv2.CV_32F,1,0,ksize=3); gy=cv2.Sobel(ds,cv2.CV_32F,0,1,ksize=3)
    yy,xx=np.mgrid[0:H,0:W].astype(np.float32)
    lx=.53-xx/W; ly=(.33-yy/H)*(H/W)
    gl=np.sqrt(gx*gx+gy*gy); ll2=np.sqrt(lx*lx+ly*ly)
    facing=(-gx*lx-gy*ly)/np.maximum(gl*ll2,1e-4)
    lf=smooth(.15,.9,facing)
    lit=np.where(gl>1e-4,.02+.98*lf*lf,.25)
    # the water's edge glow never inside a near shape (round 20: it lit a blue core down the
    # girl's dress, where the painting's own light falls through it)
    rimGlow=rimGlow*(1-.9*near)[...,None]
    rimGlow=rimGlow+rim*(outer*p['rimAmt']*.45*lit)[...,None]
    return out,rimGlow

def tide(c,p,t=0.0,center=(.53,.33),depth=None,quiet=None):
    """depth: optional HxW nearness 0 (far water) .. 1 (the girl, the rock), from tools/video/depth_atlas.py.
    quiet: optional HxW 0..1 that keeps the plankton out where it is 0 (a still's place for Home's words)."""
    p=resolve(p); H,W=c.shape[:2]
    if p['mix']<=0: return c
    q=down(c,2)                       # stands for the box's 1/4 of 4K (960 wide)
    l16=up(down(c,16),W,H); l32=up(down(c,32),W,H)
    l=lum(c); ll=lum(l16)
    halo=smooth(.35,.9,lum(l32))
    sunMask=smooth(.55,.9,l)*smooth(.35,.8,ll)
    v,u=np.mgrid[0:H,0:W]; u=(u+.5)/W; v=(v+.5)/H; a=W/H
    deep=smooth(.15,.95,np.hypot((u-center[0]-p['side']*.06)*a*.7,np.maximum(0,v-center[1])*1.4))
    S,M,X,Hh,sun,rim,far=(p[k] for k in COLS)
    g=l[...,None]
    # the colour travels down the light's shafts rather than sitting in rings round the core:
    # the ramp reads a brightness nudged along the angle from the sun
    sx=center[0]+p['side']*.06
    ang=np.arctan2(u-sx,np.maximum(v-(center[1]-.25),.02))*9.0+t*.03
    shaft=(np.sin(ang)*.6+np.sin(ang*2.3+1.7)*.4)*.06*smooth(.3,.7,ll)*smooth(.1,.3,v)
    l8=lum(up(down(c,8),W,H))
    gr=np.clip(l+(l8-l)*.5+shaft,0,1)[...,None]
    tint=S+(M-S)*smooth(0,.45,gr)
    # (the bridge colour thins in the low water under the girl, where it read as a stain)
    tint=tint+(X-tint)*smooth(.4,.72,gr)*(1-.5*smooth(.55,.8,v))[...,None]
    tint=tint+(Hh-tint)*smooth(.68,1,gr)
    tint=tint+(sun-tint)*(sunMask*p['sunAmt'])[...,None]
    T=np.power(np.clip(l,0,1),p['gamma'])*p['expo']
    # the light itself: rays narrower and dimmer (rays > 1) or broader (< 1) in the lit water
    T=T+(np.power(np.clip(T,0,1),p['rays'])-T)*smooth(.2,.75,ll)
    # and leaning to one side, as if the sun were low there
    T=T*np.clip(1+p['side']*(u-.5)*2.2*smooth(.1,.6,ll),.4,1.35)
    T=T[...,None]
    out=tint/np.maximum(lum(tint),1e-3)[...,None]*T
    # a soft shoulder per channel, so a saturated core keeps its rays instead of clipping flat
    out=np.where(out<.7,out,.7+.3*(1-np.exp(-(out-.7)/.3)))
    out=out+(T-out)*smooth(.88,1.0,T)*p['burn']
    out=out+(c-g)*p['keep']
    out=out*(1+.6*(l-ll))[...,None]
    # silhouettes inked against the lit water
    # a shape darker than the water round it (the girl, the fish) in lit water
    wide=np.maximum(ll,lum(l32))
    # darker than the water round it: by difference at the wide scales, by ratio at 1/8 (fish in the core)
    ink=(p['sil']*np.maximum(smooth(.05,.18,wide-l)*smooth(.3,.55,wide),
                             smooth(.85,.65,l/np.maximum(l8,.05))*smooth(.55,.85,l8)))[...,None]
    out=out+(S*.6-out)*np.clip(ink*1.2,0,1)
    # neon rim: a soft glow where a dark shape meets brighter water (the girl, the fish)
    e=edge_glow(q,W,H,ll,None)
    e=e*smooth(.4,.65,l)*(1-sunMask)
    rimGlow=rim*(e*np.maximum(halo,.35)*p['rimAmt']*1.4)[...,None]
    # the deep water darkens away from the light, but never into a dark ring round the halo
    out=out+(S*T-out)*((1-p['deep'])*deep*(1-.6*smooth(.3,.6,lum(l32))))[...,None]
    # neon in the deep: a faint wash in the far dark water, one colour from each side
    wash=(rim+(far-rim)*u[...,None])*(deep*(1-smooth(.3,.6,l))*p['neon'])[...,None]
    out=1-(1-np.clip(out,0,1))*(1-np.clip(wash,0,1))
    gy=lum(out)[...,None]; out=gy+(out-gy)*p['sat']
    if depth is not None:
        out,rimGlow=layers(out,rimGlow,depth,p,S,T,wide,rim,far,u,W,H)
    # the rim after the deep water and the grade, so it stays neon
    out=1-(1-np.clip(out,0,1))*(1-np.clip(rimGlow,0,1))
    out=np.clip(out,0,1)
    if p['plankton']>0:
        pl=(motes(u,v,t,a,14,.04,-.1,1.1,.3,sway=.05,hz=.3,pulse=4.0,flash=3.0,vary=1.0,clus=1.0)
            +motes(u,v,t,a,14,.16,-.1,.4,.3,sway=.05,hz=.3,pulse=4.0,tail=0.0,flash=3.0,vary=1.0,clus=1.0)
            +motes(u,v,t,a,26,.035,-.06,.45,.12,sway=.1,hz=.2,pulse=5.0,vary=1.0,clus=1.0))
        # Christmas: out at the sides, a few larger fairy lights as soft bokeh discs (round 37: the
        # pinpoints alone read as a camera's noise)
        xs=smooth(.8,1.0,p['lights'])
        if xs>0:
            pl=pl+smooth(.30,.40,np.abs(u-.5))*xs*motes(u,v,t,a,6,.05,-.04,.55,.5,sway=.05,hz=.2,size_var=.3,pulse=6.0,tail=0.0,vary=.6,bokeh=True)
        where=np.maximum(smooth(.45,.8,v),smooth(.22,.42,np.abs(u-.53)))
        pl=pl*where*(1-.85*sunMask)*p['plankton']
        if quiet is not None: pl=pl*quiet
        # cyan cores, a blue bloom round them
        col=hexc('#1A8CFF')+(hexc('#3CFFD8')-hexc('#1A8CFF'))*smooth(.12,.5,pl)[...,None]
        # or warm fairy lights: amber blooms with near-white gold cores
        fairy=hexc('#FF7A1A')+(hexc('#FFE6A8')-hexc('#FF7A1A'))*smooth(.12,.5,pl)[...,None]
        # Christmas only (lights at full; New Year's are at .55): out at the sides the blooms turn
        # red or green, cell by cell, round the same gold-white cores (round 36: the gold core in
        # the middle, red and green bokeh at the edges only)
        xmas=smooth(.8,1.0,p['lights'])
        if xmas>0:
            cell=np.floor(u*9.0)*12.9898+np.floor(v*5.0)*78.233
            red=(np.sin(cell)*43758.5453)%1.0>0.5
            tint=np.where(red[...,None],hexc('#FF3B3B'),hexc('#3BE07A'))
            edge=smooth(.24,.44,np.abs(u-.53))*xmas
            bloom=tint+(hexc('#FFE6A8')-tint)*smooth(.25,.6,pl)[...,None]
            fairy=fairy+(bloom-fairy)*edge[...,None]
        col=col+(fairy-col)*p['lights']
        out=1-(1-out)*(1-np.clip(col*pl[...,None],0,1))
    if p['snow']>0:
        sn=(motes(u,v,t,a,34,.035,.12,.5,.22,sway=.1,hz=.1,size_var=.3,tail=0.0)
            +motes(u,v,t,a,16,.04,.4,.7,.16,sway=.08,hz=.15,size_var=.4,tail=.1)
            +motes(u,v,t,a,5,.07,.25,.2,.3,sway=.03,hz=.1,size_var=.4,blur=1.2,tail=0.0))
        sn=sn*(1-.7*smooth(.4,.8,ll))*p['snow']
        out=out+(hexc('#DCE8F0')-out)*np.clip(sn,0,1)[...,None]*.85
    if p['petals']>0:
        tips=[]
        pt=(motes(u,v,t,a,7,.07,.18,1.0,.7,sway=.1,hz=.25,size_var=.6,petal=True,spin=1.0,drift=.08,tip=tips)
            +motes(u,v,t,a,3,.06,.1,.9,.3,sway=.05,hz=.2,size_var=.2,petal=True,spin=.8,drift=.04,tip=tips)
            +motes(u,v,t,a,1.5,.11,.08,.35,.5,sway=.02,hz=.15,size_var=.2,petal=True,spin=.5,drift=.02,blur=1.5,tip=tips))
        tp=sum(tips)
        frac=np.clip(tp/np.maximum(pt,1e-4),0,1)[...,None]
        pt=np.clip(pt*p['petals'],0,1)[...,None]
        lit=sunMask[...,None]
        # pale at the base, pink at the tip; against the sun lit through, with a deeper edge
        petal=hexc('#FFC4DA')+(hexc('#FF6FA8')-hexc('#FFC4DA'))*frac
        # against the sun: backlit, a dark plum shape in the light
        col=petal+(hexc('#6A2F4E')-petal)*lit*.7
        out=out+(col-out)*pt*.8
    out=np.clip(out,0,1)
    res=c+(out-c)*p['mix']
    if p.get('aurora',0)>0:
        au=aurora(H,W,t)*p['aurora']*(1-.6*smooth(.45,.85,l))[...,None]
        res=1-(1-np.clip(res,0,1))*(1-np.clip(au,0,1))
    if p.get('beam',0)>0:
        # (behind the near shapes too: round 21 saw the shaft wash the girl's head into a grey smear)
        nb=smooth(.45,.8,up(depth.astype(np.float32),W,H)) if depth is not None else 0
        mb=moon_beam(H,W,t,p['sun'])*p['beam']*(1-.94*nb)[...,None]
        res=1-(1-np.clip(res,0,1))*(1-np.clip(mb,0,1))
    if p.get('bursts',0)>0:
        fw=fireworks(H,W,t,STILL_BURSTS)*p['bursts']*(1-.5*smooth(.5,.9,l))[...,None]
        res=1-(1-np.clip(res,0,1))*(1-np.clip(fw,0,1))
    return res

def moon_beam(H,W,t,sun):
    """The GPU's moon (NeonGlassRenderer FS_TIDE moonBeam() + moonDisc()) in numpy, for the stills:
    the moon itself, seen up through the surface, its seas on its face and its edge breaking where
    the water moves, and its light spreading softly down to the girl (round 63: the shaft with a
    bright flat spot at its top read as a ceiling lamp)."""
    yy,xx=np.mgrid[0:H,0:W].astype(np.float32)
    u=(xx+.5)/W; v=(yy+.5)/H; aspect=W/H
    # its light in the water: wide, with no edge to see, gone at her feet
    dx=(u-(.515+.02*v))*aspect
    w=.09+.2*v
    fall=smooth(.02,.2,v)*(1-smooth(.34,.62,v))
    rays=.86+.14*np.sin(dx/(w)*9+np.sin(v*5-t*.2)*1.2)
    beam=np.exp(-dx*dx/(w*w))*fall*rays*.12
    # its face: the picture of it swings and shears as the surface moves
    qx=(u-.515)*aspect+.0005*np.sin(v*118-t*1.1)+.0003*np.sin(v*263+t*1.7)
    qy=(v-.158)+.0003*np.sin(u*120+t*.9)
    x=qx/.072; y=qy/.072
    r=np.sqrt(x*x+y*y)
    disc=1-smooth(.955,1.02,r)
    # (their shores are ragged: round and soft, two of them read as eyes)
    wx=x+.055*np.sin(y*9+1)+.03*np.sin(y*23+x*7); wy=y+.05*np.sin(x*11+2)+.03*np.sin(x*27-y*5)
    def sea(cx,cy,sx,sy): return smooth(.25,.85,np.exp(-(((wx-cx)/sx)**2+((wy-cy)/sy)**2)))
    seas=np.maximum.reduce([.36*sea(-.3,-.4,.42,.36),.3*sea(.24,-.34,.27,.24),.36*sea(.42,-.02,.32,.28),.33*sea(-.62,.06,.34,.52),.26*sea(-.22,.42,.36,.22),.3*sea(.74,-.3,.15,.17),.2*sea(-.05,-.05,.3,.16)])
    face=disc*(.86-.16*r*r-seas*.8)
    halo=np.exp(-np.maximum(r-1,0)*2.3)*(1-disc)*.2+np.exp(-np.maximum(r-1,0)*.75)*(1-disc)*.09
    return np.asarray(sun,np.float32)*(beam+face+halo)[...,None]

# The fireworks frozen for the New Year still: x, y (top-down), age in s, colour + seed
# (caught young, near their brightest: round 30 found the still's three bursts, at 0.6-1.5 s, faint)
STILL_BURSTS=[(.5,.24,.32,0.31),(.68,.29,.5,1.62),(.43,.27,.85,2.47)]

def fireworks(H,W,t,bursts):
    """The GPU's fireworks (NeonGlassRenderer FS_TIDE fireworks()) in numpy, for the stills."""
    yy,xx=np.mgrid[0:H,0:W].astype(np.float32)
    u=(xx+.5)/W; v=(yy+.5)/H; aspect=W/H
    acc=np.zeros((H,W,3),np.float32)
    cols=[(1.0,.78,.36),(1.0,.3,.72),(.32,.88,1.0),(.86,.9,1.0)]
    for bx,by,age,bw in bursts:
        dx=(u-bx)*aspect+.0035*np.sin(v*64+t*2.3)
        dy=(v-by)+.0035*np.sin(u*52+t*1.9)-.018*age*age
        r=np.hypot(dx,dy)
        ring=.15*(1-np.exp(-age*2.8))
        seed=fract(bw)*61; k=30.0
        a=np.arctan2(dy,dx)/6.2831853*k
        ai=np.floor(a+.5)
        h=fract(np.sin(np.mod(ai,k)*12.9898+seed)*43758.5453)
        h2=fract(h*7.31+.17)
        h3=fract(h*3.97+.61)
        rk=ring*(.3+.85*h)
        da=(a-ai+(h2-.5)*.5)/k*6.2831853*np.maximum(r,.001)
        w=.0036+.0025*age
        dr=r-rk
        head=np.exp(-(dr*dr/(w*w*3.2)+da*da/(w*w)))
        ln=rk*(.35+.35*h3)*(.6+.4*min(age*1.6,1))
        tail=np.exp(-da*da/(w*w*.22))*smooth(rk-ln,rk,r)*(r<=rk)*.75
        bright=.55+.75*h2
        fade=np.exp(-age*1.35)*min(1,age/.05)
        col=np.array(cols[int(np.floor(bw))],np.float32)
        t2=smooth(.2,.9,r/max(ring,1e-3))[...,None]
        hot=np.array((1.0,.84,.5),np.float32)*(1-t2)+col*t2
        core=hot+(1-hot)*(head*.35)[...,None]
        acc+=core*((head*1.5+tail)*bright*fade)[...,None]
        acc+=np.array((1.0,.86,.55),np.float32)*(np.exp(-r*r*1400)*np.exp(-age*5)*1.5+np.exp(-r*r*260)*np.exp(-age*2.4)*.3)[...,None]
        acc+=col*((np.exp(-r*r*22)*.5+np.exp(-r*r*2.5)*.08)*np.exp(-age*3.2))[...,None]
    return acc

def aurora(H,W,t):
    """The GPU's northern lights (NeonGlassRenderer FS_TIDE aurora()) in numpy, for the stills."""
    yy,xx=np.mgrid[0:H,0:W].astype(np.float32)
    u=(xx+.5)/W; v=(yy+.5)/H; aspect=W/H
    px=u+.005*np.sin(v*47+t*1.6); py=v+.005*np.sin(u*36+t*1.2)
    x=px*aspect
    acc=np.zeros((H,W,3),np.float32)
    for i in range(2):
        fi=float(i)
        hem=(.11+.08*fi+.06*np.sin(x*(2.0+.7*fi)+t*(.06+.03*fi)+fi*2.3)
             +.035*np.sin(x*(4.7+1.3*fi)-t*.11+fi*1.7)+.02*np.sin(x*8.9+t*.2+fi*4.1))
        up=hem-py
        rays=.5+.5*np.sin(x*(31+11*fi)+2.4*np.sin(x*2.7+t*.17+fi)-t*(.35+.1*fi))
        rays=.4+.6*rays*rays
        along=smooth(-.35,.75,np.sin(x*(1.7+.6*fi)+t*(.04+.02*fi)+fi*3.0+.8*np.sin(x*.7-t*.03)))
        on=smooth(-.07,.004,up)
        tall=12*(1+.6*np.sin(x*7.3+t*.13+fi*5.0))
        green=on*np.exp(-np.maximum(up,0)*tall)
        violet=on*smooth(.02,.07,up)*np.exp(-np.maximum(up-.06,0)*9)
        w=(1-.35*fi)*along
        acc+=(np.array([.22,1.0,.6],np.float32)*(green*.9*rays*w)[...,None]+np.array([.58,.32,1.0],np.float32)*(violet*.5*rays*w)[...,None])
        acc+=np.array([.1,.6,.42],np.float32)*(np.exp(-np.maximum(-up,0)*6)*.03*w)[...,None]
    return acc*(1-smooth(.3,.58,v))[...,None]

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
