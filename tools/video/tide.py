"""Numpy twin of the Deep Blue tide shader (FS_TIDE in launcher/glass/NeonGlassRenderer.kt): tune looks here,
then `python3 -c "import tide; tide.export('../../app/src/os/assets/tide/looks.json')"` from tools/video.
Preview: python3 tide.py still.png sheet.jpg ; python3 tide_cycle.py out.mp4 (the day and seasons in 26 s)."""
import numpy as np, cv2, sys
def hexc(h): h=h.lstrip('#'); return np.array([int(h[i:i+2],16) for i in (0,2,4)],np.float32)/255
def smooth(a,b,x): t=np.clip((x-a)/(b-a),0,1); return t*t*(3-2*t)
# --- OKLab, for blending colours between looks (done once per frame on the CPU in the app)
def _lin(c): c=np.asarray(c,np.float64); return np.where(c<=.04045,c/12.92,((c+.055)/1.055)**2.4)
def _srgb(c): return np.where(c<=.0031308,c*12.92,1.055*np.power(np.maximum(c,0),1/2.4)-.055)
def to_ok(c):
    r,g,b=_lin(c); l=.4122214708*r+.5363325363*g+.0514459929*b; m=.2119034982*r+.6806995451*g+.1073969566*b; s=.0883024619*r+.2817188376*g+.6299787005*b
    l,m,s=np.cbrt([l,m,s]); return np.array([.2104542553*l+.7936177850*m-.0040720468*s,1.9779984951*l-2.4285922050*m+.4505937099*s,.0259040371*l+.7827717662*m-.8086757660*s])
def from_ok(o):
    L,a,b=o; l=(L+.3963377774*a+.2158037573*b)**3; m=(L-.1055613458*a-.0638541728*b)**3; s=(L-.0894841775*a-1.2914855480*b)**3
    return np.clip(_srgb(np.array([4.0767416621*l-3.3077115913*m+.2309699292*s,-1.2684380046*l+2.6097574011*m-.3413193965*s,-.0041960863*l-.7034186147*m+1.7076147010*s])),0,1).astype(np.float32)
COLS=('S','M','Hh','sun','rim')
NUMS=('burn','sunAmt','rimAmt','deep','expo','gamma','keep','sat','plankton','snow','petals','mix')
BASE=dict(burn=.45,gamma=1.0,keep=.15,sat=1.0,plankton=0,snow=0,petals=0,mix=1.0)
LOOKS={
 'day':    dict(S='#000000',M='#000000',Hh='#000000',sun='#000000',rim='#000000',sunAmt=0,rimAmt=0,deep=1,expo=1,mix=0.0),
 'night':  dict(S='#010512',M='#071A4A',Hh='#3F86F0',sun='#8FE0FF',rim='#FF4FC3',sunAmt=.55,rimAmt=.6,deep=.5,expo=.62,gamma=1.35,keep=.0,plankton=1,burn=.1,sat=1.1),
 'predawn':dict(S='#04061A',M='#232A5E',Hh='#C6C2EE',sun='#DCD2FF',rim='#9A8BFF',sunAmt=.4,rimAmt=.4,deep=.55,expo=.78,gamma=1.1,keep=.1,plankton=.4),
 'dawn':   dict(S='#0B1636',M='#3F6F9E',Hh='#FFE1C8',sun='#FFD2B4',rim='#FFA0B8',sunAmt=.55,rimAmt=.35,deep=.65,expo=1.0,keep=.15),
 'golden': dict(S='#0E1226',M='#2C5A88',Hh='#FFE4B5',sun='#FFC57E',rim='#FF8A4D',sunAmt=.5,rimAmt=.4,deep=.6,expo=1.0,keep=.2),
 'dusk':   dict(S='#08051A',M='#33296A',Hh='#FFB8CC',sun='#FF9AB8',rim='#FF4FC3',sunAmt=.55,rimAmt=.5,deep=.5,expo=.86,gamma=1.1,keep=.1,plankton=.25),
 'winter': dict(S='#06101E',M='#3A6A8A',Hh='#EAF6FF',sun='#F4FBFF',rim='#BFE2FF',sunAmt=.45,rimAmt=.25,deep=.6,expo=.95,keep=.1,sat=.75,snow=1),
 'sakura': dict(S='#1C1634',M='#4C78AC',Hh='#FFEAF1',sun='#FFD6E4',rim='#FF9EC4',sunAmt=.5,rimAmt=.4,deep=.65,expo=.97,keep=.12,petals=1),
}
def params(name):
    p=dict(BASE); p.update(LOOKS[name]); return p
def blend(a,b,f):
    """Two looks' parameters mixed: colours in OKLab, numbers straight."""
    out={}
    for k in NUMS: out[k]=a[k]*(1-f)+b[k]*f
    for k in COLS:
        if a['mix']==0: out[k]=hexc(b[k]); continue
        if b['mix']==0: out[k]=hexc(a[k]); continue
        out[k]=from_ok(to_ok(hexc(a[k]))*(1-f)+to_ok(hexc(b[k]))*f)
    return out
def resolve(p):
    q=dict(p)
    for k in COLS:
        if isinstance(q[k],str): q[k]=hexc(q[k])
    return q
