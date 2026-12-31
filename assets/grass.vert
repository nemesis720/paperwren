// Each blade bends with four layers of wind noise, each blowing its own way
attribute vec4 a; attribute vec2 b;            // a: x, depth, random, height   b: side, level up the blade
uniform vec2 res; uniform float hor,foc,time,travel,wind,flash; uniform vec3 low,high,fog;
varying vec3 col;
float layer(vec2 g,float dir,vec2 cells,float speed){
 float c=cos(dir),s=sin(dir);
 return n(vec2((g.x*c+g.y*s)*cells.x-speed*travel,(g.y*c-g.x*s)*cells.y)+37.)*2.-1.;}
void main(){
 float z=a.y,r=a.z,H=a.w,l=b.y;
 vec2 g=vec2(a.x,z);
 float w=.12+.42*wind+(.2+.8*wind)*(.62*layer(g,-.35,vec2(.16,.07),.30)+.40*layer(g,.55,vec2(.34,.2),.5)
   +.22*layer(g,-1.15,vec2(.75,.5),.7)+.10*layer(g,.1,vec2(1.9,1.5),1.5));
 w=clamp(w,0.,1.);
 float flutter=.05*sin(time*(5.+4.*r)+r*40.)*w;
 float lean=(.10+.86*w+.25*(fract(r*7.3)-.5)+flutter)*H,up=H*(1.-.27*w*w);
 vec2 at=vec2(a.x+lean*mix(.44*l,l*l,l),up*(1.-(1.-l)*(1.-l)*.35-(1.-l)*.65));
 float half_=max(.9/res.x,(.007+.006*fract(r*13.7))/z*foc)*(1.-l*l);
 vec2 s=vec2(at.x,at.y-1.5)/z*foc; s.x+=b.x*half_;
 gl_Position=vec4(s.x*2.,s.y*2.*res.x/res.y+hor*2.-1.,0.,1.);
 float lit=clamp(.10+.24*fract(r*29.1)+.85*w*w+flash*.12,0.,1.1);
 vec3 c=mix(low,high,lit)*mix(.45,1.08,l)*mix(.55,1.,smoothstep(.6,3.5,z));
 col=mix(c,fog,1.-exp(-z*.034));
}
