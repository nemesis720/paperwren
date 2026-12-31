"""Render the app's own shaders in Chrome, to check the background without a phone."""
import json, re, subprocess, sys, pathlib
from playwright.sync_api import sync_playwright
R = pathlib.Path(__file__).resolve().parent.parent
A = {p.name: p.read_text() for p in (R/'assets').iterdir()}
src = (R/'src/io/github/nemesis720/gust/Theme.java').read_text()
themes = [[m[0], float(m[1]), [int(x,16) for x in re.findall(r'0x([0-9A-F]{6})\b', m[2])]]
          for m in re.findall(r'new Theme\("(\w+)", 0x\w+, (\d), \w+, false, (.*?)\)', src)]
out = pathlib.Path(sys.argv[1]); out.mkdir(parents=True, exist_ok=True)
field = subprocess.run(['java','-cp',sys.argv[2],'io.github.nemesis720.gust.FieldDump'],capture_output=True,text=True).stdout
JS = '''([A,blades,T,W,H,wind,time])=>{const c=document.createElement('canvas');c.width=W;c.height=H;document.body.style.margin=0;document.body.replaceChildren(c);
const g=c.getContext('webgl',{preserveDrawingBuffer:true});
const P=(v,f)=>{const p=g.createProgram();for(const[t,s]of[[g.VERTEX_SHADER,v],[g.FRAGMENT_SHADER,f]]){const h=g.createShader(t);g.shaderSource(h,s);g.compileShader(h);if(!g.getShaderParameter(h,g.COMPILE_STATUS))throw Error(g.getShaderInfoLog(h));g.attachShader(p,h)}g.linkProgram(p);if(!g.getProgramParameter(p,g.LINK_STATUS))throw Error(g.getProgramInfoLog(p));return p};
const rgb=x=>[(x>>16&255)/255,(x>>8&255)/255,(x&255)/255],K=['dark','mid','pale','low','high','fog'];
const use=p=>{g.useProgram(p);const u=n=>g.getUniformLocation(p,n);g.uniform2f(u('res'),W,H);for(const[k,v]of Object.entries({hor:.5,foc:1.1,time,travel:time*1.2,wind,flash:0,rain:T[1]}))g.uniform1f(u(k),v);K.forEach((k,i)=>g.uniform3f(u(k),...rgb(T[2][i])))};
const quad=g.createBuffer();g.bindBuffer(g.ARRAY_BUFFER,quad);g.bufferData(g.ARRAY_BUFFER,new Float32Array([-1,-1,3,-1,-1,3]),g.STATIC_DRAW);
const full=p=>{use(p);g.bindBuffer(g.ARRAY_BUFFER,quad);const l=g.getAttribLocation(p,'p');g.enableVertexAttribArray(l);g.vertexAttribPointer(l,2,g.FLOAT,false,0,0);g.drawArrays(g.TRIANGLES,0,3);g.disableVertexAttribArray(l)};
full(P(A['quad.vert'],A['noise.glsl']+A['sky.frag']));
const gp=P(A['noise.glsl']+A['grass.vert'],A['grass.frag']);use(gp);const f=new Float32Array(blades);g.bindBuffer(g.ARRAY_BUFFER,g.createBuffer());g.bufferData(g.ARRAY_BUFFER,f,g.STATIC_DRAW);
const a=g.getAttribLocation(gp,'a'),b=g.getAttribLocation(gp,'b');g.enableVertexAttribArray(a);g.enableVertexAttribArray(b);g.vertexAttribPointer(a,4,g.FLOAT,false,24,0);g.vertexAttribPointer(b,2,g.FLOAT,false,24,16);g.drawArrays(g.TRIANGLES,0,f.length/6);g.disableVertexAttribArray(a);g.disableVertexAttribArray(b);
g.enable(g.BLEND);g.blendFunc(g.ONE,g.ONE_MINUS_SRC_ALPHA);full(P(A['quad.vert'],A['noise.glsl']+A['mist.frag']));return g.getError()}'''
with sync_playwright() as p:
    b = p.chromium.launch(executable_path='/usr/bin/google-chrome', args=['--no-sandbox','--use-gl=angle','--use-angle=swiftshader','--enable-unsafe-swiftshader'])
    pg = b.new_page(viewport={'width':720,'height':1560})
    for T in themes:
        for wind in ([.1,.9] if T[0]=='Storm' else [.5]):
            e = pg.evaluate(JS, [A, json.loads(field), T, 720, 1560, wind, 41.0])
            pg.screenshot(path=str(out/f'{T[0]}-{wind}.png')); print(T[0], wind, 'gl error', e)
