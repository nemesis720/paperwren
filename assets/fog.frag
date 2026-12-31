// Volumetric fog. Each ray is marched through a drifting 3D noise in three slices of depth.
// Out: how much fog is in the far, middle and near slice, and how brightly it is lit.
uniform vec2 res,o0; uniform float hor,foc,time,flash,sun,moon,wind;
float h3(vec3 p){p=fract(p*vec3(.1031,.1030,.0973));p+=dot(p,p.yxz+33.33);return fract((p.x+p.y)*p.z);}
float n3(vec3 p){vec3 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);
 return mix(mix(mix(h3(i),h3(i+vec3(1,0,0)),f.x),mix(h3(i+vec3(0,1,0)),h3(i+vec3(1,1,0)),f.x),f.y),
            mix(mix(h3(i+vec3(0,0,1)),h3(i+vec3(1,0,1)),f.x),mix(h3(i+vec3(0,1,1)),h3(i+vec3(1,1,1)),f.x),f.y),f.z);}
float body(vec3 p){
 vec3 q=vec3(p.x*.20-o0.x*1.1,p.y*.75-time*.05,p.z*.20-o0.y*1.1)+60.;
 return n3(q)*.64+n3(q*vec3(2.7,2.3,2.7)+vec3(time*.08,0.,3.))*.36;}
float dens(vec3 p,float b){return smoothstep(.41,.68,b)*exp(-max(p.y-.35,0.)*.72);}
void main(){
 vec2 q=vec2(gl_FragCoord.x-.5*res.x,gl_FragCoord.y-hor*res.y)/(foc*res.x);
 vec3 dir=vec3(q.x,q.y,1.);
 float jit=fract(52.9829189*fract(dot(gl_FragCoord.xy,vec2(.06711056,.00583715))));
 vec3 slice=vec3(0.);float light=0.,sum=.0001,front=1.;
 vec2 lamp=q-(moon>.5?vec2(.21,.60):vec2(.17,.055));
 float glow=(sun*.75+moon*.25)*exp(-length(lamp)*3.)+flash*exp(-length(q-vec2(.16,.05))*3.);
 for(int s=0;s<3;s++){
  float z0=s==0?2.2:s==1?6.5:19.,z1=s==0?6.5:s==1?19.:58.,step_=(z1-z0)/5.,T=1.;
  for(int k=0;k<5;k++){
   float z=z0+(float(k)+.2+.6*jit)*step_;vec3 p=vec3(0.,1.5,0.)+dir*z;
   if(p.y<-.1||p.y>5.)continue;
   float b=body(p),d=dens(p,b)*(s==2?.13:s==1?.34:.50);
   if(d<.0005)continue;
   float al=1.-exp(-d*step_),up=smoothstep(.40,.74,b-.16+.10*p.y);        // thinner fog overhead lets more light in
   light+=front*T*al*(.95-.60*up+.16*p.y);sum+=front*T*al;T*=1.-al;}
  if(s==0)slice.b=1.-T;else if(s==1)slice.g=1.-T;else slice.r=1.-T;
  front*=T;}
 gl_FragColor=vec4(slice,clamp(light/sum*.62+glow*.8,0.,1.));
}