def lowpass(img):
    h,w=img.shape[:2]
    s=cv2.resize(img,(max(1,w//16),max(1,h//16)),interpolation=cv2.INTER_AREA)
    s=cv2.GaussianBlur(s,(0,0),1.0)
    return cv2.resize(s,(w,h),interpolation=cv2.INTER_LINEAR)
def lum(c): return c[...,0]*.299+c[...,1]*.587+c[...,2]*.114
def fract(x): return x-np.floor(x)
def hash2(ix,iy,k): return fract(np.sin(ix*127.1+iy*311.7+k*74.7)*43758.5453)
def dots(u,v,t,n,r,fall,amp,density,a,sway=0.0,ellipse=False,spin=0.0,var=False,blink=0.0):
    x=u*n*a; y=v*n - t*fall*n
    ix=np.floor(x); iy=np.floor(y)
    h1,h2,h3,h4,h5=(hash2(ix,iy,k) for k in (1.,2.,3.,4.,5.))
    cx=ix+.2+.6*h1+sway*np.sin(t*(.4+.5*h4)+6.28*h5); cy=iy+.2+.6*h2
    dx=x-cx; dy=y-cy
    if ellipse:
        ang=6.28*h4+t*spin; ca,sa=np.cos(ang),np.sin(ang)
        dx,dy=dx*ca-dy*sa,(dx*sa+dy*ca)/.5
    rr=r*((.5+h5) if var else 1)
    d2=(dx*dx+dy*dy)/(rr*rr)
    on=(h3<density)
    if blink>0: amp=amp*(.15+.85*np.power(.5+.5*np.sin(t/max(fall,1e-3)*blink*(.6+.8*h4)+6.28*h1),4))
    return on*(np.exp(-d2*2)+.25*np.exp(-d2*2/9))*amp
def tide(c,p,t=0.0,center=(.53,.33)):
    p=resolve(p); H,W=c.shape[:2]
    if p['mix']<=0: return c
    low=lowpass(c); l=lum(c); ll=lum(low)
    halo=smooth(.35,.9,lum(lowpass(lowpass(c))))
    sunMask=smooth(.55,.9,l)*smooth(.35,.8,ll)
    v,u=np.mgrid[0:H,0:W]; u=u/W; v=v/H; a=W/H
    dx=(u-center[0])*a*.7; dy=np.maximum(0,v-center[1])*1.4
    deep=smooth(.15,.95,np.hypot(dx,dy))
    S,M,Hh,sun,rim=(p[k] for k in COLS)
    g=l[...,None]
    w=smooth(0,.5,g); w2=smooth(.5,1,g)
    tint=S+(M-S)*w; tint=tint+(Hh-tint)*w2
    tint=tint+(sun-tint)*(sunMask*p['sunAmt'])[...,None]
    T=np.power(np.clip(g,0,1),p['gamma'])*p['expo']
    out=tint/np.maximum(lum(tint),1e-3)[...,None]*T
    out=out+(T-out)*smooth(.88,1.0,T)*p['burn']
    out=out+(c-g)*p['keep']
    out=out*(1+.6*(l-ll))[...,None]                    # the rays' fine structure, sharpened back
    # neon rim: the edge of a dark shape against brighter water, 2-3 px
    k=max(1,int(round(W/960*2)))
    nb=cv2.dilate(l,np.ones((2*k+1,2*k+1),np.float32))
    edge=np.clip((nb-l)/.12,0,1)*smooth(.3,.7,ll)*smooth(.55,.3,l)*(1-.7*sunMask)
    out=out+rim*(edge*halo*p['rimAmt'])[...,None]
    # deeper water: toward the look's own shadow colour, not black
    out=out+(S*T-out)*((1-p['deep'])*deep)[...,None]
    gy=lum(out)[...,None]; out=gy+(out-gy)*p['sat']
    out=np.clip(out,0,1)
    if p['plankton']>0:
        pl=(dots(u,v,-t*.15,22,.1,.02,.9,.07,a,sway=.25,blink=.05)+dots(u,v,-t*.1,40,.08,.015,.4,.05,a,sway=.2,blink=.05)+dots(u,v,-t*.05,6,.3,.01,.2,.05,a,blink=.05))
        pl*=smooth(.1,.6,v)
        pl*=(1-.8*sunMask)*p['plankton']
        out=1-(1-out)*(1-np.clip(hexc('#5CFFE4')*pl[...,None],0,1))
    if p['snow']>0:
        sn=(dots(u,v,t,18,.07,.012,.45,.2,a,sway=.3,var=True)+dots(u,v,t,34,.06,.009,.55,.35,a,sway=.25,var=True)+dots(u,v,t,60,.05,.006,.35,.35,a,sway=.2,var=True))
        sn*=(1-.6*deep)*p['snow']
        out=1-(1-out)*(1-np.clip(sn[...,None],0,1)*.85)
    if p['petals']>0:
        pt=(dots(u,v,-t*.3,8,.14,.02,1.2,.38,a,sway=.4,ellipse=True,spin=.3)+dots(u,v,-t*.3,14,.11,.015,1.0,.36,a,sway=.35,ellipse=True,spin=.3)+dots(u,v,-t*.3,26,.08,.01,.6,.3,a,sway=.3,ellipse=True,spin=.4))
        pt=np.clip(pt*p['petals']*smooth(.75,.05,v),0,1)
        lit=sunMask[...,None]
        backlit=out*(1-pt[...,None]*.5*(1-hexc('#E890AC')))
        screen=1-(1-out)*(1-hexc('#FF8FB8')*pt[...,None]*.95)
        out=backlit*lit+screen*(1-lit)
    out=np.clip(out,0,1)
    return c+(out-c)*p['mix']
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

def export(path):
    import json
    out={}
    for k in LOOKS:
        p=params(k); out[k]={kk:(p[kk] if kk in NUMS else p[kk]) for kk in COLS+NUMS}
    json.dump(out,open(path,'w'),indent=1)
