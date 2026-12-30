"""Build only the local preview, rebasing Main's absolute animation deltas to each held form."""
import sys, copy, json, math, zipfile
from pathlib import Path
root=Path(__file__).resolve().parent
pack=root/'pack'
models=root.parent/'models'
game=zipfile.ZipFile(sys.argv[1])
references={Path(p).stem:p for p in game.namelist() if p.startswith("Server/Item/Items/") and p.endswith(".json")}
def write(path,obj):
    p=pack/path
    p.parent.mkdir(parents=True,exist_ok=True)
    p.write_bytes(obj if isinstance(obj,bytes) else json.dumps(obj,indent=2).encode())
def read(name):
    return json.loads((models/name).read_bytes())
def xyz(v):return dict(zip('xyz',v))
def quat(angle):
    return dict(x=math.sin(angle/2),y=0,z=0,w=math.cos(angle/2))
def angle(q):
    assert not q['y'] and not q['z']
    return 2*math.atan2(q['x'],q['w'])
def sample(track,chan,last):
    keys=track.get(chan,[])
    if not keys:return 0. if chan=='orientation' else [0.,0.,0.]
    k=keys[-1 if last else 0]['delta']
    return angle(k) if chan=='orientation' else [k[d] for d in 'xyz']
def state(anim,last):
    return {n:(sample(anim.get(n,{}),'position',last),sample(anim.get(n,{}),'orientation',last)) for n in groups}
main=read('evertoolMain.bbmodel')
nodes={e['uuid']:e for e in main['groups']+main['elements']}
groups={g['name'] for g in main['groups']}
forms=['Pickaxe','Hatchet','Sword']
poses={'Pickaxe':state({},False)}
for f in forms[1:]:
    poses[f]=state(read('animation.'+f.lower()+'.blockyanim')['nodeAnimations'],True)
def rig(model,f):
    grip=model['nodes'][0]['children'][0]
    assert grip['orientation']['y']==1
    blank=grip['children'][0]['shape']
    box=grip['children'][0]['children'][0]['shape']
    def bone(o,parent):
        g=nodes[o['uuid']]
        n=g['name']
        delta,a=poses[f][n]
        pos=xyz([x-y+z for x,y,z in zip(g['origin'],parent,delta)])
        assert not any(g['rotation'][1:])
        result=dict(id=str(100+main['groups'].index(g)),name=n,position=pos,orientation=quat(math.radians(g['rotation'][0])+a))
        children=o['children']
        if len(children)==1 and isinstance(children[0],str):
            e=nodes[children[0]]
            assert not any(e.get('rotation',[]))
            s=copy.deepcopy(box)
            s['settings']['size']=xyz([b-a for a,b in zip(e['from'],e['to'])])
            s['offset']=xyz([(a+b)/2-c for a,b,c in zip(e['from'],e['to'],g['origin'])])
            result['shape']=s
        else:
            result.update(shape=blank,children=[bone(c,g['origin']) for c in children])
        return result
    moving=[bone(o,[0,17,0]) for o in main['outliner'] if nodes[o['uuid']]['name'] in ('Fragmento_Grnade','lamina2')]
    grip['children']=[c for c in grip['children'] if c['name'] not in ('Fragmento_Grnade','lamina2')]+moving
    def flatten(n):
        yield n
        for child in n.get('children',[]):yield from flatten(child)
    allnodes=list(flatten(model['nodes'][0]))
    assert sum(n['shape']['type']!='none' for n in allnodes)==36
    assert len(set(n['id'] for n in allnodes))==len(allnodes)
    return model
animations={}
for lang in ('en-US','pt-BR'):
    write('Server/Languages/'+lang+'/server.lang',b'')
