"""The 20 approved profile avatars (docs/HANDOFF.md, first-run setup and profiles).

Shapes are in X, colour roles in O, tilt in R, theme hue and saturation in T.
Run it in an empty folder: it writes xa.html (one theme) and xb.html (all six themes), each face as an SVG.
"""
import colorsys,math
def c(h,s,l):
    r=colorsys.hls_to_rgb((h%360)/360,l/100,min(100,s)/100);return '#%02x%02x%02x'%tuple(round(v*255) for v in r)
W=8.5
p=lambda d,w=W,o=1:f'<path d="{d}" fill="none" stroke="F" stroke-width="{w}" stroke-linecap="round" stroke-linejoin="round" opacity="{o}"/>'
f=lambda d,k='F':f'<path d="{d}" fill="{k}"/>'
def e(x,y,r=10,gx=3,gy=-4):return f'<ellipse cx="{x}" cy="{y}" rx="{r}" ry="{r*1.3}" fill="F"/><circle cx="{x+gx}" cy="{y+gy}" r="{r*.3}" fill="B"/>'
def half(x,y,r=11):return f('M%s %s H%s A%s %s 0 0 1 %s %sZ'%(x-r-2,y,x+r+2,r+2,r+4,x-r-2,y))+f'<circle cx="{x+4}" cy="{y+5}" r="2.8" fill="B"/>'
up=lambda x,w=12:p(f'M{x-w} 82 Q{x} 63 {x+w} 82');dn=lambda x,w=12:p(f'M{x-w} 78 Q{x} 92 {x+w} 78')
def heart(x):return f(f'M{x} 98 C{x-27} 80 {x-17} 58 {x} 71 C{x+17} 58 {x+27} 80 {x} 98Z')
def star(x,R=18,r=8):
    q=[(x+(r if i%2 else R)*math.cos(-math.pi/2+i*math.pi/5),79+(r if i%2 else R)*math.sin(-math.pi/2+i*math.pi/5)) for i in range(10)];return f'<path d="M'+'L'.join('%.1f %.1f'%a for a in q)+'Z" fill="F" stroke="F" stroke-width="4" stroke-linejoin="round"/>'
