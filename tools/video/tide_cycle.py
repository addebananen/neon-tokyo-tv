import sys,subprocess,numpy as np,cv2
sys.path.insert(0,__import__('os').path.dirname(__file__)); from tide import tide, params, blend, nearness
# python3 tide_cycle.py out.mp4 [depth8.npy [width]]: with the film's depth (depth_film.py) the relight works in layers
DEPTH=np.load(sys.argv[2],mmap_mode='r') if len(sys.argv)>2 else None
W=int(sys.argv[3]) if len(sys.argv)>3 else 640; H=W*9//16; FPS=24; DUR=26
if DEPTH is not None:
    _s=np.asarray(DEPTH[::10],np.float32); LO,HI=np.percentile(_s,2),np.percentile(_s,99.5)
def depth_at(sec):
    f=(sec*8)%DEPTH.shape[0]; a=int(f); b=(a+1)%DEPTH.shape[0]; k=f-a
    d=np.asarray(DEPTH[a],np.float32)*(1-k)+np.asarray(DEPTH[b],np.float32)*k
    return nearness(np.clip((d-LO)/(HI-LO),0,1))
keys=[(0,'night'),(3,'predawn'),(5,'dawn'),(7.5,'day'),(9.5,'day'),(12,'golden'),(14,'dusk'),(16,'night'),(18,'night'),(19.5,'winter'),(22,'winter'),(23.5,'sakura'),(26.1,'sakura')]
labels={'night':'00:30 night','predawn':'05:45 blue hour','dawn':'07:30 dawn','day':'12:00 day','golden':'15:30 golden hour','dusk':'17:00 dusk','winter':'januari: winter','sakura':'april: sakura'}
src=subprocess.Popen(['ffmpeg','-v','error','-ss','2','-i',__import__('os').path.join(__import__('os').path.dirname(__file__),'../../app/src/main/res/raw/home_style_deepblue.mp4'),'-vf',f'fps={FPS},scale={W}:{H}','-f','rawvideo','-pix_fmt','rgb24','-'],stdout=subprocess.PIPE)
out=subprocess.Popen(['ffmpeg','-v','error','-y','-f','rawvideo','-pix_fmt','rgb24','-s',f'{W}x{H}','-r',str(FPS),'-i','-','-c:v','libx264','-crf','20','-pix_fmt','yuv420p',sys.argv[1] if len(sys.argv)>1 else 'tide-cycle.mp4'],stdin=subprocess.PIPE)
for i in range(FPS*DUR):
    t=i/FPS
    raw=src.stdout.read(W*H*3)
    c=np.frombuffer(raw,np.uint8).reshape(H,W,3).astype(np.float32)/255
    for j in range(len(keys)-1):
        if keys[j][0]<=t<keys[j+1][0]: a,b=keys[j],keys[j+1]; break
    f=(t-a[0])/(b[0]-a[0]); f=f*f*(3-2*f)
    o=tide(c,blend(params(a[1]),params(b[1]),f),t=t,depth=depth_at(2+t) if DEPTH is not None else None)
    img=(np.clip(o,0,1)*255).astype(np.uint8).copy()
    lab=labels[a[1] if f<.5 else b[1]]
    cv2.putText(img,lab,(16*W//640,H-20*W//640),cv2.FONT_HERSHEY_SIMPLEX,.6*W/640,(255,255,255),max(1,W//640),cv2.LINE_AA)
    out.stdin.write(img.tobytes())
out.stdin.close(); out.wait()
