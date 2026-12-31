// Low fog drifting over the field, rain, and shade behind the text and controls
uniform vec2 res; uniform float hor,foc,time,rain; uniform vec3 fog;
float streak(vec2 p,float k,float speed){
 p.x+=p.y*.28;p*=k;float col=floor(p.x);float r=h(vec2(col,k));
 p.y=p.y*.09+time*speed*(.8+.4*r)+r*17.;float cell=h(vec2(col,floor(p.y)));
 float f=fract(p.y),x=abs(fract(p.x)-.5);
 return step(.80,cell)*smoothstep(.10,.0,x)*smoothstep(0.,.25,f)*smoothstep(.5,.3,f);}
void main(){
 vec2 q=vec2(gl_FragCoord.x-.5*res.x,gl_FragCoord.y-hor*res.y)/(foc*res.x);
 float band=exp(-pow((q.y+.035)/(q.y>-.035?.07:.22),2.));
 float m=fbm(vec2(q.x*2.2-time*.05,q.y*7.+time*.012)+fbm(q*3.+time*.03));
 float A=band*smoothstep(.25,.85,m)*.75;
 vec3 c=fog*A;
 float s=rain*(streak(q,46.,1.5)*.16+streak(q+3.3,27.,1.9)*.13);
 c=c*(1.-s)+vec3(.80,.84,.83)*s;A=A+s-A*s;
 float y=gl_FragCoord.y/res.y,d=.80*smoothstep(.56,.06,y)+.35*smoothstep(.82,1.,y);
 c*=1.-d;A=A+d-A*d;c+=d*vec3(.022,.030,.032);
 gl_FragColor=vec4(c,A);
}
