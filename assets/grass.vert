// Each blade is an arc that can bend any way. Three winds cross the field in patches, each turning slowly,
// and the song passes over it as waves. song[] holds the loudness from 2 seconds ago to 2 seconds ahead.
attribute vec4 a; attribute vec2 b;            // a: x, depth, random, height   b: side, level up the blade
uniform vec2 res,d0,d1,d2,o0,o1,o2,sd; uniform float hor,foc,time,wind,flash; uniform float song[18];
uniform vec3 low,high,pale,fog;
varying vec3 col;
void main(){
 float z=a.y,r=a.z,H=a.w,l=b.y;
 vec2 g=vec2(a.x-.22*sin(time*.13),z);
 float n0=n(g*.15+20.-o0),n1=n(g*.27+50.-o1),n2=n(g*.60+90.-o2);
 vec2 W=d0*smoothstep(.30,.80,n0)*1.05+d1*smoothstep(.45,.85,n1)*1.15+d2*smoothstep(.40,.90,n2)*.55;
 W*=.30+.70*wind;
 float along=dot(g-vec2(0.,6.),sd)+3.*(n1-.5);
 float k=clamp(8.5-along*.62/(1.+abs(along)*.035),0.,16.);int i=int(k);
 float beat=mix(song[i],song[i+1],fract(k));
 W+=sd*(beat-.18)*wind*.95;
 float own=r*6.2832*7.;
 vec2 V=W+vec2(cos(own),sin(own))*(.13+.16*fract(r*7.3));
 V+=vec2(cos(own*1.7),.5)*(.025+.07*length(W))*sin(time*(3.+4.*r)+own+l*1.6);
 float bend=max(length(V),.04);vec2 to=V/bend;bend=1.42*(1.-exp(-bend*1.05));
 float seed=step(.975,fract(r*17.3));H*=1.+.20*seed;
 float t=bend*l,out_=H*(1.-cos(t))/bend;
 vec3 at=vec3(g.x+to.x*out_,H*sin(t)/bend,max(z+to.y*out_,.35));
 float thick=(.0085+.0075*fract(r*13.7))*(1.-l*l*.98)*(1.+z*.035)+seed*.011*smoothstep(.4,.68,l)*(1.-smoothstep(.72,1.,l));
 float across=max(.65*foc/res.x,min(thick/at.z,.0062)*foc);
 vec2 s=vec2(at.x,at.y-1.5)/at.z*foc;
 s+=b.x*across*normalize(vec2(cos(t)+.05,-to.x*sin(t)))*step(l,.99);
 gl_Position=vec4(s.x*2.,s.y*2.*res.x/res.y+hor*2.-1.,0.,1.);
 float w=bend/1.2,sheen=w*w*smoothstep(.05,.9,l)*(.62+.38*dot(to,vec2(.8,.6)));      // pale side shows more toward the light
 vec3 c=mix(low,high,clamp(.10+.30*fract(r*29.1)+.80*sheen,0.,1.));
 c+=pale*(.16*sheen*sheen+flash*.10*l)+seed*high*.20*smoothstep(.4,.7,l);
 c*=mix(.42,1.06,l)*mix(.50,1.,smoothstep(.7,4.,z));
 col=mix(c,mix(fog,pale,.55),1.-exp(-z*z*.0008));
}
