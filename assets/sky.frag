// Cloud ceiling seen in perspective, then bare ground under the grass
uniform vec2 res; uniform float hor,foc,time,flash; uniform vec3 dark,mid,pale,low;
void main(){
 vec2 q=vec2(gl_FragCoord.x-.5*res.x,gl_FragCoord.y-hor*res.y)/(foc*res.x);
 if(q.y<0.){gl_FragColor=vec4(mix(pale*.62,low*.7,smoothstep(0.,.12,-q.y)),1.);return;}
 vec2 p=vec2(q.x,1.)/(q.y+.075)*.34-vec2(.05,-.03)*time;
 vec2 w=vec2(fbm(p+3.1),fbm(p+vec2(7.7,1.3)));
 float c=smoothstep(.27,.74,fbm(p+1.9*w));
 vec3 col=mix(dark,mid,c);
 col=mix(col,pale,exp(-q.y*9.)*.88);
 col*=mix(.7,1.,smoothstep(.9,.0,q.y));
 col+=flash*vec3(.30,.34,.40)*exp(-length((q-vec2(.18,.16))*vec2(1.,1.7))*3.5)*(.35+c);
 gl_FragColor=vec4(col,1.);
}
