# Turns models/*.json and *.png into one Java pack, one Bedrock pack and the bone list the plugin moves. No Mojang textures.
import json,os,shutil,zipfile
NS='tattletale'; n4=lambda q: round(q,4); rig=[]; count={}
def w(p,o): os.makedirs(os.path.dirname(p),exist_ok=True); json.dump(o,open(p,'w'),indent=1)
for d in('jpack','bpack'): shutil.rmtree(d,ignore_errors=True)
os.makedirs(f'jpack/assets/{NS}/textures/item'); os.makedirs('bpack/textures/entity')
w('jpack/pack.mcmeta',{"pack":{"description":"The Tattletale and Mama","min_format":97,"max_format":97}})
def model(kind):
    shutil.copy(f'models/{kind}.png',f'jpack/assets/{NS}/textures/item/{kind}.png'); shutil.copy(f'models/{kind}.png',f'bpack/textures/entity/{kind}.png'); bones=[]
    for b in json.load(open(f'models/{kind}.json')):
        n,pv,rt=b['name'],b['pivot'],b['rot']; rig.append(' '.join(map(str,[kind,n,b['parent'] or '-',*pv,*rt,1 if b['cubes'] else 0]))); els=[]; cubes=[]
        for c in b['cubes']:
            f={k:(u,v,u+a,v+h) for k,(u,v,a,h) in c['uv'].items()}
            if 'down' in f: u1,v1,u2,v2=f['down']; f['down']=(u1,v2,u2,v1)
            fr=[n4(8+c['lo'][k]-pv[k]) for k in range(3)]; to=[n4(8+c['hi'][k]-pv[k]) for k in range(3)]; assert all(-16<=q<=32 for q in fr+to),(n,fr,to)
            els.append({"from":fr,"to":to,"faces":{k:{"uv":[q/8 for q in a],"texture":"#skin","tintindex":0} for k,a in f.items()}})
            cubes.append({"origin":[n4(-c['hi'][0]),c['lo'][1],c['lo'][2]],"size":[n4(c['hi'][k]-c['lo'][k]) for k in range(3)],"uv":{k:{"uv":[a2,b2],"uv_size":[a1-a2,b1-b2]} if k in('up','down') else {"uv":[a1,b1],"uv_size":[a2-a1,b2-b1]} for k,(a1,b1,a2,b2) in f.items()}})
        if els:
            count[kind]=count.get(kind,0)+1; w(f'jpack/assets/{NS}/models/item/{kind}_{n}.json',{"textures":{"skin":f"{NS}:item/{kind}","particle":f"{NS}:item/{kind}"},"elements":els})
            # the tint is white until the plugin turns it red for a moment after a hit
            w(f'jpack/assets/{NS}/items/{kind}_{n}.json',{"model":{"type":"minecraft:model","model":f"{NS}:item/{kind}_{n}","tints":[{"type":"minecraft:custom_model_data","index":0,"default":16777215}]}})
        g={"name":n,"pivot":[-pv[0] if pv[0] else 0,pv[1],pv[2]]}
        if b['parent']: g["parent"]=b['parent']
        if any(rt): g["rotation"]=[-rt[0],-rt[1],rt[2]]
        if cubes: g["cubes"]=cubes
        bones.append(g)
    w(f'bpack/models/entity/{kind}.geo.json',{"format_version":"1.12.0","minecraft:geometry":[{"description":{"identifier":f"geometry.{NS}.{kind}","texture_width":128,"texture_height":128,"visible_bounds_width":4,"visible_bounds_height":4,"visible_bounds_offset":[0,1.5,0]},"bones":bones}]})
model('tattletale'); model('mama'); open('rig.txt','w').write('\n'.join(rig)+'\n')
# ---- Bedrock moves them itself, with the same numbers as Rig.java
t="query.life_time"; sp="math.min(query.modified_move_speed * 8.0, 1.0)"; D="query.modified_distance_moved"; hit="math.sin(variable.attack_time*180)"
def R(x=0,y=0,z=0): neg=lambda q: f"-({q})" if isinstance(q,str) else -q; return [neg(x),neg(y),z]   # model angles to Bedrock angles
def mix(a,b,k): return f"(({a}) + (({b}) - ({a}))*{k})"
def walkers(ST,A,lift):
    s,c=f"math.sin({D}*{ST})",f"math.cos({D}*{ST})*{sp}"; return s,c,{"leg_l":{"rotation":R(f"{A[0]} + {c}*{A[1]}"),"position":[0,f"math.max(0, -{s})*{lift}*{sp}",0]},"leg_r":{"rotation":R(f"-{A[0]} - {c}*{A[1]}"),"position":[0,f"math.max(0, {s})*{lift}*{sp}",0]},
     "shin_l":{"rotation":R(f"-3 - math.max(0, -{s})*16*{sp}")},"shin_r":{"rotation":R(f"-3 - math.max(0, {s})*16*{sp}")}}
