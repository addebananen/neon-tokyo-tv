"""
A stand-in for the box's phone remote server (PhoneRemoteServer), for web/test/remote-page.test.cjs:
the page as the box serves it, and made-up answers for what it asks. Usage: remote-mock.py PORT [os|tv]
("os": the Neon Tokyo OS box, with links, the room, sharing and its own search; "tv": the Google
TV app; "signin": an OS box with a sign-in on the TV, whose password field comes 0.5 s after Go on
the email; "grid": an OS box with Netflix's letter grid in front, no text field; "down": an OS box
that doesn't answer the page's first hello, as if the TV were off, and answers from then on;
"door": an OS box where the code "tonight" rings, and the house's phone, key "test", lets in). Env SHARE_STATE
(default mirroring) is what the box's receiver does in the events.
"""
import json, http.server, os, sys, threading, time
ROOT=os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "remote")
PORT=int(sys.argv[1]) if len(sys.argv) > 1 else 8198
KIND=sys.argv[2] if len(sys.argv) > 2 else "os"
# (signin/grid: states pushed to the open event streams as the page posts)
PUSH=threading.Condition(); QUEUE=[]
def push(state, after=0.0):
    def go():
        time.sleep(after)
        with PUSH: QUEUE.append(state); PUSH.notify_all()
    threading.Thread(target=go, daemon=True).start()
SIGNIN=dict(name="Neon Tokyo",appLabel="Disney+",app="com.disney.disneyplus",dpad=True,own=False,field=dict(text="",hint="Email",password=False,app="Disney+"))
PASSWORD=dict(SIGNIN,field=dict(text="",hint="Password",password=True,app="Disney+"))
GRID=dict(name="Neon Tokyo",appLabel="Netflix",app="com.netflix.ninja",dpad=True,own=False)
# ("lit": another Home on the TV with each POST to /mock/look, its light as PhoneLook.kt says it)
HOME=dict(name="Neon Tokyo",own=True,volume=dict(level=9,max=15,muted=False),playing=dict(title="Plastic Love",artist="Mariya Takeuchi",app="YouTube Music",playing=True,pos=74000,length=291000))
# ("door": who rings, what they were told, who is in)
DOOR=dict(ring=None,answer="wait",guests=[])
DOOR_LOCK=threading.Condition()
def door_says():
    return ("event: door\ndata: "+json.dumps(dict(guests=DOOR["guests"],**(dict(ring=DOOR["ring"]) if DOOR["ring"] else {})))+"\n\n").encode()
PRESSED=[] # the keys pressed and what was typed, in order (/mock/pressed)
# (the card's line, /api/card: a film that plays on, answers its keys, and can be changed by POST /mock/card)
CARD=dict(name="Living room",volume=dict(level=9,max=25,muted=False),playing=dict(title="Night Train to Hakodate",artist="Neon Tokyo",kind="film",art="a1",on=True,duration=6540000,position=1523000,speed=1,seek=True))
CARD_AT=[time.time()]; CARD_LOCK=threading.Condition(); CARD_TURN=[0]
def card_now():
    c=json.loads(json.dumps(CARD)); p=c.get("playing")
    if p and p["on"]: p["position"]=int(p["position"]+(time.time()-CARD_AT[0])*1000)
    return c
def card_key(k):
    with CARD_LOCK:
        p=CARD.get("playing"); v=CARD["volume"]
        if p:
            now=card_now()["playing"]["position"]; CARD_AT[0]=time.time(); p["position"]=now
            if k=="play": p["on"]=True
            if k=="pause": p["on"]=False
            if k=="playpause": p["on"]=not p["on"]
            if k=="back10": p["position"]=max(0,now-10000)
            if k=="fwd10": p["position"]=min(p["duration"],now+10000)
        if k=="volup": v["level"]=min(v["max"],v["level"]+1)
        if k=="voldown": v["level"]=max(0,v["level"]-1)
        CARD_TURN[0]+=1; CARD_LOCK.notify_all()
