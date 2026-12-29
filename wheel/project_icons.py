"""Orthographic geometry for the three UI silhouettes. No model writes."""
from itertools import product
from pathlib import Path
from math import cos,sin,radians
import json

def rotate(point,pivot,angles):
    x,y,z=[v-o for v,o in zip(point,pivot)]
    a,b,c=map(radians,angles)
    y,z=y*cos(a)-z*sin(a),y*sin(a)+z*cos(a)
    x,z=x*cos(b)+z*sin(b),z*cos(b)-x*sin(b)
    x,y=x*cos(c)-y*sin(c),x*sin(c)+y*cos(c)
    return [v+o for v,o in zip((x,y,z),pivot)]

def hull(points):
    def chain(seq):
        out=[]
        for x,y in seq:
            while len(out)>1:
                a,b=out[-2];c,d=out[-1]
                if (c-a)*(y-b)-(d-b)*(x-a)>1e-9:break
                out.pop()
            out.append((x,y))
        return out[:-1]
    points=sorted(set(points))
    return chain(points)+chain(reversed(points))

root=Path(__file__).resolve().parent
(root/'projections').mkdir(exist_ok=True)
for name,tilt in [('Hatchet',32),('Pickaxe',27),('Sword',42)]:
    model=json.loads((root.parent/'models'/('evertool'+name+'.bbmodel')).read_bytes())
    nodes={e['uuid']:e for e in model['groups']+model['elements']}
    faces={}
    def walk(entry,parents):
        if isinstance(entry,dict):
            for child in entry['children']:walk(child,[nodes[entry['uuid']]]+parents)
            return
        cube=nodes[entry]
        assert cube['type']=='cube' and cube.get('stretch',[1,1,1])==[1,1,1]
        points=[]
        for vertex in product(*zip(cube['from'],cube['to'])):
            for node in [cube]+parents:
                vertex=rotate(vertex,node['origin'],node.get('rotation',[0,0,0]))
            x,y,z=vertex
            a=radians(tilt)
            points.append((z*cos(a)+y*sin(a),z*sin(a)-y*cos(a)))
        faces[entry]=hull(points)
    for entry in model['outliner']:walk(entry,[])
    assert len(faces)==len(model['elements']) and all(len(h)>=3 for h in faces.values())
    (root/'projections'/(name+'.txt')).write_text(''.join(' '.join(str(round(v,8)) for pt in h for v in pt)+'\n' for h in faces.values()))
    print(name,len(faces),'projected elements')
