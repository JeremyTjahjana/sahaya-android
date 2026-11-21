#!/usr/bin/env python3
"""SAHAYA — offline static design authoring, NOT an app implementation.
Shared vector/raster commands; Pillow only; no network or installed services.
Run: python '/absolute/path/to/Desain/scripts/render_sahaya.py'
"""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont, PngImagePlugin
from PIL import __version__ as PILLOW_VERSION
from xml.sax.saxutils import escape
import xml.etree.ElementTree as ET
import hashlib, json, shutil, sys

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'Aset'
OUT.mkdir(parents=True, exist_ok=True)
REFERENCE = Path('/home/jeremy-tjahjana/.hermes/cache/documents/native-inputs/148dbdd51ffc753f68203e758caa4ff8024a17ef454136f7560404d557734958/dashboard_20261121_145029_25c33e9e_image_0bf44f.png')
FONTS = {'regular': Path('/usr/share/fonts/truetype/noto/NotoSans-Regular.ttf'), 'bold': Path('/usr/share/fonts/truetype/noto/NotoSans-Bold.ttf')}
W, H, SCALE = 412, 928, 2
C = {'brand':'#00C853', 'primary':'#006B3C', 'ink':'#143A2A', 'muted':'#496357', 'white':'#FFFFFF', 'mint':'#E8F5EC', 'paper':'#F4F8F4', 'line':'#BACDC3', 'outline':'#7B9485', 'map':'#E6EEE7', 'block':'#D5E3D8', 'park':'#C5DEBE', 'water':'#BFDFE7', 'amber':'#FFF1CA', 'on_amber':'#644700'}
AUTHOR = 'Hermes Agent / Nous Research — authoring prosedural SVG + Pillow; bukan tangkapan aplikasi'
PROVENANCE = 'Mockup statis SAHAYA; semua peta, POI, jadwal, cuaca dan angka adalah ilustrasi. Referensi hanya untuk tata visual; tanpa logo, foto, atau elemen booking Gojek.'
NAMES = ['01-personalisasi', '02-persiapan', '03-sesi-aktif', '04-tempat-rehat', '05-kontribusi']
ALL_TEXT, ALL_TARGETS, FLOWS, BOARD_TEXT = [], [], [], []

def digest(p): return hashlib.sha256(Path(p).read_bytes()).hexdigest()
def lum(c):
    rgb = [int(c[i:i+2],16)/255 for i in (1,3,5)]
    return sum(v*k for v,k in zip([(v/12.92 if v<=.04045 else ((v+.055)/1.055)**2.4) for v in rgb], [.2126,.7152,.0722]))
def contrast(a,b):
    x,y=sorted([lum(a),lum(b)])
    return (y+.05)/(x+.05)
def font(size,bold=False,scale=SCALE): return ImageFont.truetype(str(FONTS['bold' if bold else 'regular']),round(size*scale))

