from pathlib import Path
import re,json,sys,zipfile,fnmatch
out=Path('pack/Common/UI/Custom/Pages')
forms=['Pickaxe','Hatchet','Sword']
branches=['Efficiency','Overheat','Luck','Abilities']
abilities={
 'Pickaxe':[('Magnetism','Pull nearby mining drops toward you.'),('Vein Miner','Mine connected ore in one action.')],
 'Hatchet':[('Auto-Replant','Replant a sapling after felling a tree.'),('Magnetism','Draw nearby wood drops toward you.')],
 'Sword':[('Ignite','Set a struck enemy on fire.'),('Holy Swing','Deal extra damage to undead and Void creatures.'),('Poison','Poison the target on a direct hit.'),('Magnetism','Pull drops from enemies you kill within 10 blocks.')]}
gold='#e6bf79';pale='#c6d6e5';muted='#90a7bf'
def anchor(x,y,w,h):return f'Anchor: (Left: {x}, Top: {y}, Width: {w}, Height: {h});'
def box(x,y,w,h,bg,body='',id=''):
 return f'Group {id} {{ {anchor(x,y,w,h)} Background: {bg}; {body} }}\n'
def patch(n,b=4):return f'(TexturePath: "../Common/{n}.png", Border: {b})'
def label(x,y,w,h,text,c=pale,size=15,id='',tip='',left=False):
 align='Start' if left else 'Center'
 if tip and not text:
  return f'Group {{ {anchor(x,y,w,h)} Background: #000000(0); TooltipText: "{tip}"; TextTooltipStyle: $C.@DefaultTextTooltipStyle; }}\n'
 extra=f'TooltipText: "{tip}"; TextTooltipStyle: $C.@DefaultTextTooltipStyle;' if tip else 'HitTestVisible: false;'
 return f'Label {id} {{ {anchor(x,y,w,h)} Text: "{text}"; Style: (FontSize: {size}, TextColor: {c}, RenderBold: true, HorizontalAlignment: {align}, VerticalAlignment: Center); {extra} }}\n'
def sprite(name,x,y,w,h,id=''):
 return f'Sprite {id} {{ {anchor(x,y,w,h)} TexturePath: "{name}.png"; Frame: (Width: {w}, Height: {h}, PerRow: 4, Count: 32); FramesPerSecond: 16; HitTestVisible: false; }}\n'
def icon(f,x,y,w):return box(x,y,w,w,f'(TexturePath: "Mode{f}.png")','HitTestVisible: false;')
common='$C = "../Common.ui";\n'
ui=common+'''@Nav = ButtonStyle(
 Default: (Background: #233549),
 Hovered: (Background: #405a72),
 Pressed: (Background: #152234)
);
Group { Anchor: (Width: 1260, Height: 680);
$C.@TextField #PurchaseToken { @Anchor = (Left: 0, Top: 0, Width: 120); Visible: false; }
'''
for i,f in enumerate(forms):
 ui+=f'Button #Tab{f} {{ {anchor(22+85*i,0,82,62)} Background: (TexturePath: "../Common/Tab.png"); TooltipText: "{f}"; TextTooltipStyle: $C.@DefaultTextTooltipStyle; '
 ui+=icon(f,17,5,48)+box(0,0,82,62,'(TexturePath: "../Common/TabSelectedOverlay.png")','HitTestVisible: false;'+box(6,55,70,3,gold),'#Selected'+f)+sprite('AvailableMark',51,1,26,26,'#Notice'+f)+'}\n'
ui+=box(0,58,1260,622,patch('ContainerFullPatch',20))
ui+=box(8,65,1244,46,'(TexturePath: "../Common/ContainerHeader.png", HorizontalBorder: 50, VerticalBorder: 0)')
ui+=label(8,65,1244,46,'UPGRADES',gold,20)
ui+='Button #Exit { Anchor: (Top: 51, Right: 0, Width: 32, Height: 32); Style: (Default: (Background: "../Common/ContainerCloseButton.png"), Hovered: (Background: "../Common/ContainerCloseButtonHovered.png"), Pressed: (Background: "../Common/ContainerCloseButtonPressed.png")); }\n'
ui+=box(16,119,228,542,patch('ContainerPanelPatch'))
ui+=label(32,130,180,24,'PICKAXE',muted,14,'#Mode',left=True)
ui+=box(30,164,64,64,patch('IngredientSlot',24),'ItemIcon #Equipped { Anchor: (Full: 3); ShowItemTooltip: true; }')
ui+=label(102,165,140,28,'Tier',gold,16,'#Material',left=True)+label(102,192,140,25,'Quality',pale,12,'#Rarity',left=True)
ui+=label(24,232,212,22,'For next Tier',pale,15,'#NextTier')
def bar(y,id):
 return box(31,y,195,12,'#536c83',box(2,2,191,8,'#101b26',box(0,0,1,8,'#59aef1','',id)))
