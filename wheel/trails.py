"""Fit item-local trail sockets to the exported fragment faces (R-Attachment space)."""
from pathlib import Path
import numpy as np,sys,json,zipfile,copy,math
assets=zipfile.ZipFile(sys.argv[1])
pack=Path('pack')
native={Path(p).stem:p for p in assets.namelist() if p.startswith('Server/Item/Interactions/') and p.endswith('.json')}
def read(p):return json.loads(assets.read(p))
def vec(d):return np.array([d[k] for k in 'xyz'])
def rot(q):
 x,y,z,w=[q[k] for k in 'xyzw']
 m=np.array([[0,-z,y],[z,0,-x],[-y,x,0]])
 return np.eye(3)+2*w*m+2*m@m
def scan(ns,r=np.eye(3),o=np.zeros(3)):
 for n in ns:
  p=o+r@vec(n['position'])
  a=r@rot(n['orientation'])
  s=n['shape']
  if n['name'].startswith('Fragmento') and s['type']=='box':
   boxes[n['name']]=(p+a@vec(s['offset']),a,vec(s['settings']['size'])/2)
  scan(n.get('children',[]),a,p)
def socket(name,part,normal,tangent):
 # Most forward face of the selected segment. Local X follows the edge.
 c,a,h=boxes['Fragmento_'+part+'_'+form]
 axis=np.argmax(abs(a.T@normal))
 p=c+a[:,axis]*h[axis]*np.sign(a[:,axis]@normal)
 v=a[:,np.argmax(abs(a.T@tangent))].copy()
 v*=np.sign(v@tangent)
 angle=math.atan2(v[2],v[1])
 co,si=math.cos(angle/2),math.sin(angle/2)
 q=dict(zip('xyzw',[(si-co)/2,-(co+si)/2,(co-si)/2,(co+si)/2]))
 assert np.allclose(rot(q)[:,0],v,atol=1e-5)
 shape=copy.deepcopy(root['shape'])
 assert shape['type']=='none'
 root['children'].append(dict(name=name,id=str(293+len(points)),position=dict(zip('xyz',p.tolist())),orientation=q,shape=shape))
 points[name]=p
 print(form,name,p.round(2))
def bind(var,parent,names):
 effect=read(native[parent])['Effects']
 trails=effect.get('Trails',[])
 assert len(trails)==len(names)
 for tr,name in zip(trails,names):
  assert name in points
  tr.update(TargetNodeName=name,PositionOffset=dict(X=0,Y=0,Z=0))
 entry=data['InteractionVars'].setdefault(var,dict(Interactions=[dict(Parent=parent)]))['Interactions'][0]
 assert entry['Parent']==parent
 effects=entry.setdefault('Effects',{})
 if trails:effects['Trails']=trails
 if 'Particles' in effect and any(x.get('TargetNodeName')=='Handle' for x in effect['Particles']):
  # Preserve body and hip systems. The blade emitter now follows the blade.
  for x in effect['Particles']:
   if x.get('TargetNodeName')=='Handle':
    x.update(TargetNodeName='ETBlade',PositionOffset=dict(X=0,Y=0,Z=0))
  effects['Particles']=effect['Particles']
for form in ['Pickaxe','Hatchet','Sword']:
 path=pack/'Common/Items/Evertool'/('Evertool_'+form+'.blockymodel')
 model=json.loads(path.read_bytes())
 root=model['nodes'][0]
 assert root['name']=='R-Attachment'
 boxes={};points={}
 scan(root['children'])
 y=np.array([0.,1,0]);z=np.array([0.,0,1])
 if form=='Pickaxe':socket('ETPoint','06_4',z,z)
 if form=='Hatchet':socket('ETEdge','06_8',z,y)
 if form=='Sword':
  socket('ETBlade','06_6',z,y)
  socket('ETOuter','06_5',z,y)
  socket('SwordTip','01_2',y,y)
  socket('ETSpin','06_7',z,y)
 path.write_text(json.dumps(model,separators=(',',':')))
 files=list((pack/'Server/Item/Items').glob('Evertool_'+form+'*.json'))
 assert len(files)==6
 for file in files:
  data=json.loads(file.read_bytes())
  if form=='Pickaxe':bind('Pickaxe_Mine_Effect','Pickaxe_Mine_Effect',['ETPoint'])
  if form=='Hatchet':bind('Hatchet_Chop_Effect','Hatchet_Chop_Effect',['ETEdge'])
  if form=='Sword':
   for side in ['Left','Right','Down']:
    var='Swing_'+side+'_Selector'
    bind(var,'Weapon_Sword_Primary_'+var,['ETBlade','ETOuter'])
   bind('Thrust_Selector','Weapon_Sword_Primary_Thrust_Selector',['SwordTip'])
   bind('Vortexstrike_Spin_Effect','Weapon_Sword_Signature_Vortexstrike_Spin_Effect',['ETSpin'])
   bind('Vortexstrike_Stab_Effect','Weapon_Sword_Signature_Vortexstrike_Stab_Effect',[])
  file.write_text(json.dumps(data,separators=(',',':')))
