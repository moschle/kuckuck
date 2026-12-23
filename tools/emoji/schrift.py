# Baut die Emojis in common/assets/noto_sans_display.ttf ein und schreibt auf Wunsch die Schrift der Tastatur
# und ein Musterblatt. Aufruf: schrift.py <Noto Emoji> [Tastaturschrift.ttf SymbolGrid.java] [muster.png]
import subprocess,re,io,os,sys
import numpy as np
from PIL import Image
import contourpy
from shapely.geometry import LinearRing
from fontTools.ttLib import TTFont,newTable
from fontTools.ttLib.tables._c_m_a_p import CmapSubtable
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.pens.transformPen import TransformPen
from zeichnen import F as OG,G as OGS,C as OC,N,Z
from fontTools.otlLib import builder as ob
from fontTools.ttLib.tables import otTables as ot
def spur(svg,tol=3.0):
    d=f'<svg xmlns="http://www.w3.org/2000/svg" width="1300" height="1300" viewBox="0 0 260 260"><rect width="260" height="260" fill="#000"/>{svg}</svg>'
    png=subprocess.run(['rsvg-convert'],input=d.encode(),capture_output=True,check=True).stdout
    a=np.asarray(Image.open(io.BytesIO(png)).convert('L'),float)/255; a=np.pad(a,1); out=[]
    for l in contourpy.contour_generator(z=a).lines(.5):
        q=[(2*(x-.5),2060-2*(y-.5)) for x,y in l[:-1]]
        if len(q)<4: continue
        r=LinearRing(q)
        if abs(__import__('shapely').Polygon(q).area)<120: continue
        out.append([(round(x),round(y)) for x,y in list(r.simplify(tol).coords)[:-1]])
    return out
SP={c:spur(v) for c,v in {**N,**Z}.items()}
arg=sys.argv[2:]; TAFELN=[x for x in arg if x.endswith('.java')]; TTF=[x for x in arg if x.endswith('.ttf')]; PNG=[x for x in arg if x.endswith('.png')]
TAFEL=set(re.findall('[\u2000-\U0001ffff]',open(TAFELN[0]).read().split('EMOJIS =')[1].split(';')[0])) if TAFELN else set()
def malen(pen,c,k):
    t=TransformPen(pen,(k,0,0,k,0,0))
    if c in SP:
        for q in SP[c]:
            t.moveTo(q[0]); [t.lineTo(x) for x in q[1:]]; t.closePath()
    else: OGS[OC[ord(c)]].draw(t)
def verbinder(font,cmap):   # Verbinder + Geschlechtszeichen wird nichts: aus einer Geste mit Geschlecht bleibt die Geste
    if 'GSUB' not in font or 0x2640 not in cmap: return
    z=cmap[0x200D]; g=font['GSUB'].table; l=ot.Lookup(); l.LookupType=4; l.LookupFlag=0
    l.SubTable=[ob.buildLigatureSubstSubtable({(z,cmap[u]):cmap[0x1F3FB] for u in(0x2640,0x2642)})]; l.SubTableCount=1
    g.LookupList.Lookup.append(l); g.LookupList.LookupCount=len(g.LookupList.Lookup); i=len(g.LookupList.Lookup)-1
    for f in g.FeatureList.FeatureRecord:
        if f.FeatureTag=='ccmp' and i not in f.Feature.LookupListIndex: f.Feature.LookupListIndex.append(i); f.Feature.LookupCount=len(f.Feature.LookupListIndex)
def ohne(font):   # frueher eingesetzte Zeichen wieder heraus, damit jeder Lauf gleich beginnt
    weg={n for n in font.getGlyphOrder() if n.startswith('emo')}; order=[n for n in font.getGlyphOrder() if n not in weg]
    for n in weg: del font['glyf'].glyphs[n]; del font['hmtx'].metrics[n]
    font['cmap'].tables=[t for t in font['cmap'].tables if t.format!=14]
    for t in font['cmap'].tables: t.cmap={u:n for u,n in t.cmap.items() if n not in weg}
    if 'GSUB' in font:
        g=font['GSUB'].table; L=g.LookupList.Lookup
        while L and L[-1].LookupType==4 and any(set(x.Component)&weg for s in L[-1].SubTable if hasattr(s,'ligatures') for k,v in s.ligatures.items() for x in v):
            L.pop(); g.LookupList.LookupCount=len(L)
            for f in g.FeatureList.FeatureRecord: f.Feature.LookupListIndex=[i for i in f.Feature.LookupListIndex if i<len(L)]; f.Feature.LookupCount=len(f.Feature.LookupListIndex)
    font.setGlyphOrder(order); font['glyf'].glyphOrder=order