SOUND=[]   # who took the sound along, and when they let go
DOWN=[1 if KIND=="down" else 0]
class H(http.server.BaseHTTPRequestHandler):
    def log_message(self,*a): pass
    def send(self,code,ct,body):
        self.send_response(code); self.send_header("Content-Type",ct); self.send_header("Content-Length",str(len(body))); self.end_headers(); self.wfile.write(body)
    def do_GET(self):
        p=self.path.split("?")[0]
        if p=="/api/hello" and DOWN[0] and self.headers.get("X-Neon-Key"):
            DOWN[0]-=1; return self.send(503,"text/plain",b"away")
        if p=="/api/hello" and KIND=="door":
            k=self.headers.get("X-Neon-Key"); guest=k=="g.emma" and bool(DOOR["guests"])
            return self.send(200,"application/json",json.dumps(dict(name="Neon Tokyo",paired=k=="test" or guest,guest=guest,links=True,watch=True,share=True,os=True,find=True,photos=True,me="#86ff6a" if guest else "#ff6ad5",invite=not guest)).encode())
        if p=="/api/events" and KIND=="door":
            self.send_response(200); self.send_header("Content-Type","text/event-stream"); self.end_headers()
            try:
                self.wfile.write(("event: state\ndata: "+json.dumps(dict(name="Neon Tokyo",own=True))+"\n\n").encode())
                if "g.emma" in self.path: self.wfile.flush(); threading.Event().wait(60); return
                while True:
                    self.wfile.write(door_says()); self.wfile.flush()
                    with DOOR_LOCK: DOOR_LOCK.wait(timeout=20)
            except Exception: return
        if p=="/mock/pressed": return self.send(200,"application/json",json.dumps(PRESSED).encode())
        if p=="/api/art":
            f=os.environ.get("ART_DIR",os.path.join(os.path.dirname(os.path.abspath(__file__)),"art"))
            from urllib.parse import parse_qs
            g=os.path.join(f,os.path.basename(parse_qs(self.path.split("?",1)[1]).get("id",["a1"])[0])+".jpg")
            return self.send(200,"image/jpeg",open(g,"rb").read()) if os.path.exists(g) else self.send(404,"text/plain",b"no")
        if p=="/api/card":
            self.send_response(200); self.send_header("Content-Type","text/event-stream"); self.end_headers()
            try:
                while True:
                    self.wfile.write(("event: card\ndata: "+json.dumps(card_now())+"\n\n").encode()); self.wfile.flush()
                    with CARD_LOCK:
                        t=CARD_TURN[0]
                        while CARD_TURN[0]==t:
                            if not CARD_LOCK.wait(timeout=20): self.wfile.write(b": ping\n\n"); self.wfile.flush()
            except Exception: return
        if p=="/api/state" and "card" in self.path: return self.send(200,"application/json",json.dumps(card_now()).encode())
        if p=="/api/hello" and "ask=" in self.path:
            # (the box's proof that it knows the phone's key, PhoneCard.proof; the stand-in's key is "testkey")
            import hmac, hashlib
            word=self.path.split("ask=",1)[1].split("&")[0]
            return self.send(200,"application/json",json.dumps(dict(name="Living room",paired=False,os=True,card=True,proof=hmac.new(os.environ.get("MOCK_KEY","testkey").encode(),("neon-card:"+word).encode(),hashlib.sha256).hexdigest())).encode())
        if p=="/api/hello": return self.send(200,"application/json",json.dumps(dict(name="Neon Tokyo",paired=True,pairing=False,version="x",links=True,watch=True,share=True,os=True,find=True,photos=True,sound=True,timer=True,card=True,app="app/neon-remote.apk",me="#ff6ad5",invite=True,**(dict(local=f"neontokyo.local:{os.environ.get('NAME_PORT') or PORT}") if KIND=="os" else {})) if KIND!="tv" else dict(name="Living room TV",paired=True,pairing=False,version="x")).encode())
        if p=="/api/invite":
            # (a real code, made by QrSvg for a made-up address, so a test can read it back)
            qr=open(os.path.join(os.path.dirname(os.path.abspath(__file__)),"invite-qr.svg")).read()
            return self.send(200,"application/json",json.dumps(dict(url="http://192.168.1.57:8765/#k=Zq3x9VbN2pLr7TfK",qr=qr)).encode())
        if p=="/api/state": return self.send(200,"application/json",b'{"name":"Neon Tokyo","app":"Home"}')
        if p=="/api/events" and KIND in ("signin","grid","lit"):
            self.send_response(200); self.send_header("Content-Type","text/event-stream"); self.end_headers()
            seen=len(QUEUE)
            try:
                self.wfile.write(("event: state\ndata: "+json.dumps(SIGNIN if KIND=="signin" else HOME if KIND=="lit" else GRID)+"\n\n").encode()); self.wfile.flush()
                while True:
                    with PUSH:
                        PUSH.wait(timeout=1.0)
                        new=QUEUE[seen:]; seen=len(QUEUE)
                    for st in new: self.wfile.write(("event: state\ndata: "+json.dumps(st)+"\n\n").encode()); self.wfile.flush()
            except Exception: return
        if p=="/api/events":
            self.send_response(200); self.send_header("Content-Type","text/event-stream"); self.end_headers(); self.wfile.write(b'event: state\ndata: {"name":"Neon Tokyo","room":true,"appLabel":"YouTube","volume":{"level":9,"max":15,"muted":false},"playing":{"title":"Midnight Pretenders","artist":"Tomoko Aran","app":"YouTube Music","kind":"youtube","art":"a2","on":true,"duration":265000,"position":83000,"speed":1,"seek":true,"here":true},"sound":true,"share":{"state":"'+os.environ.get("SHARE_STATE","mirroring").encode()+b'","on":true}}\n\n'); self.wfile.flush(); threading.Event().wait(60); return
        if p=="/api/sound":
            # (what the TV plays, as a stream without an end: here a quiet tone as WAV, which every test browser knows)
            import math, struct
            SOUND.append(self.path)
            self.send_response(200); self.send_header("Content-Type","audio/wav"); self.end_headers()
            try:
                self.wfile.write(b"RIFF\xff\xff\xff\x7fWAVEfmt "+struct.pack("<IHHIIHH",16,1,1,16000,32000,2,16)+b"data\xff\xff\xff\x7f")
                n=0
                while True:
                    self.wfile.write(b"".join(struct.pack("<h",int(900*math.sin(2*math.pi*220*(n+i)/16000))) for i in range(3200))); self.wfile.flush(); n+=3200
                    if n>16000: time.sleep(.2)
            except Exception: SOUND.append("gone"); return
        if p=="/mock/sound": return self.send(200,"application/json",json.dumps(SOUND).encode())
        if p=="/api/apps": return self.send(200,"application/json",json.dumps(dict(apps=[dict(pkg=p,label=l) for p,l in [("com.neontokyo.youtube","YouTube"),("com.spotify.tv.android","Spotify"),("com.google.android.youtube.tvmusic","YT Music"),("com.lumera.app","Neon Tokyo"),("com.limelight","Moonlight"),("com.retroarch","RetroArch"),("com.android.vending","Play Store"),("com.plexapp.android","Plex")]])).encode())
        if p=="/api/find":
            T=[("tt1160419","movie","Dune","2021","#c8873e"),("tt15239678","movie","Dune: Part Two","2024","#b5652d"),("tt0087182","movie","Dune","1984","#6b4a8f"),("tt0142032","series","Frank Herbert's Dune","2000–","#2f6f8f"),("tt10466872","series","Dune: Prophecy","2024–","#3c3f7a")]
            V=[("a1","Dune: Part Two | Official Trailer","Warner Bros.","2:58","#d89a4a"),("a2","The Making of Dune: Part Two","Behind the scenes","14:21","#4a7ad8"),("a3","Dune explained in 10 minutes","Screen Junkies","10:02","#8a4ad8")]
            CH=[dict(id="c1",name="SVT1 HD",now="Dune: Part Two",logo="/mockimg?c=1f6fd1&w=96&h=64"),dict(id="c2",name="Dune TV",now="Desert nights"),dict(id="c3",name="SF-kanalen",logo="/missing-logo.png")]
            NOW=int(time.time()*1000)
            SH=[dict(id="c4",channel="Kanal 5",title="Dune",start=NOW-1800000,stop=NOW+3600000,on=True,reminded=False),dict(id="c5",channel="SVT2",title="Dune: the making of",start=NOW+7200000,stop=NOW+10800000,on=False,reminded=False)]
            G=[dict(key="pc:spice",title="Dune: Spice Wars",where="Gaming PC",pc=True),dict(key="retro:md:dune2",title="Dune II: Battle for Arrakis",where="Mega Drive",pc=False)]
            # ("hockey": only a programme fits, nothing else)
            if "q=hockey" in self.path:
                HK=[dict(id="c6",channel="C More Hockey",title="Hockey: Luleå – Skellefteå",start=NOW+3600000,stop=NOW+12600000,on=False,reminded=False)]
                return self.send(200,"application/json",json.dumps(dict(q="hockey",local="local=1" in self.path,apps=[],games=[],channels=[],shows=HK,**({} if "local=1" in self.path else dict(titles=[],videos=[])))).encode())
            # (the box's quick answer at once; the full one as slow as Cinemeta and YouTube make it)
            if "local=1" in self.path: return self.send(200,"application/json",json.dumps(dict(q="dune",local=True,apps=[],games=G,channels=CH,shows=SH)).encode())
            threading.Event().wait(1.6)
            body=dict(q="dune",channels=CH,shows=SH,apps=[],games=[dict(key="pc:spice",title="Dune: Spice Wars",where="Gaming PC",pc=True),dict(key="retro:md:dune2",title="Dune II: Battle for Arrakis",where="Mega Drive",pc=False)],titles=[dict(id=i,type=t,name=n,year=y,poster="/mockimg?c="+c[1:]+"&w=200&h=300",link="https://www.imdb.com/title/"+i+"/") for i,t,n,y,c in T],
                      videos=[dict(id=i,title=n,channel=ch,thumb="/mockimg?c="+c[1:]+"&w=320&h=180",length=l,link="https://youtu.be/"+i) for i,n,ch,l,c in V])
            return self.send(200,"application/json",json.dumps(body).encode())
        if p=="/api/icon":
            # (drawn stand-ins: most apps have a wide banner, some only a square icon, one none at all)
            from urllib.parse import parse_qs
            pkg=parse_qs(self.path.split("?",1)[1]).get("pkg",[""])[0]; c=["#c4302b","#1db954","#7a5cff","#1f6fd1","#e5a00d","#3a7d8c"][sum(pkg.encode())%6]
            if "plex" in pkg: return self.send(404,"text/plain",b"no")
            w,h=(192,192) if "retro" in pkg or "moonlight" in pkg.lower() or "limelight" in pkg else (320,180)
            return self.send(200,"image/svg+xml",f'<svg xmlns="http://www.w3.org/2000/svg" width="{w}" height="{h}"><rect width="{w}" height="{h}" rx="{0 if w>h else 40}" fill="#10131c"/><rect width="{w}" height="{h}" rx="{0 if w>h else 40}" fill="{c}" opacity=".85"/><circle cx="{w/2}" cy="{h/2}" r="{h*.27}" fill="#fff"/><path d="M{w/2-h*.08} {h/2-h*.13}l{h*.24} {h*.13}l-{h*.24} {h*.13}z" fill="{c}"/></svg>'.encode())
        if p=="/mockimg":
            from urllib.parse import parse_qs
            a=parse_qs(self.path.split("?",1)[1]); c="#"+a["c"][0]; w=int(a["w"][0]); h=int(a["h"][0]); r=min(w,h)*0.28
            svg=f'<svg xmlns="http://www.w3.org/2000/svg" width="{w}" height="{h}"><defs><linearGradient id="g" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="{c}"/><stop offset="1" stop-color="#0b1020"/></linearGradient></defs><rect width="{w}" height="{h}" fill="url(#g)"/><circle cx="{w/2}" cy="{h*0.42}" r="{r}" fill="#ffffff" fill-opacity=".35"/></svg>'
            return self.send(200,"image/svg+xml",svg.encode())
        if p.startswith("/fonts/") or p.startswith("/icons/"):
            # (the box serves the web app's fonts and icons beside the page, as its assets pack them)
            g=os.path.join(os.path.dirname(ROOT), p.lstrip("/"))
            if os.path.exists(g): return self.send(200,"font/woff2" if g.endswith(".woff2") else "image/png",open(g,"rb").read())
        f=os.path.join(ROOT, p.lstrip("/") or "index.html")
        if os.path.isdir(f): f=os.path.join(f,"index.html")
        if os.path.exists(f):
            ct="text/html" if f.endswith(".html") else "text/css" if f.endswith(".css") else "application/javascript" if f.endswith(".js") else "application/octet-stream"
            return self.send(200,ct,open(f,"rb").read())
        self.send(404,"text/plain",b"no")
    def do_POST(self):
        if KIND=="door" and self.path in ("/api/knock","/api/door","/api/bye"):
            b=json.loads(self.rfile.read(int(self.headers.get("Content-Length",0) or 0)) or b"{}"); out=dict(result="ok")
            with DOOR_LOCK:
                if self.path=="/api/knock" and "id" in b: out=dict(result=DOOR["answer"],**(dict(k="g.emma") if DOOR["answer"]=="in" else {}))
                elif self.path=="/api/knock":
                    if b.get("g")!="tonight": out=dict(result="old")
                    else: DOOR.update(ring=dict(id="r1",name=b.get("name",""),color="#86ff6a",**(dict(pic=b["pic"]) if len(b.get("pic",""))<14000 and b.get("pic") else {})),answer="wait"); out=dict(result="wait",id="r1",color="#86ff6a")
                elif self.path=="/api/bye" or "bye" in b: DOOR["guests"]=[]
                elif DOOR["ring"]:
                    if b.get("yes"): DOOR["guests"]=[dict(DOOR["ring"],awake=True)]
                    DOOR.update(ring=None,answer="in" if b.get("yes") else "no")
                else: out=dict(result="none")
                DOOR_LOCK.notify_all()
            return self.send(200,"application/json",json.dumps(out).encode())
        if self.path=="/mock/card":
            b=json.loads(self.rfile.read(int(self.headers.get("Content-Length",0) or 0)) or b"{}")
            with CARD_LOCK:
                if "playing" in b and not b["playing"]: CARD.pop("playing",None)
                elif "playing" in b: CARD["playing"]=b["playing"]; CARD_AT[0]=time.time()
                CARD_TURN[0]+=1; CARD_LOCK.notify_all()
            return self.send(200,"application/json",b"{}")
        if self.path in ("/api/key","/api/seek"):
            b=json.loads(self.rfile.read(int(self.headers.get("Content-Length",0) or 0)) or b"{}"); PRESSED.append(b.get("key") or "seek %s"%b.get("to"))
            if "to" in b:
                with CARD_LOCK:
                    if CARD.get("playing"): CARD["playing"]["position"]=b["to"]; CARD_AT[0]=time.time()
                    CARD_TURN[0]+=1; CARD_LOCK.notify_all()
            else: card_key(b.get("key"))
            return self.send(200,"application/json",b'{"result":"ok"}')
        if self.path=="/api/quiet":
            b=json.loads(self.rfile.read(int(self.headers.get("Content-Length",0) or 0)) or b"{}"); SOUND.append("quiet" if b.get("on") else "loud")
            return self.send(200,"application/json",b'{"result":"ok"}')
        if self.path=="/mock/look":
            push(dict(HOME,look=json.loads(self.rfile.read(int(self.headers.get("Content-Length",0) or 0)) or b"{}")))
            return self.send(200,"application/json",b"{}")
        if self.path.split("?")[0]=="/api/text":
            n=int(self.headers.get("Content-Length",0) or 0); raw=self.rfile.read(n) if n else b"{}"
            try: b=json.loads(raw or b"{}")
            except Exception: b={}
            PRESSED.append("text %s"%b.get("text",""))
            # (Go on the email: the TV's password field comes up half a second later)
            if KIND=="signin" and b.get("submit"): push(PASSWORD, 0.5)
            return self.send(200,"application/json",json.dumps(dict(result="keys" if KIND=="grid" else "field")).encode())
        if self.path.split("?")[0]=="/api/share":
            n=int(self.headers.get("Content-Length",0) or 0); raw=self.rfile.read(n) if n else b"{}"
            try: b=json.loads(raw or b"{}")
            except Exception: b={}
            if os.environ.get("SHARE_OFF") and not b.get("turnOn"): return self.send(200,"application/json",json.dumps(dict(result="off",name="Neon Tokyo",how="Screen sharing is off on the TV. Tap again to turn it on")).encode())
            return self.send(200,"application/json",json.dumps(dict(result="ok",name="Neon Tokyo",how="Open Control Center, tap Screen Mirroring and pick Neon Tokyo")).encode())
        if self.path.split("?")[0]=="/api/photo":
            left=int(self.headers.get("Content-Length",0) or 0); got=left
            while left>0:
                b=self.rfile.read(min(left,65536))
                if not b: break
                left-=len(b)
            return self.send(200,"application/json",json.dumps(dict(result="ok",id="0"*32,**(dict(table=True) if self.headers.get("X-Table") else {})) if got>100 else dict(result="none",why="The box can't read this kind of picture")).encode())
        if self.path.split("?")[0]=="/api/wall": time.sleep(0.4); return self.send(200,"application/json",b'{"result":"ok"}')
        if self.path.split("?")[0]=="/api/remind": return self.send(200,"application/json",b'{"result":"on"}')
        self.send(200,"application/json",b'{"result":"ok"}')
http.server.ThreadingHTTPServer((os.environ.get("MOCK_HOST","127.0.0.1"),PORT),H).serve_forever()
