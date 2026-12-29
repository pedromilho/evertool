from pathlib import Path
import json,sys,zipfile,copy
z=zipfile.ZipFile(sys.argv[1])
server=Path('pack/Server/Item')
def save(name,data):
 p=server/(name+'.json')
 p.parent.mkdir(parents=True,exist_ok=True)
 p.write_text(json.dumps(data,separators=(',',':')))
refs={Path(p).stem:p for p in z.namelist() if p.startswith('Server/Item/Interactions/') and p.endswith('.json')}
anims=json.loads(z.read('Server/Item/Animations/Sword.json'))['Animations']
for rank in range(1,11):
 rate=1+rank*.05
 anim='EvertoolSpeed'+str(rank)
 clips={}
 for key in ('SwingLeft','SwingRight','SwingDownStrong','StabDashCharged'):
  clip=copy.deepcopy(anims[key])
  clip['Speed']=clip.get('Speed',1)*rate
  clips[key]=clip
 save('Animations/'+anim,dict(Parent='Sword',Animations=clips))
 for tier in range(1,7):
  base='Evertool_Sword'+('_T'+str(tier) if tier>1 else '')
  data=json.loads((server/'Items'/(base+'.json')).read_bytes())
  vars=data['InteractionVars']
  for key in ['Swing_'+side+suffix for side in ('Left','Right','Down') for suffix in ('','_Selector')]+['Thrust_Selector']:
   action=vars[key]['Interactions'][0]
   parent=json.loads(z.read(refs[action['Parent']]))
   action['RunTime']=parent['RunTime']/rate
   if key.endswith('Selector'):
    pad=copy.deepcopy(parent['Next'])
    pad['RunTime']/=rate
    action['Next']=pad
  save('Items/Speed/'+base+'_S'+str(rank),dict(Parent=base,PlayerAnimationsId=anim,Categories=[],InteractionVars=vars))