def einsetzen(font,zeichen):
    k=font['head'].unitsPerEm/2048; glyf=font['glyf']; order=font.getGlyphOrder()[:]; neu={}
    kopf={n:getattr(font['head'],n) for n in('xMin','yMin','xMax','yMax')}   # bestimmen die Zeilenhoehe in Android, bleiben
    for c in zeichen:
        n='emo%04X'%ord(c); pen=TTGlyphPen(None); malen(pen,c,k); gl=pen.glyph(); 
        gl.coordinates.toInt() if hasattr(gl,'coordinates') else None
        order.append(n); font.setGlyphOrder(order); glyf[n]=gl; gl.recalcBounds(glyf); font['hmtx'][n]=(round(2600*k),getattr(gl,'xMin',0)); neu[ord(c)]=n
    for u in [*range(0x1F3FB,0x1F400),0xFE0F,0x200D]:   # Hauttoene und Verbinder ohne Breite
        if u in(0xFE0F,0x200D) and u in font.getBestCmap(): continue
        n='emo%04X'%u; order.append(n); font.setGlyphOrder(order); gl=TTGlyphPen(None).glyph(); glyf[n]=gl; font['hmtx'][n]=(0,0); neu[u]=n
    font.setGlyphOrder(order); glyf.glyphOrder=order
    alt=dict(font.getBestCmap()); alt.update(neu)
    for t in font['cmap'].tables:
        if t.format==4: t.cmap.update({u:n for u,n in neu.items() if u<0x10000})
    font['cmap'].tables=[t for t in font['cmap'].tables if t.format not in(12,14)]
    def sub(fm,p,e):
        t=CmapSubtable.newSubtable(fm); t.platformID=p; t.platEncID=e; t.language=0; font['cmap'].tables.append(t); return t
    for p,e in((0,4),(3,10)): sub(12,p,e).cmap=dict(alt)
    t=sub(14,0,5); t.cmap={}; t.uvsDict={0xFE0F:[(u,None) for u in sorted(neu) if u not in(0xFE0F,0x200D)]}
    verbinder(font,alt)
    font['maxp'].recalc(font); font['hhea'].recalc(font); font.recalcBBoxes=False
    for n,v in kopf.items(): setattr(font['head'],n,v)
    return neu
if __name__=='__main__':
    ziel=os.path.join(os.path.dirname(os.path.abspath(__file__)),'../../common/assets/noto_sans_display.ttf')
    alle=sorted({chr(u) for u in OC if 0x1F600<=u<0x1F650 or 0x1F440<=u<0x1F4B0 or u in(0x263A,0x2764,0x261D,0x270A,0x270B,0x270C)}|set(N)|set(Z))
    a=TTFont(ziel); ohne(a); m=einsetzen(a,alle); a.save(ziel); print(len(m),'Zeichen in',os.path.normpath(ziel))
    if TTF:
        from fontTools import subset
        s=subset.Subsetter(); s.populate(unicodes=[0x20]); s.subset(OG); OGS=TTFont(sys.argv[1]).getGlyphSet()
        for i,v in((1,'Kuckuck Emoji'),(3,'Kuckuck Emoji 1'),(4,'Kuckuck Emoji'),(6,'KuckuckEmoji')): OG['name'].setName(v,i,3,1,0x409)
        einsetzen(OG,sorted(TAFEL|set(N))); OG.save(TTF[0]); print(TTF[0])
    if PNG:
        L=list(N); w=11; h=(len(L)+w-1)//w
        k=''.join(f'<g transform="translate({(i%w)*280+10} {(i//w)*280+10})"><svg width="260" height="260" viewBox="0 0 260 260" overflow="hidden">{N[c]}</svg></g>' for i,c in enumerate(L))
        d=f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {w*280} {h*280}" width="1540"><rect width="100%" height="100%"/>{k}</svg>'
        subprocess.run(['rsvg-convert','-o',PNG[0]],input=d.encode(),check=True)
