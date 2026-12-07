# Draws the Station Pressure watch screens for the Connect IQ store, following onUpdate in
# garmin/source/PressureApp.mc (fenix 7X layout, 2x). Usage: python3 watch.py <output dir>
import math, sys
from PIL import Image, ImageDraw, ImageFont
S=4; W=560  # supersample
F="/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"; FB="/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
def font(p,sz): return ImageFont.truetype(p, int(sz*S))
XT=font(F,29); SM=font(F,42); TINY=font(FB,30); NUM=font(FB,100); HOT=font(FB,140)
MARK=52
LT=(170,170,170); WHITE=(255,255,255); GREEN=(0,210,0); ORANGE=(255,128,0); RED=(255,0,0)
def render(page, L, out, deg=312, status="sent", pa=100430):
    n=W*S; img=Image.new("RGB",(n,n),(255,255,255)); d=ImageDraw.Draw(img)
    d.ellipse([0,0,n-1,n-1],fill=(58,58,58)); b=6*S; d.ellipse([b,b,n-1-b,n-1-b],fill=(0,0,0))
    w=h=W
    def P(v): return v*S
    def text(x,y,f,s,c,anchor="mm"): d.text((P(x),P(y)),s,font=f,fill=c,anchor=anchor)
    def circle(x,y,r,fill=None,outline=None,width=1): d.ellipse([P(x-r),P(y-r),P(x+r),P(y+r)],fill=fill,outline=outline,width=int(width*S))
    def pages(cur):
        r=MARK*0.18+1; ring=w/2-w*0.035-r; step=MARK*1.3/ring
        for i in range(2):
            a=math.pi+(i-0.5)*step; x=w/2+ring*math.cos(a); y=h/2-ring*math.sin(a)
            if i==cur: circle(x,y,r,fill=WHITE)
            else: circle(x,y,r,outline=LT,width=2)
    def stat(y):
        if status=="sent": text(w/2,y,XT,L["Sent"],GREEN)
        elif status=="offline":
            lab=L["Offline"]; s=MARK*0.62; gap=s/3; tw=d.textlength(lab,font=XT)/S
            width=s*0.6+gap+tw; x=w/2-width/2; pw=s*0.6; ph=s*0.9; top=y-ph/2
            d.rounded_rectangle([P(x),P(top),P(x+pw),P(top+ph)],radius=P(s/8),outline=LT,width=3*S)
            d.line([P(x+pw*0.35),P(top+ph-s/7),P(x+pw*0.65),P(top+ph-s/7)],fill=LT,width=3*S)
            d.line([P(x-s/10),P(top-s/10),P(x+pw+s/10),P(top+ph+s/10)],fill=LT,width=3*S)
            text(x+s*0.6+gap,y,XT,lab,LT,"lm")
    if page==0:
        text(w/2,h*0.24,XT,L["Station"],LT)
        text(w/2,h*0.42,NUM,"%.1f"%(pa/100),WHITE)
        text(w/2,h*0.58,SM,"hPa",WHITE)
        stat(h*0.76); text(w/2,h*0.86,XT,L["Hint"],LT); pages(0)
    else:
        y=h*0.40; lab=str(deg); text(w/2,y,HOT,lab,WHITE)
        tw=d.textlength(lab,font=HOT)/S; ring=140/12+1
        circle(w/2+tw/2+ring*1.2,y-140*0.28,ring,outline=WHITE,width=4)
        names=["N","NE","E","SE","S","SW","W","NW"]; text(w/2,h*0.555,XT,names[((deg+22)%360)//45],LT)
        text(w/2,h*0.78,XT,L["Aim"],LT); stat(h*0.68); pages(1)
        cx=cy=w/2; t=MARK*0.4; tip=h*0.02+6
        d.polygon([(P(cx),P(tip)),(P(cx-t*0.7),P(tip+t)),(P(cx+t*0.7),P(tip+t))],fill=ORANGE)
        d.line([P(cx),P(tip+t),P(cx),P(h*0.13)],fill=ORANGE,width=5*S)
        a=math.radians(-deg); sn=math.sin(a); cs=math.cos(a); o=w*0.485-4; i=w*0.435
        d.line([P(cx+o*sn),P(cy-o*cs),P(cx+i*sn),P(cy-i*cs)],fill=RED,width=6*S)
        r=w*0.38; nx=cx+r*sn; ny=cy-r*cs; circle(nx,ny,MARK*0.5,fill=(0,0,0)); text(nx,ny,TINY,"N",RED)
    img.resize((W,W),Image.LANCZOS).save(out)
EN=dict(Station="Station pressure",Sent="TRANSMITTED",Offline="NO CONNECTION",Hint="START: refresh",Aim="START: send")
PL=dict(Station="Ciśnienie stacyjne",Sent="PRZESŁANO",Offline="BRAK POŁĄCZENIA",Hint="START: odśwież",Aim="START: prześlij")
o=sys.argv[1]
for k,L in (("en",EN),("pl",PL)):
    render(0,L,f"{o}/screen-{k}-1-pressure.png")
    render(1,L,f"{o}/screen-{k}-2-compass.png")
    render(1,L,f"{o}/screen-{k}-3-no-connection.png",deg=47,status="offline")