a,b=70,130
big='M62 108 H138 C138 136 122 152 100 152 C78 152 62 136 62 108Z';tong='M78 145 C82 131 118 131 122 145 C116 150 108 152 100 152 C92 152 84 150 78 145Z'
bl='<g opacity=".22">'+''.join(f'<ellipse cx="{x}" cy="106" rx="13" ry="8" fill="F"/>' for x in(46,154))+'</g>'
X=[
e(a,78)+e(b,78)+p('M70 114 Q100 142 130 114'),
up(a)+up(b)+f(big)+f(tong,'T'),
e(a,78)+p('M117 80 H143')+p('M74 116 Q106 138 132 110'),
f('M34 64 H166 C168 64 169 66 169 68 C168 92 154 101 138 101 C120 101 110 90 107 76 H93 C90 90 80 101 62 101 C46 101 32 92 31 68 C31 66 32 64 34 64Z')+'<path d="M48 73 L62 73 L52 90Z M124 73 L138 73 L128 90Z" fill="B" opacity=".35"/>'+p('M80 128 Q104 138 126 122'),
dn(a)+dn(b)+f'<ellipse cx="100" cy="124" rx="9" ry="11" fill="F"/>'+p('M146 34 H164 L146 54 H164',5.5),
e(a,80,12)+e(b,80,12)+p('M56 48 Q69 39 82 46',7)+p('M118 46 Q131 39 144 48',7)+'<ellipse cx="100" cy="132" rx="13" ry="16" fill="F"/>',
heart(68)+heart(132)+p('M74 118 Q100 142 126 118'),
bl+dn(a)+dn(b)+p('M88 118 Q100 128 112 118'),
half(a,78)+half(b,78)+p('M52 60 L84 72')+p('M148 60 L116 72')+p('M70 118 Q110 142 136 108'),
star(68)+star(132)+f('M72 114 H128 C128 138 116 148 100 148 C84 148 72 138 72 114Z'),
e(a+4,78,10,4,-6)+e(b+4,78,10,4,-6)+p('M58 52 Q70 46 84 53',7)+p('M120 50 L148 41',7)+p('M84 124 L118 117'),
e(a,78)+up(b)+p('M66 110 H134')+f('M94 112 H126 V130 C126 151 94 151 94 130Z')+p('M110 116 V128',4).replace('"F"','"B"'),
half(a,74)+half(b,74)+p('M55 74 H85')+p('M115 74 H145')+p('M82 122 H118'),
up(a)+up(b)+p('M68 112 Q100 146 132 112')+bl,
e(a,82,10,0,-6)+e(b,82,10,0,-6)+p('M56 60 Q68 50 82 50',7)+p('M144 60 Q132 50 118 50',7)+p('M80 128 Q100 112 120 128'),
''.join(f'<circle cx="{x}" cy="78" r="23" fill="none" stroke="F" stroke-width="7"/>'+e(x,79,7.5,2,-3) for x in(68,132))+p('M91 74 Q100 68 109 74',7)+p('M80 124 Q100 138 120 124'),
e(a,78)+e(b,78)+f('M66 110 H134 C134 126 124 138 100 138 C76 138 66 126 66 110Z')+'<path d="M74 113 H126 C126 121 120 124 100 124 C80 124 74 121 74 113Z" fill="B"/>',
p('M58 68 L82 80 L58 92')+p('M142 68 L118 80 L142 92')+f(big)+f(tong,'T'),
e(a,78)+e(b,78)+p('M70 116 Q100 132 130 116')+f('M100 105 C94 94 74 92 66 106 C76 114 92 114 100 105 C108 114 124 114 134 106 C126 92 106 94 100 105Z'),
p('M26 78 C26 -2 174 -2 174 78',9)+'<rect x="16" y="68" width="22" height="42" rx="11" fill="F"/><rect x="162" y="68" width="22" height="42" rx="11" fill="F"/>'+up(a)+up(b)+p('M78 118 Q104 136 124 114'),
]
O=[0,2,1,3,4,3,4,0,2,1,1,0,3,4,0,2,3,1,0,2]
R=[0,0,-5,3,-4,0,5,-4,4,0,4,-5,0,5,-3,0,4,0,-3,-6]
def svg(i,t):
    h,k=t;s=lambda x:x*k
    v=[(s(92),77,17,(s(45),12)),(s(95),88,24,(s(48),20)),(s(62),56,12,(s(100),96)),(s(40),25,8,(s(100),82)),(s(58),41,10,(s(100),90))][O[i]]
    top,bot=c(h,v[0],v[1]+3),c(h,v[0],v[1]-4);B=c(h,v[0],v[1]);F=c(h,*v[3]);T=c(h,s(70),v[1]-(14 if O[i]<2 else -8))
    return f'<svg viewBox="0 0 200 200" style="width:100%;display:block;border-radius:24%"><linearGradient id="z{i}{h}" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="{top}"/><stop offset="1" stop-color="{bot}"/></linearGradient><rect width="200" height="200" fill="url(#z{i}{h})"/><g transform="translate({0 if i==19 else -14} {4 if i==19 else -10}) scale({1 if i==19 else 1.14}) rotate({R[i]} 100 100)">'+X[i].replace('"F"',f'"{F}"').replace('"B"',f'"{B}"').replace('"T"',f'"{T}"')+'</g></svg>'
T=[(232,1),(221,.12),(262,.9),(154,.7),(38,.95),(339,.95)]
H='<!DOCTYPE html><style>body{margin:0;overflow:hidden;background:#121318}.g{display:grid;grid-template-columns:repeat(4,1fr);gap:26px;padding:30px;width:940px}.h{display:grid;grid-template-columns:repeat(10,1fr);gap:12px;padding:10px 30px 16px;width:1140px}</style>'
open('xa.html','w').write(H+'<div class=g>'+''.join(svg(i,T[0]) for i in range(20))+'</div>')
open('xb.html','w').write(H+''.join('<div class=h>'+''.join(svg(i,t) for i in range(20))+'</div>' for t in T))
