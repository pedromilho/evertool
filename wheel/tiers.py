from pathlib import Path
import numpy as np,json,sys,zipfile,math
pack=Path('pack')
assets=zipfile.ZipFile(sys.argv[1])
materials='Crude Copper Iron Thorium Adamantite Mithril'.split()
forms='Pickaxe Hatchet Sword'.split()
def save(p,obj):p.write_text(json.dumps(obj,indent=2))
def vector(d):return np.array([d.get(k,0) for k in 'xyz'])
def walk(nodes,r=np.eye(3),p=np.zeros(3)):
 for n in nodes:
  q=n['orientation'];x,y,z,w=[q[k] for k in 'xyzw']
  m=np.array([[0,-z,y],[z,0,-x],[-y,x,0]])
  rot=r@(np.eye(3)+2*w*m+2*m@m)
  pos=p+r@vector(n['position'])
  s=n['shape']
  if s['type']!='none':yield n['name'],s,rot,pos+rot@vector(s['offset'])
  yield from walk(n.get('children',[]),rot,pos)
lines=[];layout={};used=np.zeros((65,65),bool)
names=[];labels=[]
for i,mat in enumerate(materials,1):
 ref=json.loads(assets.read('Server/Item/Items/Tool/Pickaxe/Tool_Pickaxe_'+mat+'.json'))
 Path('ref'+mat+'.png').write_bytes(assets.read('Common/'+ref['Texture']))
 quality=ref['Quality']
 assert 'CustomQuality' not in ref and 'Server/Item/Qualities/'+quality+'.json' in assets.namelist()
 labels.append(mat+' '+quality)
Path('tiers.txt').write_text('\n'.join(labels))
# Read only balance fields. References keep the native primary and signature chains.
sources={Path(p).stem:p for p in assets.namelist() if p.startswith('Server/Item/Items/') and p.endswith('.json')}
def reference(key):
 child=json.loads(assets.read(sources[key]))
 parent=reference(child['Parent']) if child.get('Parent') else {}
 result={**parent,**child}
 for name in ('InteractionVars','Interactions'):
  result[name]={**parent.get(name,{}),**child.get(name,{})}
 return result
for f in forms:
 base='Evertool_'+f
 folder=pack/'Server/Item/Items'
 item=json.loads((folder/(base+'.json')).read_bytes())
 path=pack/'Common'/item['Model']
 model=json.loads(path.read_bytes())
 nodes=list(walk(model['nodes']))
 # The long return of the bracket meets both shorter pieces at x=+/-2.
 # Shift just its mesh, never its bone, along the thickness axis.
 assert [round(n[1]['settings']['size']['y']) for n in nodes[4:7]]==[22,25,8]
 assert abs(nodes[5][2][0,0])>0.99999
 nodes[5][1]['offset']['x']+=1/32
 nodes=list(walk(model['nodes']))
 order=[(name,list(np.round(vector(s['settings']['size']),4))) for name,s,_,_ in nodes]
 if f==forms[0]:expected=order
 assert order==expected and len(nodes)==36
 for j,(name,s,r,c) in enumerate(nodes):
  size=vector(s['settings']['size'])
  for face,data in s['textureLayout'].items():
   a,b,d,sign={'front':(0,1,2,1),'back':(0,1,2,-1),'left':(2,1,0,-1),'right':(2,1,0,1),'top':(0,2,1,1),'bottom':(0,2,1,-1)}[face]
   w,h=[math.ceil(size[k]-1e-6) for k in (a,b)]
   # Reuse matching islands at native texel density across pieces of the same material.
   key=(0 if j==0 else 1 if j<=2 else 3 if j<=8 else 9 if j<=10 else 11,w,h)
   if key not in layout:
    tx,ty=next((x,y) for y in range(65-h) for x in range(65-w) if not used[y:y+h+1,x:x+w+1].any())
    used[ty:ty+h+1,tx:tx+w+1]=True
    layout[key]=tx,ty
   tx,ty=layout[key];assert ty+h<=64 and tx+w<=64
   data['offset']=dict(x=tx,y=ty)
   center=c+r[:,d]*sign*size[d]/2
   dx=r[:,a]*size[a];dy=-r[:,b]*size[b]
   if r[0,d]*sign>1e-6 or s['type']=='quad':
    lines.append(' '.join(map(str,[f,j,tx,ty,w,h,center[0],center[2],-center[1],dx[2],-dx[1],dy[2],-dy[1]])))
 save(path,model)
 for i,label in enumerate(labels,1):
  mat,q=label.split()
  id=base+('_T'+str(i) if i>1 else '')
  native=reference(('Weapon_' if f=='Sword' else 'Tool_')+f+'_'+mat)
  item['ItemLevel']=native['ItemLevel']
  assert native['PlayerAnimationsId']==f
  for action in (['Primary','Ability1'] if f=='Sword' else ['Primary']):
   assert item['Interactions'][action]==native['Interactions'][action]
  if f=='Sword':
   assert native['Interactions']['Secondary']=='Root_Weapon_Sword_Secondary_Guard'
   item['InteractionVars']['Guard_Wield']=native['InteractionVars']['Guard_Wield']
  if f!='Sword':
   item['Tool']={'Specs':native['Tool']['Specs']}
  for key,group in native['InteractionVars'].items():
   if not key.endswith('_Damage'):continue
   target=item['InteractionVars'][key]['Interactions'][0]
   source=group['Interactions'][0]
   assert target['Parent']==source['Parent']
   target['DamageCalculator']=source['DamageCalculator']
  item.update(Quality=q,Texture='Items/Evertool/'+mat+'.png',Icon='Icons/ItemsGenerated/'+id+'.png')
  item['TranslationProperties']['Name']='server.items.'+id+'.name'
  names.append('items.'+id+'.name = Evertool - '+mat+' '+f)
  save(folder/(id+'.json'),item)
for lang in ['en-US','pt-BR']:
 p=pack/'Server/Languages'/lang/'server.lang'
 p.write_text('\n'.join(names+[x for x in p.read_text().splitlines() if '.name =' not in x])+'\n')
Path('faces.txt').write_text('\n'.join(lines))
Path('layout.txt').write_text('\n'.join(' '.join(map(str,[j,x,y,w,h])) for (j,w,h),(x,y) in layout.items()))

# Index exact block IDs, not loose ore items, from this server's installed definitions.
ores={}
for path in assets.namelist():
 if not path.startswith('Server/Item/Items/Ore/') or not path.endswith('.json'):continue
 material=path.split('/')[-2]
 if material not in 'Copper Iron Silver Gold Thorium Cobalt Adamantite Mithril Onyxium Prisma'.split():continue
 name=Path(path).stem
 if not (name=='Ore_'+material or name.startswith('Ore_'+material+'_')):continue
 data=json.loads(assets.read(path))
 if 'BlockType' in data or data.get('Parent','').startswith(('Ore_'+material+'_','Rock_','Soil_')):
  ores[name]=material
entries=',\n'.join('  Map.entry("'+name+'",Progress.Ore.'+material+')' for name,material in sorted(ores.items()))
Path('src/OreBlocks.java').write_text('package evertool;\nimport java.util.Map;\n// Generated from installed ore block definitions.\nfinal class OreBlocks {\n static final Map<String,Progress.Ore> ids=Map.ofEntries(\n'+entries+'\n );\n}\n',encoding='utf8')
print(len(ores),'ore block definitions')
