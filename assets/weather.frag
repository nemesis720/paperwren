// Rain or drifting motes, and shade behind the text. page: 0 playing screen, 1 library
uniform vec2 res; uniform float hor,foc,time,rain,motes,moon,page,wind; uniform vec3 ink;
float streak(vec2 p,float k,float speed){
 p.x+=p.y*(.16+.16*wind);p*=k;float c=floor(p.x),r=h(vec2(c,k));
 p.y=p.y*.11+time*speed*(.85+.3*r)+r*17.;float on=h(vec2(c,floor(p.y)));
 float f=fract(p.y),x=abs(fract(p.x)-.5);
 return step(.74,on)*(1.-smoothstep(.0,.09,x))*smoothstep(0.,.30,f)*(1.-smoothstep(.32,.42,f));}
float mote(vec2 p,float k,float sp){
 p=p*k-vec2(time*sp*(1.+wind*1.6),time*sp*.22);vec2 i=floor(p);float r=h(i+k);
 vec2 o=fract(p)-.5-.28*vec2(sin(time*.7+r*40.),cos(time*.9+r*70.));
 float glow=mix(.8,.5+.5*sin(time*(.8+r)+r*60.),moon);
 float d=length(o);return step(.72,r)*glow*((1.-smoothstep(.0,.055,d))+.30*moon*exp(-d*d*60.));}
void main(){
 vec2 q=vec2(gl_FragCoord.x-.5*res.x,gl_FragCoord.y-hor*res.y)/(foc*res.x);
 float A=0.;vec3 c=vec3(0.);
 if(rain>.01){float s=rain*(streak(q,64.,2.6)*.13+streak(q+3.3,38.,3.1)*.15+streak(q+8.1,20.,3.8)*.13);c=c*(1.-s)+vec3(.80,.85,.85)*s;A=A+s-A*s;}
 if(motes>.01){float s=motes*min(1.,mote(q,7.,.16)+mote(q+5.,12.,.12)*.7)*(1.-smoothstep(.05,.42,q.y));vec3 g=mix(vec3(1.,.90,.70),vec3(.86,.95,.55),moon);c=c*(1.-s*.5)+g*s;A=A+s*.5-A*s*.5;}
 float y=gl_FragCoord.y/res.y;
 float play=.80*(1.-smoothstep(.10,.50,y))+.38*smoothstep(.84,1.,y);
 float list=.46+.42*(1.-smoothstep(hor-.03,hor+.075,y));
 float d=mix(play,list,page);
 gl_FragColor=vec4(c*(1.-d)+ink*d,A+d-A*d);
}
