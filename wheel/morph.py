"""Build client-side material sweeps. Every tile is a native 64px UV page."""
from pathlib import Path
from PIL import Image
import numpy as np, json, math, copy
pack=Path('pack')
common=pack/'Common'
items=pack/'Server/Item/Items'
folder=common/'Items/Evertool'
library=pack/'Server/Item/Animations/EvertoolMorph.json'
config=json.loads(library.read_bytes())
clips=config['Animations']
forms=['Pickaxe','Hatchet','Sword']
materials='Crude Copper Iron Thorium Adamantite Mithril'.split()
def save(path,data):path.write_text(json.dumps(data,separators=(',',':')))
def walk(ns):
 for n in ns:
  yield n
  yield from walk(n.get('children',[]))
def item(f,i):return items/('Evertool_'+f+('_T'+str(i) if i>1 else '')+'.json')
def load(p):return json.loads(p.read_bytes())
# Original 0.8.1 fullbright material tile.
layout=[list(map(int,line.split())) for line in Path('layout.txt').read_text().splitlines()]
def tint(base):
 out=base.copy()
 for j,x,y,w,h in layout:
  src=base[y:y+h,x:x+w,:3].astype(float)
  v,u=np.indices((h,w))
  edge=np.minimum.reduce([u,v,w-1-u,h-1-v])
  if j==9:
   color=np.array([112,222,255])+src.mean(axis=2)[...,None]*.24
   mix=.91
  else:
   color=np.array([43,191,255])+src.mean(axis=2)[...,None]*.20
   mix=(.68+.30*np.exp(-edge*1.6))[...,None]
  out[y:y+h,x:x+w,:3]=np.clip(src*(1-mix)+color*mix,0,255)
 assert np.array_equal(out[:,:,3],base[:,:,3])
 return out
bases=[np.array(Image.open(folder/(m+'.png')).convert('RGBA')) for m in materials]
assert all(x.shape==(64,64,4) for x in bases)
# No animated UV offsets. Each source atlas has five cyclic destinations
# and one fullbright page, with exactly one visible surface per part.
for i,mat in enumerate(materials):
 atlas=np.zeros((128,256,4),np.uint8)
 for step in range(7):
  x=step%4*64;y=step//4*64
  atlas[y:y+64,x:x+64]=bases[(i+step)%6] if step<6 else tint(bases[i])
 Image.fromarray(atlas).save(folder/(mat+'Morph.png'))
 for f in forms:
  path=item(f,i+1);data=load(path)
  data['Texture']='Items/Evertool/'+mat+'Morph.png'
  save(path,data)
# Item-local rays use native shape visibility / stretch. Their rest state
# is invisible, and no particle system or timer can outlive the Action clip.
PULSE=88
RAYS=36
def ray(i):
 theta=2*math.pi*(i+.16*math.sin(i*3.2))/RAYS
 x=.52*math.sin(i*2.4+.5)
 r=math.sqrt(1-x*x)
 return np.array([x,r*math.cos(theta),r*math.sin(theta)])
def add_rays(crystal,grip,template):
 for i in range(RAYS):
  d=ray(i)
  # Rotate the long local Y axis to the ray, independently of core spin.
  q=np.array([d[2],0,-d[0],1+d[1]])
  q/=np.linalg.norm(q)
  shape=copy.deepcopy(template)
  shape.update(visible=False,shadingMode='fullbright',offset=dict(x=0,y=0,z=0))
  shape['settings']['size']=dict(x=1,y=1,z=1)
  x,y=(157,87) if i%3==2 else [(153,83),(28,22),(157,87),(30,25)][i%4]
  for face in shape['textureLayout'].values():face['offset']=dict(x=x,y=y)
  grip['children'].append(dict(name='ETPulse'+str(i),id=str(257+i),shape=shape,
   position=crystal['position'].copy(),orientation=dict(zip('xyzw',q.tolist()))))
names=[]
def layer(j,step):return 'ETLayer'+str(j)+'V'+str(step)
def layers(j):
 return [6] if j in (9,10) else range(1,7)