ui+=bar(259,'#TierBar')+label(22,271,216,22,'',pale,13,'#TierNeeded')
ui+=box(30,300,198,1,'#394d60')+label(30,304,194,26,'MODE LEVELS',muted,14,left=True)
for i,f in enumerate(forms):
 y=333+i*72
 ui+=icon(f,30,y,30)+label(65,y,94,30,f,pale,15,left=True)+label(154,y,77,30,'',gold,13,'#Level'+f)
 ui+=bar(y+32,'#Bar'+f)+label(24,y+44,212,22,'',muted,13,'#Need'+f)
ui+=box(30,552,198,1,'#394d60')
ui+=label(24,557,212,24,'MODE',muted,14,'#PointMode')
ui+=label(24,585,212,38,'0 Points',gold,22,'#Points')
ui+=box(922,119,322,542,patch('ContainerPanelPatch'))

def columns(y,values,ids,heading=False):
 colors=[muted]*3 if heading else [pale,muted,gold]
 return ''.join(label(x,y,w,27,value,color,13,id,left=i==0)
  for i,(x,w,value,color,id) in enumerate(zip([936,1051,1170],[114,114,62],values,colors,ids)))
ui+=columns(135,['Name','Base numbers','Total'],['','',''],True)
ui+=box(936,169,294,1,'#394d60')
for y,title in [(174,'EFFICIENCY'),(280,'OVERHEAT'),(410,'LUCK')]:
 ui+=label(936,y,294,25,title,'#7cb7df',13,left=True)
for idx,y in enumerate([199,225,307,337,367,437,467,497,251]):
 ui+=columns(y,['','',''],['#Stat'+k+str(idx) for k in ('Name','Base','Total')])
ui+='Group #PowerInfo { '+anchor(936,199,294,52)+' Background: #000000(0); TooltipText: "Details"; TextTooltipStyle: $C.@DefaultTextTooltipStyle; }\n'
ui+=box(936,540,294,1,'#394d60')
ui+=label(936,547,294,24,'Unlocked Abilities','#7cb7df',13,left=True)
for index in range(4):
 y=566+23*index
 ui+=label(936,y,256,23,'',muted,14,f'#Owned{index}',left=True)
 ui+=f'$C.@CheckBox #Enable{index} {{ Anchor: (Left: 1203, Top: {y}, Width: 22, Height: 22); Visible: false; }}\n'
for i,name in enumerate(branches):
 ui+=f'Button #Branch{name} {{ {anchor(254+166*i,119,160,48)} Style: @Nav; '
 ui+=box(0,0,160,48,'#554731','HitTestVisible: false;'+box(0,45,160,3,gold),'#Active'+name)
 ui+=label(0,0,160,48,name.upper(),pale,16,'#Category'+name)+'}\n'
ui+=box(254,176,658,443,'#0f1925','','#Tree')
ui+=label(255,623,656,30,'Each upgrade costs 1 point. Hover a card for details.',muted,14,'#Hint')+'}\n'
def save(name,body):
 assert body.count('{')==body.count('}')
 ids=re.findall(r'(?:Button|Label|Group|ItemIcon) #(\w+)',body)
 assert len(set(ids))==len(ids)
 (out/(name+'.ui')).write_text(body,encoding='utf8')
save('Upgrades',ui)
def lock():
 # Native UI primitives keep the padlock independent of client-only textures.
 colors=['#788fa7','#b8cbde','#e5ecf4','#26374b']
 parts=[(5,1,8,2,2),(3,3,3,7,1),(12,3,3,7,1),(1,8,16,10,0),
        (1,8,16,8,1),(2,8,14,1,2),(7,10,4,3,3),(8,13,2,2,3)]
 return ''.join(box(x+5,y+2,w,h,colors[c],'HitTestVisible: false;') for x,y,w,h,c in parts)
