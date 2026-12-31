// Clouds seen in perspective, with a sun, a moon or a lightning strike, then bare ground under the grass
uniform vec2 res; uniform float hor,foc,time,flash,strike,sun,moon; uniform vec3 dark,mid,pale,low,high,fog;
void main(){
 vec2 q=vec2(gl_FragCoord.x-.5*res.x,gl_FragCoord.y-hor*res.y)/(foc*res.x);
 vec3 rim=mix(fog,pale,.55);                                   // sky and field meet in the same haze
 if(q.y<0.){gl_FragColor=vec4(mix(rim,mix(low,high,.18),smoothstep(0.,.10,-q.y))*mix(1.,.55,smoothstep(.1,.6,-q.y)),1.);return;}
 vec2 p=vec2(q.x,1.)/(q.y+.085)*.36-vec2(.085,-.05)*time;
 vec2 w=vec2(fbm(p+3.1+time*.012),fbm(p+vec2(7.7,1.3)-time*.010));
 float f=fbm(p+2.1*w),c=smoothstep(.25,.72,f);
 float lift=fbm(p+2.1*w+vec2(.10,-.16))-f;                     // which side of the cloud faces the light
 vec3 col=mix(dark,mid,c);
 col+=pale*clamp(-lift*1.9,-.12,.30)*(.35+.65*c);
 vec2 s=q-vec2(.17,.055);float d=length(s*vec2(1.,1.25));
 col+=sun*(high*.55*exp(-d*3.2)+vec3(1.,.83,.58)*exp(-d*d*260.)*.85);
 vec2 m=q-vec2(.21,.60);float r=length(m);
 float disc=(1.-smoothstep(.049,.052,r)),bite=smoothstep(.050,.056,length(m-vec2(-.024,.014)));
 float veil=1.-.75*c;
 col+=moon*(vec3(.30,.38,.50)*exp(-r*6.5)*.55+vec3(.86,.90,.92)*disc*bite*veil);
 vec2 g=q*70.,id=floor(g);float st=h(id);
 vec2 o=fract(g)-.5-(vec2(h(id+3.),h(id+9.))-.5)*.7;
 col+=moon*step(.90,st)*(1.-smoothstep(.0,.10,length(o)))*(.35+.35*sin(time*(.6+st)+st*90.))*(1.-c)*smoothstep(.08,.3,q.y);
 col=mix(col,rim,exp(-q.y*10.)*.92);
 col*=mix(.72,1.,(1.-smoothstep(.05,.95,q.y)));
 col+=flash*vec3(.34,.39,.47)*exp(-length((q-vec2(.16,.14))*vec2(1.,1.5))*3.2)*(.30+c);
 if(strike>.01&&q.y<.30){
  float x=.16+(fbm(vec2(q.y*9.,3.7))-.5)*.20+(n(vec2(q.y*70.,1.))-.5)*.016;
  float e=abs(q.x-x);
  col+=strike*vec3(.82,.88,1.)*((1.-smoothstep(.0008,.0035,e))+.22*exp(-e*55.))*(1.-smoothstep(.20,.30,q.y));}
 gl_FragColor=vec4(col,1.);
}
