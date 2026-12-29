"""Generate non-overlapping radial pointer targets for the 512-unit CustomUI canvas."""
from math import sqrt
from pathlib import Path
names=['Hatchet','Sword','Cancel','Pickaxe','Upgrades']
ui="""@Clear = ButtonStyle(
  Default: (Background: #000000(0)),
  Hovered: (Background: #000000(0)),
  Pressed: (Background: #000000(0))
);
Group {
  Anchor: (Width: 512, Height: 512);
"""
for img in ['WheelBase']+[n+'Active' for n in names if n not in ('Cancel','Upgrades')]+[n+'Hover' for n in names]+['WheelIcons']:
    hidden='' if img.startswith('Wheel') else 'Visible: false;'
    ui+=f'  Group #{img} {{ Anchor: (Full: 0); Background: (TexturePath: "{img}.png"); HitTestVisible: false; {hidden} }}\n'
pixels=set()
def zone(n,i,x,y,w,h):
    global ui
    assert w>0 and h>0
    for a in range(x,x+w):
        for b in range(y,y+h):
            assert (a,b) not in pixels
            pixels.add((a,b))
    ui+=f'  Button #{n}Zone{i} {{ Anchor: (Left: {256+x}, Top: {256+y}, Width: {w}, Height: {h}); Style: @Clear; HitTestVisible: true; }}\n'
for j,n in enumerate(names[:4]):
    for i in range(16):
        x=(i-8)*18
        mid=abs(x+9)
        near=max(mid+9,round(sqrt(max(0,83**2-mid**2))))
        far=round(sqrt(205**2-mid**2))
        y,w,h=-far,18,far-near
        for k in range(j):x,y,w,h=-y-h,x,h,w
        zone(n,i,x,y,w,h)
for i in range(10):
    x=(i-5)*16
    half=round(sqrt(79**2-(abs(x+8)+5)**2))
    zone('Upgrades',i,x,-half,16,2*half)
Path('pack/Common/UI/Custom/Pages/Evertool.ui').write_text(ui+'}\n')