SN,YE="variable.sniff","variable.yell"
s,c,kid=walkers(120,(2,28),.5); two=lambda a,b,y: mix(mix(a,b,SN),y,YE)
kid["leg_l"]["rotation"]=R(f"2 + {c}*28 + math.max(0, math.sin({t}*540))*26*{YE}")
sob=f"math.max(0, math.sin({t}*210))"
kid.update({"body":{"rotation":R(two(-4,f"-9 - {sob}*4",3),f"{c}*3",f"math.cos({D}*120+90)*{sp}*2"),"position":[0,f"math.abs({s})*.3*{sp}",0]},
 "head":{"rotation":[f"-({two(4,-6,14)}) + query.target_x_rotation*.6",f"query.target_y_rotation*(1 - {YE})",two(-6,-9,f"4 + math.sin({t}*900)*2")]},
 "jaw":{"rotation":R(two(-1,-3,f"-14 - math.abs(math.sin({t}*500))*3"))},
 "arm_r":{"rotation":R(two(f"14 - {c}*14",f"128 + math.sin({t}*240)*9",30),0,two(6,-18,34))},"fore_r":{"rotation":R(two(12,34,30))},
 "arm_l":{"rotation":R(f"12 + {c}*10",0,-14)},"fore_l":{"rotation":R(20)},"bear":{"rotation":R(f"{c}*8 + math.sin({t}*540)*10*{YE}",0,f"math.sin({t}*70)*3")}})
CH="variable.chase"; s,c,ma=walkers(55,(3,20),1)
ma.update({"body":{"rotation":R(f"-4 - {CH}*3 + math.sin({t}*55)*1.2",f"{c}*4",f"math.cos({D}*55+90)*{sp}*4"),"position":[0,f"math.abs({s})*.5*{sp}",0]},
 "head":{"rotation":["query.target_x_rotation*.6 - 2","query.target_y_rotation",f"-3 + math.sin({t}*43)*2"]},"jaw":{"rotation":R(f"-1 - {CH}*4 - math.abs(math.sin({t}*120))*3")},
 "arm_r":{"rotation":R(mix(f"22 - {c}*10",f"100 + math.sin({t}*85)*4 + {hit}*38",CH),0,14)},"fore_r":{"rotation":R(8)},"arm_l":{"rotation":R(mix(f"18 + {c}*10",f"92 - math.sin({t}*85)*4 + {hit}*38",CH),0,-20)},"fore_l":{"rotation":R(8)},
 "khead":{"rotation":R(f"math.sin({t}*50)*5",f"math.sin({t}*38)*16",f"math.sin({t}*61)*5")},"ka0":{"rotation":R(f"math.sin({t}*(90 + 0))*6 + math.sin({t}*330)*13*{CH}")},"ka1":{"rotation":R(f"math.sin({t}*90+70)*6 - math.sin({t}*330)*13*{CH}")},
 "kl0":{"rotation":R(f"{c}*12 + math.sin({t}*75)*5")},"kl1":{"rotation":R(f"-{c}*12 + math.sin({t}*75+120)*5")}})
def creature(kind,bones,init,pre):
    w(f'bpack/animations/{kind}.json',{"format_version":"1.8.0","animations":{f"animation.{NS}.{kind}":{"loop":True,"bones":bones}}})
    w(f'bpack/entity/{kind}.entity.json',{"format_version":"1.10.0","minecraft:client_entity":{"description":{"identifier":f"{NS}:{kind}","materials":{"default":"entity_alphatest"},"textures":{"default":f"textures/entity/{kind}"},"geometry":{"default":f"geometry.{NS}.{kind}"},
     "scripts":{"initialize":init,"pre_animation":pre,"animate":["all"]},"animations":{"all":f"animation.{NS}.{kind}"},"render_controllers":[f"controller.render.{NS}.{kind}"]}}})
    w(f'bpack/render_controllers/{kind}.json',{"format_version":"1.8.0","render_controllers":{f"controller.render.{NS}.{kind}":{"geometry":"Geometry.default","materials":[{"*":"Material.default"}],"textures":["Texture.default"]}}})
ease=lambda v,to: f"{v} = {v} + (({to}) - {v})*math.min(1, query.delta_time*5);"; MO=f"query.property('{NS}:mood')"
creature('tattletale',kid,[f"{SN} = 0;",f"{YE} = 0;"],[ease(SN,f"{MO} == 1 ? 1 : 0"),ease(YE,f"{MO} == 2 ? 1 : 0")]); creature('mama',ma,[f"{CH} = 0;"],[ease(CH,f"query.property('{NS}:chase') ? 1 : 0")])
VER=[0,1,0]; w('bpack/manifest.json',{"format_version":2,"header":{"name":"The Tattletale and Mama","description":"Be quick, or he calls his mama","uuid":"5b0e6c2a-7d14-4f39-9a86-d13c7e20b4f8","version":VER,"min_engine_version":[1,21,0]},"modules":[{"type":"resources","uuid":"c7f1a3d9-28be-4c05-b6e4-90ad5f1e7362","version":VER}]})
w('bpack/textures/textures_list.json',["textures/entity/tattletale","textures/entity/mama"]); shutil.copy('models/mama.png','jpack/pack.png'); shutil.copy('models/mama.png','bpack/pack_icon.png')
def pack(d,out): # fixed dates, so the same model always gives the same file
    with zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED) as z:
        for r,ds,fs in os.walk(d):
            ds.sort()
            for f in sorted(fs): i=zipfile.ZipInfo(os.path.relpath(os.path.join(r,f),d),(2026,1,1,0,0,0)); i.compress_type=zipfile.ZIP_DEFLATED; z.writestr(i,open(os.path.join(r,f),'rb').read())
pack('jpack',f'{NS}-java.zip'); pack('bpack',f'{NS}.mcpack'); print(count,'pieces, java',os.path.getsize(f'{NS}-java.zip'),'bedrock',os.path.getsize(f'{NS}.mcpack'))
