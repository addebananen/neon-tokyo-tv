import sys,subprocess,numpy as np,cv2
sys.path.insert(0,__import__('os').path.dirname(__file__)); from tide import tide, params, blend
W,H=640,360; FPS=24; DUR=26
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
    o=tide(c,blend(params(a[1]),params(b[1]),f),t=t)
    img=(np.clip(o,0,1)*255).astype(np.uint8).copy()
    lab=labels[a[1] if f<.5 else b[1]]
    cv2.putText(img,lab,(16,340),cv2.FONT_HERSHEY_SIMPLEX,.6,(255,255,255),1,cv2.LINE_AA)
    out.stdin.write(img.tobytes())
out.stdin.close(); out.wait()
