"""Render the app's own shaders in Chrome, to check the scene without a phone.
   scene.py OUT CLASSES [video]"""
import json, math, subprocess, sys, pathlib, base64, os
from playwright.sync_api import sync_playwright
R = pathlib.Path(__file__).resolve().parent.parent
A = {p.name: p.read_text() for p in (R/'assets').iterdir()}
out = pathlib.Path(sys.argv[1]); out.mkdir(parents=True, exist_ok=True)
D = json.loads(subprocess.run(['java','-cp',sys.argv[2],'io.github.nemesis720.gust.FieldDump'],capture_output=True,text=True,check=True).stdout)
JS = '''([A,D,W,H,weak])=>{const c=document.createElement('canvas');c.width=W;c.height=H;const g=c.getContext('webgl',{preserveDrawingBuffer:true,antialias:true});
const P=(v,f)=>{const p=g.createProgram();for(const[t,s]of[[g.VERTEX_SHADER,'precision highp float;\\n'+v],[g.FRAGMENT_SHADER,(weak?'precision mediump float;\\n':'precision highp float;\\n')+f]]){const h=g.createShader(t);g.shaderSource(h,s);g.compileShader(h);if(!g.getShaderParameter(h,g.COMPILE_STATUS))throw Error(g.getShaderInfoLog(h));g.attachShader(p,h)}g.linkProgram(p);if(!g.getProgramParameter(p,g.LINK_STATUS))throw Error(g.getProgramInfoLog(p));return p};
const N=A['noise.glsl'],sky=P(A['quad.vert'],weak?A['sky-simple.frag']:N+A['sky.frag']),copy=P(A['quad.vert'],A['copy.frag']),grass=P(N+A['grass.vert'],A['grass.frag']),fogp=P(A['quad.vert'],N+A['fog.frag']),lay=P(A['quad.vert'],A['layer.frag']),mist=P(A['quad.vert'],weak?A['shade.frag']:N+A['weather.frag']);
const buf=a=>{const b=g.createBuffer();g.bindBuffer(g.ARRAY_BUFFER,b);g.bufferData(g.ARRAY_BUFFER,new Float32Array(a),g.STATIC_DRAW);return b},quad=buf([-1,-1,3,-1,-1,3]),field=buf(D.blades);
const target=(w,h)=>{const tex=g.createTexture();g.bindTexture(g.TEXTURE_2D,tex);g.texImage2D(g.TEXTURE_2D,0,g.RGBA,w,h,0,g.RGBA,g.UNSIGNED_BYTE,null);for(const[k,v]of[[g.TEXTURE_MIN_FILTER,g.LINEAR],[g.TEXTURE_MAG_FILTER,g.LINEAR],[g.TEXTURE_WRAP_S,g.CLAMP_TO_EDGE],[g.TEXTURE_WRAP_T,g.CLAMP_TO_EDGE]])g.texParameteri(g.TEXTURE_2D,k,v);
const fb=g.createFramebuffer();g.bindFramebuffer(g.FRAMEBUFFER,fb);g.framebufferTexture2D(g.FRAMEBUFFER,g.COLOR_ATTACHMENT0,g.TEXTURE_2D,tex,0);return{tex,fb,w,h}};
const S=target(W>>1,H>>1),F=target(W>>2,H>>2);
const K=['dark','mid','pale','low','high','fog','ink'];
window.frame=(T,o)=>{const use=(p,w,h)=>{g.useProgram(p);const u=n=>g.getUniformLocation(p,n);g.uniform2f(u('res'),w,h);const V={hor:.5,foc:1.1,rain:T[1][0],motes:T[1][1],sun:T[1][2],moon:T[1][3],flash:0,strike:0,page:0,...o};for(const k in V)if(k!='song'&&k!='air')g.uniform1f(u(k),V[k]);['d0','d1','d2','o0','o1','o2','sd'].forEach((k,i)=>g.uniform2f(u(k),o.air[2*i],o.air[2*i+1]));g.uniform1fv(u('song[0]'),o.song);K.forEach((k,i)=>g.uniform3f(u(k),...T[2][i]))};
const full=(p,w,h)=>{use(p,w,h);g.bindBuffer(g.ARRAY_BUFFER,quad);const l=g.getAttribLocation(p,'p');g.enableVertexAttribArray(l);g.vertexAttribPointer(l,2,g.FLOAT,false,0,0);g.drawArrays(g.TRIANGLES,0,3);g.disableVertexAttribArray(l)};
g.disable(g.BLEND);for(const[t,p]of[[S,sky],[F,fogp]]){g.bindFramebuffer(g.FRAMEBUFFER,t.fb);g.viewport(0,0,t.w,t.h);full(p,t.w,t.h)}
g.bindFramebuffer(g.FRAMEBUFFER,null);g.viewport(0,0,W,H);g.bindTexture(g.TEXTURE_2D,S.tex);full(copy,W,H);g.bindTexture(g.TEXTURE_2D,F.tex);g.blendFunc(g.ONE,g.ONE_MINUS_SRC_ALPHA);
for(let i=0;i<4;i++){g.disable(g.BLEND);use(grass,W,H);g.bindBuffer(g.ARRAY_BUFFER,field);const a=g.getAttribLocation(grass,'a'),b=g.getAttribLocation(grass,'b');g.enableVertexAttribArray(a);g.enableVertexAttribArray(b);g.vertexAttribPointer(a,4,g.FLOAT,false,24,0);g.vertexAttribPointer(b,2,g.FLOAT,false,24,16);g.drawArrays(g.TRIANGLES,D.first[i],D.first[i+1]-D.first[i]);g.disableVertexAttribArray(a);g.disableVertexAttribArray(b);
g.enable(g.BLEND);if(i<3&&!weak){g.useProgram(lay);g.uniform3f(g.getUniformLocation(lay,'pick'),+(i==0),+(i==1),+(i==2));full(lay,W,H)}}
full(mist,W,H);if(g.getError())throw Error('gl');return c.toDataURL('image/jpeg',.95).slice(23)}}'''
W, H = 720, 1560
loud = lambda t: max(0, math.sin(t*2.1))**2*.8 + .1        # a stand-in for a song: a swell every 1.5 s
state = lambda t, **k: dict(time=41+t, air=D['air'][int(t*30)], wind=.8, song=[loud(t+(i-8.5)/4.2) for i in range(18)], **k)
with sync_playwright() as p:
    b = p.chromium.launch(executable_path='/usr/bin/google-chrome', args=['--no-sandbox','--use-gl=angle','--use-angle=swiftshader','--enable-unsafe-swiftshader'])
    pg = b.new_page(); pg.evaluate(JS, [A, D, W, H, False])
    def shot(name, T, o): (out/name).write_bytes(base64.b64decode(pg.evaluate('([T,o])=>frame(T,o)', [T, o])))
    for T in D['themes']:
        shot(T[0]+'.jpg', T, state(0)); shot(T[0]+'-library.jpg', T, state(0, page=1) | {'hor': .8})
    S = D['themes'][0]
    shot('Storm-strike.jpg', S, state(0, flash=.8, strike=.8))
    for i in range(4): shot(f'move{i}.jpg', S, state(i*3.1))
    pg.evaluate(JS, [A, D, W, H, True])                       # what a phone without fine shaders shows
    for T in D['themes']: shot(T[0]+'-weak.jpg', T, state(0))
    pg.evaluate(JS, [A, D, W, H, False])
    print('vertices', D['first'][-1])
    if len(sys.argv) > 3:
        for i in range(int(sys.argv[3])): shot(f'v{i:04}.jpg', D['themes'][i//60 % 3], state(i/30))
