// Lays one slice of fog over the grass behind it
precision highp float;
uniform sampler2D tex; uniform vec2 res; uniform vec3 pick,fog,pale,mid;
void main(){
 vec2 u=gl_FragCoord.xy/res,e=4./res;                         // four soft taps smooth out the march's grain
 vec4 f=.25*(texture2D(tex,u+e)+texture2D(tex,u-e)+texture2D(tex,u+vec2(e.x,-e.y))+texture2D(tex,u+vec2(-e.x,e.y)));float A=dot(f.rgb,pick)*.90;
 vec3 c=f.a<.5?mix(mix(mid,fog,.45),fog,f.a*2.):mix(fog,pale*1.06,f.a*2.-1.);
 gl_FragColor=vec4(c*A,A);
}
