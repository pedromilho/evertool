from pathlib import Path
import numpy as np,json
p=Path("pack/Common")
t=np.linspace(0,60,601)
def vec(d,axis='xyz'):return np.array([d.get(k,0) for k in axis])
def rot(q):
 x,y,z,w=(q/np.linalg.norm(q,axis=-1,keepdims=True)).T
 return np.array([[1-2*(y*y+z*z),2*(x*y-w*z),2*(x*z+w*y)],[2*(x*y+w*z),1-2*(x*x+z*z),2*(y*z-w*x)],[2*(x*z-w*y),2*(y*z+w*x),1-2*(x*x+y*y)]]).transpose(2,0,1)
def sample(tr,k,default):
 keys=tr.get(k,[])
 if not keys:return np.tile(default,(len(t),1))
 return np.stack([np.interp(t,[a['time'] for a in keys],[a['delta'][v] for a in keys]) for v in 'xyzw'[:len(default)]],1)
def mv(r,v):return (r@v[...,None])[...,0]
def walk(ns,R,P):
 for n in ns:
  if n["name"].startswith(("ETLayer","ETPulse")):continue
  tr=tracks.get(n['name'],{})
  a=rot(np.tile(vec(n['orientation'],'xyzw'),(len(t),1)))
  r=R@a@rot(sample(tr,'orientation',[0,0,0,1]))
  c=P+mv(R,vec(n['position'])+sample(tr,'position',[0,0,0]))
  s=n['shape']
  if s['type'] in ('box','quad'):boxes[n['name']]=(r,c+mv(r,vec(s['offset'])),vec(s['settings']['size'])/2)
  walk(n.get('children',[]),r,c)
def overlap(a,b):
 u,p,x=a;v,q,y=b
 axes=np.concatenate([u,v,np.cross(u.transpose(0,2,1)[:,:,None],v.transpose(0,2,1)[:,None,:]).reshape(len(t),9,3).transpose(0,2,1)],2)
 axes=axes.transpose(0,2,1)
 mag=np.linalg.norm(axes,axis=-1)
 d=(np.abs(axes@u)@x+np.abs(axes@v)@y-np.abs(mv(axes,p-q)))
 return np.min(np.where(mag<1e-6,100,d/np.maximum(mag,1e-6)),1)
t=np.linspace(0,120,1201)
for clip in (p/'Characters/Animations/Evertool').glob('*TierUp1.blockyanim'):
 form=clip.name.split('TierUp')[0]
 model=json.loads((p/json.load(open('pack/Server/Item/Items/Evertool_'+form+'.json'))['Model']).read_bytes())
 tracks=json.loads(clip.read_bytes())['nodeAnimations']
 boxes={};walk(model['nodes'],np.eye(3),np.zeros(3))
 hits={}
 for a,b in __import__('itertools').combinations(boxes,2):
  if a.startswith('Center') and b.startswith('Center'):continue
  if not any(k.startswith(('Center','Fragmento')) for k in (a,b)):continue
  d=overlap(boxes[a],boxes[b])
  if max(d)>max(0,d[0])+1e-5:hits[a,b]=(round(float(d[0]),3),round(float(max(d)),3))
 print(form,len(hits),list(hits.items())[:5])
 assert not hits,hits