def card_content(idx):
    content=box(1,1,182,94,'#172436')
    content+=box(1,1,182,94,'#193a36','',f'#Bought{idx}')
    content+=box(150,4,28,23,'#000000(0)','HitTestVisible: false;'+lock(),f'#Lock{idx}')
    content+=label(114,4,64,23,'',gold,14,f'#Rank{idx}')
    content+=label(2,25,180,24,'',pale,15,f'#Name{idx}')
    content+=f'Group #Tip{idx} {{ {anchor(1,1,182,52)} Background: #000000(0); TextTooltipStyle: $C.@DefaultTextTooltipStyle; }}\n'
    content+=f'$C.@SmallSecondaryTextButton #Upgrade{idx} {{ @Anchor = (Left: 20, Top: 56, Width: 144); @Text = "Upgrade"; }}\n'
    return content
speed=common+'Group #SpeedSlot { Anchor: (Width: 212, Height: 120);\n'
speed+=box(16,12,184,96,'#3d536b',card_content('S'))
speed+=box(200,60,12,2,'#44586b','','#Link')+box(0,60,16,2,'#44586b','','#Prev')
for level in range(11):
 filename='SkillHalo'+(str(level) if level else '')+'.png'
 speed+=box(4,0,208,120,f'(TexturePath: "{filename}")','HitTestVisible: false; Visible: false;',f'#Pulse{level}')
save('SwordSpeedRank',speed+'}\n')
layouts={'Efficiency':(2,1),'Overheat':(3,4),'Luck':(3,4),'Abilities':(1,2)}
for f in forms:
 panels=dict(layouts)
 if f=='Sword':panels['EfficiencyHoly']=(3,1)
 else:panels['Efficiency']=(1,1)
 for branch,(rows,cols) in panels.items():
  width,height,gap=184,96,40
  efficiency=branch.startswith("Efficiency")
  sword=efficiency and f=="Sword"
  stride=224
  length=stride*(cols-1)+width
  canvas=856 if branch=='Abilities' and f=='Sword' else max(642,length+28)
  body=common+'''Group {
 Anchor: (Full: 0);
 Group #Skills {
  Anchor: (Left: 8, Top: 6, Width: 642, Height: 431);
  LayoutMode: LeftScrolling;
  HitTestVisible: true;
  MouseWheelScrollBehaviour: HorizontalOnly;
  ScrollbarStyle: ( ...$C.@DefaultScrollbarStyle, Spacing: 8, Size: 10 );
  KeepScrollPosition: true;
'''
  body+=f'  Group #SkillCanvas {{ Anchor: (Width: {canvas}, Height: 412);\n'
  if sword:
   body+=f"""Group #SpeedList {{
    Anchor: (Left: 0, Right: 0, Top: {158+(1-rows)*71-12}, Height: 120);
    LayoutMode: Left;
   }}\n"""
  if efficiency or branch in ('Luck','Overheat'):
   start=0
   for row in range(int(sword),rows):
    fixed=branch=='Overheat' or branch=='Luck' and row==1
    size=4 if fixed else 12
    y=158+(2*row-rows+1)*71-12
    body+=f"""Group #History{start} {{
     Anchor: (Left: 0, Right: 0, Top: {y}, Height: 120);
     LayoutMode: Left;
"""
    if not fixed:body+=f'Group #Spacer{start} {{ Anchor: (Width: 212, Height: 120); }}'
    for idx in range(start,start+size):
     body+=f'Group #Slot{idx} {{ Anchor: (Width: 212, Height: 120); Visible: {str(fixed).lower()}; '
     body+=box(16,12,184,96,'#3d536b',card_content(idx))
     if idx>start:body+=box(0,60,16,2,'#44586b')
     if not fixed or idx<start+size-1:body+=box(200,60,12,2,'#44586b','',f'#Link{idx}')
     for level in range(11):
      filename='SkillHalo'+(str(level) if level else '')+'.png'
      body+=box(4,0,208,120,f'(TexturePath: "{filename}")','HitTestVisible: false; Visible: false;',f'#PulseCard{idx}F{level}')
     body+='}\n'
    body+='}\n'
    start+=size
   save('Tree'+f+branch,body+'} } }\n')
   continue
  positions=[(16,14),(228,14)]
  if f=='Sword':positions+=[(440,14),(652,14),(16,155),(16,296),(228,155),(440,155),(440,296)]
  for i,(x,y) in enumerate(positions):
   core=y==14
   if not core:body+=box(x+91,y-45,2,45,'#44586b')
   content=card_content(i)
   if core:content=content.replace('#172436','#412e50').replace('#193a36','#534070')
   body+=box(x,y,184,96,'#d5a5ff' if core else '#3d536b',content,f'#Card{i}')
  for level in range(11):
   filename='SkillHalo'+(str(level) if level else '')+'.png'
   body+=f'Group #Glow{level} {{ Anchor: (Full: 0); HitTestVisible: false; Visible: {str(level==0).lower()};\n'
   for i,(x,y) in enumerate(positions):
    body+=box(x-12,y-12,208,120,f'(TexturePath: "{filename}")','HitTestVisible: false; Visible: false;',f'#Halo{level}Card{i}')
   body+='}\n'
  save('Tree'+f+branch,body+'} } }\n')