# Keep the original plugin ID for existing worlds and the plugin data directory.
manifest=dict(Group='Pedro',Name='EvertoolPreview',ServerVersion='=0.8.3',IncludesAssetPack=True)
manifest.update(Version='1.0.1',Description='Evertool: Crouch + Right Click to open the form wheel.',Main='evertool.Evertool',Authors=[dict(Name='mil')])
write('manifest.json',manifest)
for f in forms:
    path='Server/Item/Items/Evertool_'+f+'.json'
    native=json.loads(game.read(references[('Weapon_' if f=='Sword' else 'Tool_')+f+'_Crude']))
    item=dict(Model='Items/Evertool/Evertool_'+f+'.blockymodel',
              TranslationProperties={},InteractionVars=native['InteractionVars'])
    if f=='Sword':
        item['Parent']='Template_Weapon_Sword'
    else:
        item.update(Categories=['Items.Tools'],PlayerAnimationsId=f,MaxStack=1,
                    Interactions=dict(Primary=f+'_Attack'),Utility=dict(Compatible=True),ItemSoundSetId='ISS_Weapons_Wood')
    item['TranslationProperties']['Description']='server.items.Evertool_'+f+'.description'
    for lang in ['en-US','pt-BR']:
        loc=pack/('Server/Languages/'+lang+'/server.lang')
        with loc.open('a',encoding='utf8') as stream:
            stream.write('items.Evertool_'+f+'.description = Crouch + Right Click to open the wheel. Click a form to switch or press Esc to cancel.\n')
    asset='Common/'+item['Model']
    write(asset,rig(read('EvertoolGrip.blockymodel'),f))
    if f=='Sword':
        item['Interactions']=dict(Primary='Root_Weapon_Sword_Primary',Ability1='Root_Weapon_Sword_Signature_Vortexstrike')
    item.update(DropOnDeath=False,DurabilityLossOnDeath=False)
    item['Interactions']['Secondary']='Evertool_Sword_Secondary' if f=='Sword' else 'Evertool_Wheel'
    write(path,item)
    for dest in forms:
        if f==dest:continue
        file=(dest if f=='Pickaxe' else f+'_to_'+dest).lower()
        anim=read('animation.'+file+'.blockyanim')
        assert anim['duration']==60 and not anim['holdLastKeyframe']
        tracks=anim['nodeAnimations']
        assert set(tracks)<=groups
        for name in groups:
            pos,ang=poses[f][name]
            track=tracks.get(name,{})
            for ch in ('position','orientation'):
                keys=track.get(ch,[])
                for k in keys:
                    d=k['delta']
                    if ch=='position':
                        k['delta']=xyz([d[axis]-v for axis,v in zip('xyz',pos)])
                    else:k['delta']=quat(angle(d)-ang)
            for end,target in [(False,f),(True,dest)]:
                ep,ea=poses[target][name]
                assert max(abs(a+b-c) for a,b,c in zip(pos,sample(track,'position',end),ep))<1e-6
                assert abs(ang+sample(track,'orientation',end)-ea)<1e-6
        key=f+'To'+dest
        ap='Characters/Animations/Evertool/'+key+'.blockyanim'
        anim['holdLastKeyframe']=True
        write('Common/'+ap,anim)
        animations[key]=dict(FirstPerson=ap,ThirdPerson=ap,ThirdPersonMoving=ap,Speed=1,BlendingDuration=0)
write('Server/Item/Animations/EvertoolMorph.json',dict(Parent="Sword",Animations=animations,UseFirstPersonOverrides=False))
write('Server/Item/RootInteractions/Evertool_Wheel.json',dict(RequireNewClick=True,ClickQueuingTimeout=0,Interactions=['Evertool_Open']))
(pack/'Server/Item/Interactions/Evertool_Hold.json').unlink(missing_ok=True)
write('Server/Item/Interactions/Evertool_Open.json',dict(Type='OpenCustomUI',Page=dict(Id='EvertoolWheel')))
print('3 forms, 6 clips verified')

(pack/'Server/InputActions/Evertool_Modifier.json').unlink(missing_ok=True)

# Route once at click start. The native guard owns the held input and release.
guard='Root_Weapon_Sword_Secondary_Guard'
root=json.loads(game.read(next(n for n in game.namelist() if n.endswith('/'+guard+'.json'))))
root['Interactions']=[dict(Type='Condition',Crouching=True,Next='Evertool_Open',
    Failed=dict(Type='Replace',Var='Evertool_Guard',DefaultOk=True,DefaultValue=guard))]
write('Server/Item/RootInteractions/Evertool_Sword_Secondary.json',root)