for f in forms:
 path=common/load(item(f,1))['Model'];model=load(path)
 shapes=[n for n in walk(model['nodes']) if n['shape']['type']!='none']
 crystal=next(n for n in walk(model['nodes']) if n['name']=='bolacristal')
 assert len(shapes)==36 and [n['name'] for n in shapes[9:11]]==['Center2','Center']
 assert all(abs(v)<1e-6 for n in shapes[9:11] for v in [*n['position'].values(),*n['shape']['offset'].values()])
 assert abs(crystal['orientation']['x']-math.sqrt(.5))<1e-6 and abs(crystal['orientation']['w']-math.sqrt(.5))<1e-6
 parents={id(n):parent for parent in walk(model['nodes']) for n in parent.get('children',[])}
 used={int(n['id']) for n in walk(model['nodes'])}
 ids=iter(sorted(set(range(1,256))-used))
 for j,n in enumerate(shapes):
  if j<9:n['name']='EvertoolFixed'+str(j)
  assert not n.get('children')
  for step in layers(j):
   alt=copy.deepcopy(n)
   alt.update(id=str(256 if j==9 else next(ids)),name=layer(j,step))
   shape=alt['shape'];shape['visible']=False
   if step==6:shape['shadingMode']='fullbright'
   for face in shape['textureLayout'].values():
    face['offset']['x']+=64*(step%4)
    face['offset']['y']+=64*(step//4)
   parents[id(n)]['children'].append(alt)
 cur=[n['name'] for n in shapes]
 assert len(set(cur))==36 and (not names or cur==names)
 names=cur
 assert sum(n['shape']['type']!='none' and n['shape']['visible'] for n in walk(model['nodes']))==36
 assert len({n['id'] for n in walk(model['nodes'])})==len(list(walk(model['nodes'])))==256
 assert all(parents[id(shapes[j])] is crystal for j in (9,10))
 add_rays(crystal,parents[id(crystal)],shapes[10]['shape'])
 save(path,model)
# Parent is rotated +90 degrees around X. Local -Z maps to grip +Y.
spin=[]
angles=[]
for t in range(61):
 u=t/60
 a=4*math.pi*(u-math.sin(2*math.pi*u)/(2*math.pi))
 angles.append(a)
 spin.append(dict(time=t,delta=dict(x=0,y=0,z=-math.sin(a/2) if t<60 else 0,w=math.cos(a/2)),interpolationType='linear'))
v=np.diff(angles)
assert np.all(np.diff(v[:30])>0) and np.all(np.diff(v[30:])<0) and max(v)<math.pi
assert spin[0]['delta']==spin[-1]['delta']
def visibility(*events):
 return [dict(time=t,delta=value) for t,value in events]
for key,entry in list(clips.items()):
 source=load(common/entry['FirstPerson'])
 assert source['duration']==60 and 'bolacristal' not in source['nodeAnimations']
 for step in range(1,6):
  anim=copy.deepcopy(source);tracks=anim['nodeAnimations']
  def track(name):
   return tracks.setdefault(name,{c:[] for c in ('position','orientation','shapeStretch','shapeVisible','shapeUvOffset')})
  track('bolacristal')['orientation']=spin
  for j,name in enumerate(names):
   core=j in (9,10)
   band=[8,7,6,3,1,2,4,5,4,0,0][j] if j<11 else (0 if 'Grande' in name else int(name.split('_')[1])-1)
   begin=5 if core else 14+band if j<9 else 18+band*2
   end=55 if core else 35+band*2
   base=track(name)
   assert not base['shapeVisible']
   glow=tracks[layer(j,6)]=copy.deepcopy(base)
   glow['shapeVisible']=visibility((0,False),(begin,True),(end,False))
   if core:
    base['shapeVisible']=visibility((0,True),(begin,False),(end,True))
   else:
    dest=tracks[layer(j,step)]=copy.deepcopy(base)
    dest['shapeVisible']=visibility((0,False),(end,True))
    base['shapeVisible']=visibility((0,True),(begin,False))
   for t in range(61):
    state=lambda tr:next(k['delta'] for k in reversed(tr['shapeVisible']) if k['time']<=t)
    assert state(base)+state(glow)+(0 if core else state(dest))==1
    assert t!=30 or state(glow)
  assert tracks['Center']==tracks['Center2'] and tracks[layer(9,6)]==tracks[layer(10,6)]
  for name,original in source['nodeAnimations'].items():
   for field,data in original.items():
    if field!='shapeVisible':assert tracks[name][field]==data
  variant=key+'Shift'+str(step)
  path='Characters/Animations/Evertool/'+variant+'.blockyanim'
  save(common/path,anim)
  clips[variant]=dict(entry,FirstPerson=path,ThirdPerson=path,ThirdPersonMoving=path)
assert len(clips)==36
save(library,config)
print('6 same-material clips, 30 layered variants, exclusive visibility and phase verified')
# The source item stays equipped until the last destination frame.
def rotation(q):
 x,y,z,w=[q[k] for k in 'xyzw']
 cross=np.array([[0,-z,y],[z,0,-x],[-y,x,0]])
 return np.eye(3)+2*w*cross+2*cross@cross
def centers(ns,r=np.eye(3),o=np.zeros(3)):
 for n in ns:
  if n['name'].startswith('ETLayer'):continue
  pos=o+r@np.array([n['position'][k] for k in 'xyz'])
  mat=r@rotation(n['orientation'])
  center=pos+mat@np.array([n['shape']['offset'][k] for k in 'xyz'])
  yield n['name'],(center,r)
  yield from centers(n.get('children',[]),mat,pos)
def smooth(x):
 x=max(0,min(1,x))
 return x*x*(3-2*x)
def channel():
 return dict(position=[],orientation=[],shapeVisible=[],shapeStretch=[],shapeUvOffset=[])
# Tier-only timeline: 30 keys/s, full separation at 2.6s, suspended
# through 3s, seat by 3.8s and settle with a small rebound.
OPEN,PEAK,RETURN,SEAT,END=78,84,90,114,120
def pulse_track(i):
 tr=channel()
 spark=i%3==2
 life=6+i%4 if spark else 9+i%4
 end=PULSE+life
 tr['shapeVisible']=visibility((0,False),(PULSE,True),(end,False))
 def add(field,t,values):
  tr[field].append(dict(time=t,delta=dict(zip('xyz',values)),interpolationType='linear'))
 add('position',PULSE-1,[0,0,0])
 for frame in range(life+1):
  u=frame/life
  radius=6.4+((13+i%6) if spark else (21+(i*7)%9))*(1-(1-u)**4)
  width=(1.55 if spark else 1.18)*(1-smooth(u*1.08))+.02
  length=(2.5 if spark else 4.8+5.4*math.sin(math.pi*min(1,u*2.2)))*(1-u)+.03
  add('position',PULSE+frame,(ray(i)*radius).tolist())
  add('shapeStretch',PULSE+frame,[width,length,width])
 add('position',end+1,[0,0,0])
 return tr
def movement(index,name):
 keys=[]
 center,parent=points[name]
 outward=(center-points['bolacristal'][0])*.40
 outward[0]=(1 if index%2 else -1)*(5.5+index%5*1.15)
 shift=parent.T@outward
 lag=(index*7)%18
 for frame in range(END+1):
  if frame<=RETURN:weight=smooth(frame/OPEN)
  elif frame<=SEAT:weight=1-smooth((frame-RETURN)/(SEAT-RETURN))
  else:weight=.032*math.sin(math.pi*(frame-SEAT)/(END-SEAT))**2
  delta=shift*weight
  # Stagger depth only so neighbours move apart in the blade plane.
  if frame<=OPEN:
   progress=smooth((frame-lag)/(OPEN-lag))
   delta[0]=shift[0]*progress*(1+.22*math.sin(math.pi*progress))
  elif RETURN<frame<SEAT:
   delay=lag/9
   delta[0]=shift[0]*(1-smooth((frame-RETURN-delay)/(SEAT-RETURN-delay)))
  # Fast outward response, then a longer damped return. Keep the
  # original seating rebound and the same relative spacing in the plane.
  if PULSE<frame<PULSE+10:
   age=frame-PULSE
   impulse=smooth(age/3) if age<=3 else 1-smooth((age-3)/7)
   delta+=shift*(.092*impulse)
  keys.append(dict(time=frame,delta=dict(zip('xyz',delta.tolist())),interpolationType='linear'))
 return keys
tierSpin=[]
angles=[]
for frame in range(END+1):
 # Integrate a raised cosine on each side of the speed peak.
 if frame<=PEAK:
  distance=frame-PEAK/math.pi*math.sin(math.pi*frame/PEAK)
 else:
  tail=END-PEAK
  distance=frame+tail/math.pi*math.sin(math.pi*(frame-PEAK)/tail)
 a=4*math.pi*distance/END
 angles.append(a)
 tierSpin.append(dict(time=frame,delta=dict(x=0,y=0,z=-math.sin(a/2) if frame<END else 0,w=math.cos(a/2)),interpolationType='linear'))
velocity=np.diff(angles)
assert np.all(np.diff(velocity[:PEAK])>0) and np.all(np.diff(velocity[PEAK:])<0)
assert abs(angles[-1]-4*math.pi)<1e-7 and tierSpin[0]['delta']==tierSpin[-1]['delta']
for form in forms:
 points=dict(centers(load(common/load(item(form,1))['Model'])['nodes']))
 for jump in range(1,6):
  anim=dict(formatVersion=1,duration=END,holdLastKeyframe=True,nodeAnimations={})
  tracks=anim['nodeAnimations']
  tracks['bolacristal']=dict(channel(),orientation=tierSpin)
  for j,name in enumerate(names):
   core=j in (9,10)
   band=[8,7,6,3,1,2,4,5,4,0,0][j] if j<11 else (0 if 'Grande' in name else int(name.split('_')[1])-1)
   begin=12 if core else 43+band*2 if j<9 else 58+band*4
   end=114 if core else 88+band*3
   base=tracks[name]=channel()
   if j>=11:base['position']=movement(j,name)
   blue=tracks[layer(j,6)]=dict(base,shapeVisible=visibility((0,False),(begin,True),(end,False)))
   if core:base['shapeVisible']=visibility((0,True),(begin,False),(end,True))
   else:
    dest=tracks[layer(j,jump)]=dict(base,shapeVisible=visibility((0,False),(end,True)))
    base['shapeVisible']=visibility((0,True),(begin,False))
   for t in range(END+1):
    active=lambda tr:next(k['delta'] for k in reversed(tr['shapeVisible']) if k['time']<=t)
    assert active(base)+active(blue)+(0 if core else active(dest))==1
    assert not OPEN<=t<=PEAK+3 or active(blue)
  assert tracks['Center']==tracks['Center2'] and tracks[layer(9,6)]==tracks[layer(10,6)]
  first_off=min(k['time'] for n,tr in tracks.items() if n.endswith('V6') for k in tr['shapeVisible'] if k['time'] and not k['delta'])
  assert first_off==PULSE
  for i in range(RAYS):tracks['ETPulse'+str(i)]=pulse_track(i)
  key=form+'TierUp'+str(jump)
  path='Characters/Animations/Evertool/'+key+'.blockyanim'
  save(common/path,anim)
  clips[key]=dict(FirstPerson=path,ThirdPerson=path,ThirdPersonMoving=path,Speed=.5,BlendingDuration=0)
save(library,config)
print('15 tier clips verified including multi-threshold batches')

# The Action slot ends at 1s on the server. Keep client blend-out outside
# that interval, even if the inventory tick arrives a few frames late.
# Scope non-neutral channels to the outgoing rig to prevent double deltas.
for form in forms:
 path=common/load(item(form,1))['Model']
 model=load(path)
 nodes=list(walk(model['nodes']))
 def scoped(name):
  if name.startswith(('Fragmento','lamina2','ETLayer','EvertoolFixed')):
   return name+'_'+form
  return name
 for node in nodes:node['name']=scoped(node['name'])
 save(path,model)
 rig_names={n['name'] for n in nodes}
 for key,entry in clips.items():
  if not key.startswith(form):continue
  file=common/entry['FirstPerson']
  anim=load(file)
  tracks=anim['nodeAnimations']={scoped(k):v for k,v in anim['nodeAnimations'].items()}
  assert tracks.keys()<=rig_names
  if 'To' in key:
   assert anim['duration']==60 and anim['holdLastKeyframe']
   anim['duration']=78
   for name,track in tracks.items():
    for channel in ('position','orientation'):
     keys=track.get(channel,[])
     if not keys:continue
     assert name.endswith('_'+form) or keys[0]['delta']==keys[-1]['delta']
     keys.append(dict(keys[-1],time=78))
  save(file,anim)