class Canvas:
    def __init__(self,name):
        self.name=name
        self.im=Image.new('RGB',(W*SCALE,H*SCALE),C['paper'])
        self.draw=ImageDraw.Draw(self.im)
        self.svg=[]
        self.rect(0,0,W,H,C['paper'])
        self.rect(0,36,W,892,C['white'])
        self.text(206,22,'Mockup statis • data contoh',12,C['muted'],anchor='middle',bg=C['paper'])
        self.text(24,65,'09.41',13,C['ink'],True)
        self.line([(332,62),(332,58)],C['ink'],2)
        self.line([(338,62),(338,55)],C['ink'],2)
        self.line([(344,62),(344,52)],C['ink'],2)
        self.rect(358,52,25,12,None,3,C['ink'],1.5)
        self.rect(361,55,17,6,C['ink'],1)
        self.rect(384,56,2,4,C['ink'],1)
        self.rect(156,911,100,4,C['ink'],2)
    def rect(self,x,y,w,h,fill,r:float=0,stroke=None,sw:float=1):
        xy=[round(x*SCALE),round(y*SCALE),round((x+w)*SCALE),round((y+h)*SCALE)]
        self.draw.rounded_rectangle(xy,radius=round(r*SCALE),fill=fill,outline=stroke,width=max(1,round(sw*SCALE)))
        self.svg.append(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{r}" fill="{fill or "none"}" stroke="{stroke or "none"}" stroke-width="{sw}"/>')
    def circle(self,x,y,r,fill=None,stroke=None,sw:float=1):
        self.draw.ellipse([(x-r)*SCALE,(y-r)*SCALE,(x+r)*SCALE,(y+r)*SCALE],fill=fill,outline=stroke,width=max(1,round(sw*SCALE)))
        self.svg.append(f'<circle cx="{x}" cy="{y}" r="{r}" fill="{fill or "none"}" stroke="{stroke or "none"}" stroke-width="{sw}"/>')
    def line(self,pts,color=None,width:float=2):
        color=color or C['ink']
        self.draw.line([(round(x*SCALE),round(y*SCALE)) for x,y in pts],fill=color,width=round(width*SCALE),joint='curve')
        # Round caps are authored as circles in both outputs.
        self.svg.append(f'<polyline points="{" ".join(f"{x},{y}" for x,y in pts)}" fill="none" stroke="{color}" stroke-width="{width}" stroke-linejoin="round"/>')
        for x,y in (pts[0],pts[-1]): self.circle(x,y,width/2,color)
    def polygon(self,pts,fill):
        self.draw.polygon([(x*SCALE,y*SCALE) for x,y in pts],fill=fill)
        self.svg.append(f'<polygon points="{" ".join(f"{x},{y}" for x,y in pts)}" fill="{fill}"/>')
    def text(self,x,y,s,size=16,color=None,bold=False,anchor='start',bg=None,maxw=None):
        color=color or C['ink']; bg=bg or C['white']
        f=font(size,bold); width=self.draw.textlength(s,font=f)/SCALE
        left=x-(width/2 if anchor=='middle' else width if anchor=='end' else 0)
        bbox=self.draw.textbbox((left*SCALE,y*SCALE),s,font=f,anchor='ls')
        bounds=[v/SCALE for v in bbox]
        assert bounds[0]>=0 and bounds[1]>=0 and bounds[2]<=W and bounds[3]<=H, (self.name,s,bounds)
        if maxw is not None: assert width<=maxw, (self.name,s,width,maxw)
        ratio=contrast(color,bg)
        assert ratio>=4.5, (self.name,s,ratio)
        self.draw.text((left*SCALE,y*SCALE),s,font=f,fill=color,anchor='ls')
        self.svg.append(f'<text x="{x}" y="{y}" fill="{color}" font-size="{size}" font-weight="{700 if bold else 400}" text-anchor="{anchor}" font-family="Noto Sans, sans-serif">{escape(s)}</text>')
        ALL_TEXT.append({'screen':self.name,'text':s,'bounds':bounds,'size':size,'contrast':round(ratio,3),'foreground':color,'background':bg})
    def para(self,x,y,s,width,size=16,color=None,bold=False,leading=23,bg=None):
        words=s.split(); rows=[]; row=''
        for word in words:
            new=(row+' '+word).strip()
            if font(size,bold,1).getlength(new)>width:
                assert row; rows.append(row); row=word
            else: row=new
        if row: rows.append(row)
        for i,row in enumerate(rows): self.text(x,y+i*leading,row,size,color,bold,bg=bg,maxw=width)
        return y+(len(rows)-1)*leading
    def target(self,label,x,y,w,h):
        assert w>=48 and h>=48,(label,w,h)
        assert x>=0 and y>=80 and x+w<=412 and y+h<=900,(label,x,y,w,h)
        ALL_TARGETS.append({'screen':self.name,'label':label,'bounds':[x,y,x+w,y+h]})
    def block(self,label,start,end):
        FLOWS.append({'screen':self.name,'label':label,'start':start,'end':end})
    def icon(self,name,x,y,color=None,size=24):
        color=color or C['ink']; u=size/24
        def L(p): self.line([(x+a*u,y+b*u) for a,b in p],color,1.8*u)
        def R(a,b,w,h,r=0): self.rect(x+a*u,y+b*u,w*u,h*u,None,r*u,color,1.8*u)
        def O(a,b,r): self.circle(x+a*u,y+b*u,r*u,None,color,1.8*u)
        if name=='back': L([(15,5),(8,12),(15,19)]); L([(8,12),(21,12)])
        elif name=='chevron': L([(9,5),(16,12),(9,19)])
        elif name=='down': L([(6,9),(12,15),(18,9)])
        elif name=='check': L([(5,12),(10,17),(19,7)])
        elif name=='clock': O(12,12,9); L([(12,6),(12,12),(16,14)])
        elif name=='pin': O(12,9,6); O(12,9,2); L([(6,10),(7,15),(12,21),(17,15),(18,10)])
        elif name=='locate': O(12,12,7); O(12,12,2); L([(12,1),(12,5)]); L([(12,19),(12,23)]); L([(1,12),(5,12)]); L([(19,12),(23,12)])
        elif name=='layers': L([(2,8),(12,3),(22,8),(12,13),(2,8)]); L([(3,13),(12,18),(21,13)]); L([(3,18),(12,23),(21,18)])
        elif name=='bell': L([(5,16),(7,13),(7,9),(9,5),(15,5),(17,9),(17,13),(19,16),(5,16)]); L([(10,20),(14,20)])
        elif name=='weather': L([(3,15),(3,12),(6,9),(10,9),(12,6),(16,6),(20,10),(21,15),(3,15)]); L([(7,19),(6,22)]); L([(14,19),(13,22)])
        elif name=='coat': L([(8,4),(8,7),(12,10),(16,7),(16,4),(22,10),(19,14),(17,12),(17,22),(7,22),(7,12),(5,14),(2,10),(8,4)]); L([(12,11),(12,21)])
        elif name=='bottle': R(8,8,8,14,2); R(9,3,6,5,1); L([(8,14),(16,14)])
        elif name=='shield': L([(12,2),(21,6),(20,15),(17,19),(12,22),(7,19),(4,15),(3,6),(12,2)]); L([(8,11),(11,14),(16,8)])
        elif name=='toilet': R(4,4,8,8,2); R(4,13,16,5,2); L([(8,18),(8,22),(17,22),(17,18)])
        elif name=='parking': R(3,3,18,18,3); L([(9,18),(9,7),(14,7),(16,9),(16,11),(14,13),(9,13)])
        elif name=='tree': L([(12,2),(4,12),(8,12),(3,18),(21,18),(16,12),(20,12),(12,2)]); L([(12,18),(12,23)])
        elif name=='nav': L([(3,10),(21,3),(14,21),(11,13),(3,10)])
        elif name=='cup': R(3,5,13,12,2); L([(16,7),(21,7),(21,12),(16,12)]); L([(4,21),(17,21)])
        elif name=='info': O(12,12,9); L([(12,11),(12,17)]); O(12,7,.5)
        elif name=='pause': R(6,5,4,14,1); R(14,5,4,14,1)
        else: raise ValueError(name)
    def button(self,x,y,w,label,primary=True,icon=None):
        h=56; bg=C['primary'] if primary else C['white']; fg=C['white'] if primary else C['primary']
        self.rect(x,y,w,h,bg,28, None if primary else C['primary'],1.4)
        if icon:
            self.icon(icon,x+22,y+16,fg); self.text(x+w/2+12,y+35,label,16,fg,True,'middle',bg=bg,maxw=w-66)
        else: self.text(x+w/2,y+35,label,16,fg,True,'middle',bg=bg,maxw=w-32)
        self.target(label,x,y,w,h)
    def chip(self,x,y,w,label,selected=False,icon=False):
        bg=C['mint'] if selected else C['white']; fg=C['primary'] if selected else C['muted']
        self.rect(x,y,w,48,bg,14,C['primary'] if selected else C['outline'],1.3)
        if icon: self.icon('check',x+12,y+13,fg,21)
        self.text(x+w/2+(10 if icon else 0),y+31,label,15,fg,selected,'middle',bg=bg,maxw=w-(44 if icon else 16))
        self.target(label,x,y,w,48)
    def sheet(self,y):
        self.rect(0,y,W,928-y,C['white'],28)
        self.rect(0,y+30,W,928-y-30,C['white'])
        self.rect(182,y+12,48,4,C['line'],2)
    def brand(self,subtitle=None):
        self.circle(30,104,6,C['brand'])
        self.text(46,113,'SAHAYA',23,C['ink'],True)
        if subtitle: self.text(388,110,subtitle,14,C['primary'],True,'end')
    def save(self):
        self.rect(156,911,100,4,C['ink'],2)
        meta=PngImagePlugin.PngInfo(); meta.add_text('Author',AUTHOR); meta.add_text('Description',PROVENANCE)
        self.im.save(OUT/(self.name+'.png'),pnginfo=meta,optimize=False)
        desc=escape(AUTHOR+'. '+PROVENANCE)
        body='\n'.join(self.svg)
        svg=f'<svg xmlns="http://www.w3.org/2000/svg" width="412" height="928" viewBox="0 0 412 928" role="img" aria-labelledby="title desc"><title id="title">SAHAYA — {self.name}</title><desc id="desc">{desc}</desc>\n{body}\n</svg>\n'
        (OUT/(self.name+'.svg')).write_text(svg,encoding='utf-8')

def illustrative_map(c,bottom):
    c.rect(0,80,412,bottom-80,C['map'])
    # Original diagram. No real street geometry, tiles, provider API or GPS data.
    for x,y,w,h in [(15,148,88,66),(133,173,91,69),(262,123,125,78),(24,282,99,62),(157,300,84,68),(286,268,109,80),(20,411,95,59),(281,405,117,61)]:
        if y+h<bottom: c.rect(x,y,w,h,C['block'],12)
    c.line([(410,192),(370,235),(349,302),(301,359),(275,421),(261,480)],C['water'],26)
    for pts in [[(-10,254),(104,253),(204,276),(306,239),(422,240)],[(119,80),(117,195),(131,275),(139,402),(175,510)],[(0,377),(104,380),(208,398),(330,382),(420,402)],[(236,80),(244,166),(236,251),(252,340),(238,482)]]:
        # Keep every path inside map to avoid intrusion beneath the sheet.
        pts=[(max(0,min(412,x)),max(80,min(bottom,y))) for x,y in pts]
        c.line(pts,C['white'],13)
    c.rect(165,169,62,72,C['park'],16)
    c.text(196,210,'Taman',12,C['muted'],anchor='middle',bg=C['park'])
    c.rect(24,198,106,30,C['white'],15)
    c.text(77,218,'Peta ilustratif',12,C['muted'],anchor='middle')

def floating(c,y=286):
    for dy,ic in [(0,'locate'),(60,'layers')]:
        c.rect(340,y+dy,48,48,C['white'],16,C['outline'])
        c.icon(ic,352,y+dy+12,C['primary'])
        c.target('Kontrol peta '+ic,340,y+dy,48,48)

def user_point(c,x,y):
    c.circle(x,y,24,C['mint']); c.circle(x,y,13,C['white']); c.circle(x,y,8,C['primary'])

def screen1():
    c=Canvas(NAMES[0]); c.brand('Lewati'); c.target('Lewati',324,84,64,48)
    c.text(24,164,'Atur ritme kerjamu',26,bold=True)
    c.text(24,193,'Bisa diubah kapan saja.',16,C['muted'])
    c.block('Pembuka',141,201)
    c.text(24,234,'Hari kerja',18,bold=True)
    for i,s in enumerate(['Sen','Sel','Rab','Kam']): c.chip(24+i*92,250,84,s,True)
    for i,s in enumerate(['Jum','Sab','Min']): c.chip(24+i*92,306,84,s,i==0)
    c.block('Hari kerja',215,354)
    c.text(24,389,'Jam kerja',18,bold=True)
    for x,l,v in [(24,'Mulai','07.00'),(216,'Selesai','17.00')]:
        c.rect(x,404,172,56,C['paper'],12,C['outline'])
        c.text(x+14,425,l,12,C['muted'],bg=C['paper'])
        c.text(x+14,449,v,20,bold=True,bg=C['paper'])
        c.icon('down',x+133,421,C['primary'],20); c.target(l,x,404,172,56)
    c.block('Rentang jam',370,460)
    c.text(24,496,'Area kerja',18,bold=True)
    c.rect(24,511,364,56,C['white'],12,C['outline']); c.icon('pin',40,527,C['primary']); c.text(78,546,'Bogor',17,bold=True); c.icon('chevron',350,527,C['primary']); c.target('Area kerja',24,511,364,56)
    c.text(24,590,'Area contoh, bukan kota peluncuran.',14,C['muted'])
    c.block('Area',477,595)
    c.text(24,631,'Pengingat',18,bold=True)
    c.chip(24,647,364,'Saat waktunya mempertimbangkan jeda',True,True)
    c.chip(24,707,364,'Tanpa pengingat')
    c.block('Pengingat',612,755)
    c.text(24,790,'Detail kesehatan tidak diperlukan.',14,C['muted'])
    c.button(24,812,364,'Lanjut')
    c.block('Lanjut',778,868); c.save()

def screen2():
    c=Canvas(NAMES[1]); c.brand(); c.rect(340,84,48,48,C['mint'],24); c.icon('bell',352,96,C['primary']); c.target('Pengingat',340,84,48,48)
    c.text(24,164,'Siap memulai hari?',26,bold=True); c.text(24,193,'Persiapan singkat sebelum bekerja.',16,C['muted'])
    c.block('Pembuka',142,201)
    c.rect(24,219,364,82,C['mint'],20); c.icon('clock',40,245,C['primary'],28)
    c.text(84,244,'Jadwal contoh',14,C['muted'],bg=C['mint']); c.text(84,276,'07.00–17.00 · Senin',22,bold=True,bg=C['mint'])
    c.block('Jadwal',219,301)
    c.rect(24,317,364,86,C['paper'],20); c.icon('weather',40,343,C['primary'],28)
    c.text(84,344,'Cuaca contoh · Bogor',14,C['muted'],bg=C['paper']); c.text(84,377,'28°C · Potensi hujan',21,bold=True,bg=C['paper'])
    c.block('Cuaca ilustrasi',317,403)
    c.text(24,447,'Bawa yang penting',22,bold=True)
    for y,ic,l in [(466,'coat','Jas hujan'),(534,'bottle','Botol minum')]:
        c.icon(ic,28,y+15,C['primary'],28); c.text(78,y+35,l,18,bold=True)
        c.rect(350,y+15,24,24,C['primary'],5); c.icon('check',352,y+17,C['white'],20); c.target(l,24,y,364,56)
        c.line([(24,y+62),(388,y+62)],C['line'],1)
    c.block('Daftar persiapan',426,596)
    c.rect(24,624,364,84,C['paper'],18); c.icon('shield',40,649,C['primary'],28)
    c.text(84,653,'Izin lokasi belum diatur',17,bold=True,bg=C['paper']); c.text(84,681,'Atur izin & status pemantauan',14,C['muted'],bg=C['paper']); c.icon('chevron',352,654,C['primary'],20); c.target('Atur izin dan status',24,624,364,84)
    c.block('Izin dan status',624,708)
    c.para(24,752,'Atur persiapan saat berhenti di tempat aman.',350,16,C['muted'],leading=23)
    c.block('Pengingat aman',734,780)
    c.button(24,812,364,'Mulai kerja'); c.block('Mulai kerja',812,868); c.save()

def screen3():
    c=Canvas(NAMES[2]); illustrative_map(c,500)
    c.rect(24,84,144,48,C['white'],24); c.circle(44,108,5,C['brand']); c.text(59,116,'SAHAYA',20,bold=True)
    c.rect(24,140,260,44,C['mint'],22); c.circle(44,162,4,C['primary']); c.text(59,168,'Pemantauan latar aktif',15,C['primary'],True,bg=C['mint'])
    user_point(c,187,321); floating(c,264)
    c.sheet(454)
    c.text(24,509,'Sedang bekerja',26,bold=True)
    c.text(24,537,'Perkiraan, bukan penilaian kondisi tubuh.',14,C['muted'],maxw=364)
    c.block('Status sesi',486,544)
    c.text(24,578,'Durasi sesi · contoh',14,C['muted']); c.text(24,615,'02 j 10 m',28,bold=True)
    c.line([(204,560),(204,626)],C['line'],1)
    c.text(224,578,'Bergerak · estimasi',14,C['muted']); c.text(224,615,'01 j 35 m',25,bold=True)
    c.line([(24,643),(388,643)],C['line'],1)
    c.block('Durasi terpisah',560,643)
    c.text(24,684,'Pertimbangkan jeda',22,bold=True)
    c.text(24,712,'Cek kebutuhanmu saat sudah berhenti.',15,C['muted'])
    c.text(24,735,'Tak perlu membuka aplikasi saat melaju.',14,C['muted'])
    c.block('Ajakan evaluasi',663,740)
    c.button(24,758,364,'Cari tempat rehat',True,'pin')
    c.button(24,830,364,'Selesai kerja',False)
    c.block('Aksi saat berhenti',758,886); c.save()

def screen4():
    c=Canvas(NAMES[3]); illustrative_map(c,450)
    c.rect(24,84,48,48,C['white'],24); c.icon('back',36,96,C['primary']); c.target('Kembali',24,84,48,48)
    c.rect(84,84,242,48,C['white'],24); c.text(205,115,'Tempat rehat',19,bold=True,anchor='middle')
    floating(c,244); user_point(c,105,314)
    c.circle(250,281,28,C['white']); c.circle(250,281,23,C['primary']); c.icon('cup',238,268,C['white']); c.polygon([(242,302),(258,302),(250,313)],C['primary'])
    c.sheet(390)
    c.rect(24,423,302,32,C['amber'],16); c.text(175,444,'Kandidat · belum dikonfirmasi',14,C['on_amber'],True,'middle',bg=C['amber'])
    c.text(24,497,'Warung Teduh',28,bold=True)
    c.text(24,529,'Perkiraan 450 m · contoh',16,C['muted'])
    c.block('Kandidat tempat',423,535)
    for x,ic,label in [(24,'toilet','Toilet'),(148,'parking','Parkir'),(272,'tree','Teduh')]:
        c.rect(x,556,116,76,C['paper'],16); c.icon(ic,x+46,567,C['primary']); c.text(x+58,617,label,15,bold=True,anchor='middle',bg=C['paper'])
    c.text(24,658,'Fasilitas belum dikonfirmasi.',15,C['muted'])
    c.block('Atribut belum dikonfirmasi',556,665)
    c.para(24,700,'Tanyakan akses, biaya, dan izin singgah kepada pengelola saat tiba.',355,15,C['muted'],leading=22)
    c.block('Akses dan izin',682,728)
    c.button(24,752,364,'Buka navigasi',True,'nav')
    c.button(24,824,364,'Mulai jeda',False,'pause')
    c.block('Aksi opsional',752,880); c.save()

def screen5():
    c=Canvas(NAMES[4]); c.icon('back',24,94,C['primary']); c.target('Kembali',16,82,48,48); c.text(72,113,'Kontribusi',23,bold=True)
    c.text(24,166,'Sedang beristirahat',26,bold=True); c.text(24,198,'di sini?',26,bold=True)
    c.block('Konteks saat berhenti',141,204)
    c.chip(24,222,152,'Ya, di sini',True,True); c.chip(188,222,200,'Menunggu order')
    c.chip(24,282,176,'Tempat pribadi'); c.chip(212,282,176,'Lewati')
    c.block('Pilihan atau lewati',222,330)
    c.text(24,365,'Nama tempat',15,bold=True); c.rect(24,380,364,48,C['white'],12,C['outline']); c.text(40,411,'Warung Teduh',17); c.target('Nama tempat',24,380,364,48)
    c.block('Nama tempat',349,428)
    c.text(24,460,'Jenis tempat',15,bold=True); c.rect(24,475,364,48,C['white'],12,C['outline']); c.text(40,506,'Warung / kedai',17); c.icon('down',350,488,C['primary']); c.target('Jenis tempat',24,475,364,48)
    c.block('Jenis tempat',444,523)
    c.icon('pin',24,549,C['primary']); c.text(60,553,'Lokasi contoh',14,bold=True); c.text(60,576,'Titik dapat dikoreksi',14,C['muted']); c.text(364,565,'Ubah',15,C['primary'],True,'end'); c.target('Ubah lokasi',316,535,72,48)
    c.block('Lokasi dapat dikoreksi',535,583)
    c.text(24,616,'Fasilitas yang kamu ketahui',18,bold=True)
    for x,label in [(24,'Toilet'),(148,'Parkir'),(272,'Teduh')]:
        c.rect(x,632,116,60,C['paper'],12,C['outline']); c.text(x+12,654,label,14,bold=True,bg=C['paper']); c.text(x+12,680,'Belum tahu',13,C['muted'],bg=C['paper']); c.icon('down',x+88,661,C['primary'],16); c.target(label+' belum tahu',x,632,116,60)
    c.block('Fasilitas diketahui atau tidak',598,692)
    c.rect(24,716,24,24,C['primary'],5); c.icon('check',26,718,C['white'],20)
    c.text(60,729,'Saya mengizinkan publikasi',15); c.text(60,752,'tempat umum ini, bukan lokasi pribadi.',14,C['muted'],maxw=328); c.target('Persetujuan publikasi tempat umum',24,704,364,56)
    c.block('Izin berbagi tempat umum',704,760)
    c.text(24,790,'Kandidat akan ditinjau, bukan langsung valid.',14,C['muted'],maxw=364)
    c.button(24,812,364,'Kirim sebagai kandidat')
    c.block('Kirim kandidat',778,868); c.save()

def board():
    bw,bh=1800,2600
    im=Image.new('RGB',(bw,bh),C['paper']); d=ImageDraw.Draw(im)
    def txt(x,y,s,size=24,bold=False,color=None):
        color=color or C['ink']; f=font(size,bold,1)
        bbox=d.textbbox((x,y),s,font=f)
        assert bbox[0]>=0 and bbox[1]>=0 and bbox[2]<=bw and bbox[3]<=bh,('board text bounds',s,bbox)
        assert contrast(color,C['paper'])>=4.5
        BOARD_TEXT.append({'text':s,'bounds':list(bbox),'contrast':round(contrast(color,C['paper']),3)})
        d.text((x,y),s,font=f,fill=color)
    d.rectangle([0,0,bw,14],fill=C['brand'])
    txt(72,55,'SAHAYA',52,True)
    txt(72,133,'Dari persiapan kerja sampai kontribusi tempat rehat.',28)
    txt(1300,68,'Mockup statis',25,True); txt(1300,107,'Data contoh · usulan UI',21,color=C['muted'])
    titles=['01  Personalisasi','02  Persiapan','03  Sesi aktif','04  Tempat rehat','05  Kontribusi']
    descriptions=['Pilih ritme, area, dan pengingat.','Cek persiapan sebelum mulai kerja.','Lihat estimasi; evaluasi jeda saat berhenti.','Temukan kandidat, bukan jaminan akses.','Bagikan tempat umum dengan izin.']
    phonew=440; phoneh=round(H*phonew/W)
    for i,name in enumerate(NAMES):
        col,row=i%3,i//3; x=72+col*564; y=225+row*1165
        txt(x,y,titles[i],29,True); txt(x,y+49,descriptions[i],19,color=C['muted'])
        with Image.open(OUT/(name+'.png')) as src: thumb=src.resize((phonew,phoneh),Image.Resampling.LANCZOS)
        px=x+35; py=y+95
        d.rounded_rectangle([px-2,py+34,px+phonew+2,py+phoneh+2],radius=22,fill=C['line'])
        im.paste(thumb,(px,py))
    x,y=1200,1400
    txt(x,y,'Ruang untuk berhenti.',36,True)
    txt(x,y+54,'Bukan penilai lelah.',36,True)
    d.rectangle([x,y+136,x+80,y+143],fill=C['brand'])
    notes=[('Satu fokus, satu langkah','CTA utama besar, map ilustratif,','dan panel putih yang mudah dipindai.'),('Jelas tentang ketidakpastian','Durasi bergerak adalah estimasi.','Tempat dan fasilitas belum dikonfirmasi.'),('Dirancang untuk saat berhenti','Tanpa kebutuhan interaksi saat melaju.','Tidak ada diagnosis atau skor kesehatan.')]
    yy=y+190
    for title,a,b in notes:
        txt(x,yy,title,25,True); txt(x,yy+43,a,20,color=C['muted']); txt(x,yy+75,b,20,color=C['muted']); yy+=178
    txt(x,y+817,'412 × 892 · kanvas aplikasi Android',20,color=C['muted'])
    txt(x,y+854,'PNG 2× + SVG vektor · 5 keadaan',20,color=C['muted'])
    assert 1390+95+phoneh+48<2550, 'Contact sheet footer must clear phone specimens.'
    txt(72,2550,'Peta, POI, angka, waktu, jadwal, dan cuaca adalah ilustrasi. Tidak ada layanan lokasi atau pemantauan yang berjalan.',19,color=C['muted'])
    meta=PngImagePlugin.PngInfo();meta.add_text('Author',AUTHOR);meta.add_text('Description',PROVENANCE)
    im.save(OUT/'00-ringkasan-ui.png',pnginfo=meta)


def validate():
    for name in NAMES:
        blocks=[f for f in FLOWS if f['screen']==name]
        for a,b in zip(blocks,blocks[1:]):
            assert a['end']+8<=b['start'],('vertical overlap',name,a,b)
    pairs=[]
    for name in NAMES:
        root=ET.parse(OUT/(name+'.svg')).getroot()
        assert root.attrib['viewBox']=='0 0 412 928'
        with Image.open(OUT/(name+'.png')) as img:
            img.load(); assert img.size==(824,1856); assert img.mode=='RGB'
        pairs.append(name)
    with Image.open(OUT/'00-ringkasan-ui.png') as img: img.load(); assert img.size==(1800,2600)
    assert len(pairs)==5
    # Bounds checks concern text geometry, not merely the declared canvas.
    required=[['Hari kerja','Jam kerja','Area kerja','Pengingat','Lanjut'],['Jadwal contoh','Cuaca contoh · Bogor','Jas hujan','Botol minum','Mulai kerja'],['Pemantauan latar aktif','Durasi sesi · contoh','Bergerak · estimasi','Cari tempat rehat','Selesai kerja'],['Warung Teduh','Kandidat · belum dikonfirmasi','Fasilitas belum dikonfirmasi.','Buka navigasi','Mulai jeda'],['Menunggu order','Tempat pribadi','Lewati','Titik dapat dikoreksi','Kirim sebagai kandidat']]
    for name,expected_text in zip(NAMES,required):
        texts=[t for t in ALL_TEXT if t['screen']==name]
        assert set(expected_text).issubset({t['text'] for t in texts}),('missing screen content',name)
        for i,a in enumerate(texts):
            for b in texts[i+1:]:
                ax,ay,az,aw=a['bounds']; bx,by,bz,bw=b['bounds']
                assert not (min(az,bz)>max(ax,bx) and min(aw,bw)>max(ay,by)),('text overlap',name,a['text'],b['text'])
    for i,a in enumerate(BOARD_TEXT):
        for b in BOARD_TEXT[i+1:]:
            ax,ay,az,aw=a['bounds']; bx,by,bz,bw=b['bounds']
            assert not (min(az,bz)>max(ax,bx) and min(aw,bw)>max(ay,by)),('board text overlap',a['text'],b['text'])
    return {'paired_screens':len(pairs),'svg_xml_parsed':5,'png_decoded':6,'text_bounds_checked':len(ALL_TEXT),'board_text_bounds_checked':len(BOARD_TEXT),'text_overlap_pairs':0,'static_touch_target_bounds_checked':len(ALL_TARGETS),'flow_groups_checked':len(FLOWS),'minimum_normal_text_contrast':round(min(t['contrast'] for t in ALL_TEXT+BOARD_TEXT),3),'button_white_on_primary_contrast':round(contrast(C['white'],C['primary']),3),'input_outline_on_white_contrast':round(contrast(C['outline'],C['white']),3),'input_outline_on_paper_contrast':round(contrast(C['outline'],C['paper']),3),'app_logical_size':[412,892],'artifact_svg_size':[412,928],'screen_png_size':[824,1856],'contact_sheet_size':[1800,2600],'result':'PASS','scope':'Static authored geometry and text contrast only; not native runtime, accessibility service or sensor validation.'}

def main():
    for f in (screen1,screen2,screen3,screen4,screen5):f()
    board()
    if REFERENCE.exists(): shutil.copyfile(REFERENCE,OUT/'referensi-gojek.png')
    assert (OUT/'referensi-gojek.png').exists(),'Reference unavailable: keep copied source beside generated assets.'
    assert digest(OUT/'referensi-gojek.png')=='148dbdd51ffc753f68203e758caa4ff8024a17ef454136f7560404d557734958'
    report=validate()
    (ROOT/'validation.json').write_text(json.dumps({'summary':report,'text':ALL_TEXT,'board_text':BOARD_TEXT,'flow_groups':FLOWS,'targets':ALL_TARGETS},ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    expected=[OUT/(n+ext) for n in NAMES for ext in ('.png','.svg')]+[OUT/'00-ringkasan-ui.png',OUT/'referensi-gojek.png',ROOT/'validation.json',Path(__file__).resolve()]
    note=ROOT/'01 Desain UI.md'
    if note.exists():expected.append(note)
    for extra in ['visual-review.json','scripts/verify_reproducibility.py']:
        if (ROOT/extra).exists():expected.append(ROOT/extra)
    outputs=[]
    for p in expected:
        record={'path':str(p.relative_to(ROOT)), 'sha256':digest(p),'bytes':p.stat().st_size}
        if p.suffix=='.png':
            with Image.open(p) as img: record['dimensions']=list(img.size)
        elif p.suffix=='.svg':record['dimensions']=[412,928]
        outputs.append(record)
    visual_status='Pending actual image inspection; see visual-review.json when present'
    if (ROOT/'visual-review.json').exists():
        review=json.loads((ROOT/'visual-review.json').read_text())
        fresh=all(digest(ROOT/r['path'])==r['sha256'] for r in review['reviewed_assets'])
        visual_status='PASS: actual pixels inspected; reviewed-asset checksums current' if fresh and review['result']=='PASS' else 'STALE: inspect final images again'
    manifest={'project':'SAHAYA','kind':'User-authorized static visual mockups, NOT implementation','author':AUTHOR,'provenance':PROVENANCE,'review_status':{'automated':'PASS: see validation.json','visual':visual_status,'product':'Assistant-proposed architecture; user approved brand green and supplied visual reference only','release':'Not implemented or release-validated'},'input':{'path':'Aset/referensi-gojek.png','sha256':digest(OUT/'referensi-gojek.png'),'used_for':'Map-led hierarchy, rounded white sheet, green brand, floating map controls; no pixels reused in authored UI','excluded':'Gojek logo, driver portrait, booking, vehicle and passenger information'},'fonts':[{ 'role':role,'family':'Noto Sans','path':str(p),'sha256':digest(p)} for role,p in FONTS.items()], 'environment':{'python':sys.version.split()[0],'pillow':PILLOW_VERSION,'network_used':False,'extra_installs':False}, 'tokens':C,'dimensions':report,'outputs':outputs,'source_count':2,'source_roles':['scripts/render_sahaya.py','scripts/verify_reproducibility.py'],'paired_output_count':10,'overview_count':1,'reference_count':1,'notes':['Bogor is illustrative, not a chosen launch city.','Warung Teduh is fictional; no actual POI or verified facilities.','No actual GPS, map provider, background monitoring, weather, navigation or timers.','The permission checkbox on screen 05 depicts an example checked state only.','All SVG text uses the installed Noto Sans font; PNG is the authoritative rendered specimen.','Repeat submissions by one person are not independent confirmation. Verification thresholds including five drivers/two visits remain open.','No image-generation API used. Original offline drawing primitives feed both SVG and Pillow.']}
    (ROOT/'manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    print(json.dumps(report,ensure_ascii=False,indent=2))
    print('OUTPUTS: 5 paired PNG+SVG screens, 1 PNG contact sheet, 1 hash-matched reference, validation.json, manifest.json')

if __name__=='__main__':main()