# Resolve the installed group patterns once. Runtime checks exact role IDs only.
assets=zipfile.ZipFile(sys.argv[1])
patterns=[]
def group(path):
 data=json.loads(assets.read('Server/NPC/Groups/'+path+'.json'))
 patterns.extend(data.get('IncludeRoles',[]))
 for child in data.get('IncludeGroups',[]):group('Undead/'+child)
group('Undead');group('Void')
roles=set()
for n in assets.namelist():
 if not n.startswith('Server/NPC/Roles/') or not n.endswith('.json'):continue
 role=Path(n).stem
 if role.startswith(('Template_','Component_','Cinematic_','Void_Anomaly_Crystal_')) or role.endswith('_Marker'):continue
 if '/Undead/' in n or '/Void/' in n or any(fnmatch.fnmatchcase(role,p) for p in patterns) or role in {'Bear_Voidtaken','Bear_Voidtaken_Tentacle','Golem_Guardian_Void'}:
  roles.add(role)
print(len(roles),'Holy Swing target roles')
java='''package evertool;
// Generated from the card descriptions and equipped item assets.
final class SkillTips {
 static final java.util.Set<String> holyTargets=java.util.Set.of(ROLE_IDS);
 static final String[][][] abilities={
'''
java=java.replace("ROLE_IDS",",".join(map(json.dumps,sorted(roles))))
for form in forms:
 java+='{'+','.join('{'+','.join(map(json.dumps,pair))+'}' for pair in abilities[form])+'},\n'
java+='};\n'
Path('src/SkillTips.java').write_text(java+'}\n',encoding='utf8')
# Precomputed alpha and lift keep legacy HUD updates to visibility and text.
hud = ['Group { Anchor: (Width: 420, Height: 320); HitTestVisible: false;']
for row in range(3):
 for frame in range(12):
  alpha=min(frame+1,12-frame)/6
  top=200+row*34+round(12*(1-alpha)**2 if frame<6 else 0)
  key=f'F{row}x{frame}'
  hud.append(f'Group #{key} {{ Visible: false; Anchor: (Top: {top}, Height: 34, Width: 420);')
  layers=[] if not row else [(5,.08),(4,.12),(3,.18),(2,.28),(1,.48)]
  for i,(offset,a) in enumerate(layers+[(0,1)]):
   color='#127aff' if offset else ('#ffcf57' if row==2 else '#ffffff')
   size=16 if not row else 18
   hud.append(f'Label #{key}L{i} {{ Anchor: (Top: {offset}, Height: 26, Width: 420); Style: (FontSize: {size}, RenderBold: true, Alignment: Center, TextColor: {color}({alpha*a:.3f})); }}')
  hud.append('}')
hud.append('}')
(out/'EvertoolFeedback.ui').write_text('\n'.join(hud))

effects=Path('pack/Server/Entity/Effects')
effects.mkdir(exist_ok=True,parents=True)
for parent,cause in [('Burn','Fire'),('Poison','Poison')]:
 for n in range(1,26):
  (effects/f'ET{parent}{n}.json').write_text(json.dumps(dict(Parent=parent,Infinite=False,OverlapBehavior='Overwrite',DamageCalculatorCooldown=1,DamageCalculator=dict(BaseDamage={cause:n}))))
