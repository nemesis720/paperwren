// For phones that cannot draw the clouds: the same colours and lights without any noise
uniform vec2 res; uniform float hor,foc,flash,sun,moon; uniform vec3 dark,mid,pale,low,high,fog;
void main(){
 vec2 u=gl_FragCoord.xy/res;float tall=res.y/res.x/foc;
 vec2 q=vec2((u.x-.5)/foc,(u.y-hor)*tall);
 vec3 rim=mix(fog,pale,.55),col;
 if(q.y<0.)col=mix(rim,mix(low,high,.18),smoothstep(0.,.10,-q.y))*mix(1.,.55,smoothstep(.1,.6,-q.y));
 else{
  col=mix(rim,mix(mid,dark,smoothstep(.1,.8,q.y)),smoothstep(0.,.22,q.y));
  col+=sun*high*.55*exp(-length(q-vec2(.17,.055))*3.2);
  float r=length(q-vec2(.21,.60));
  col+=moon*(vec3(.30,.38,.50)*exp(-r*6.5)*.55+vec3(.86,.90,.92)*(1.-smoothstep(.045,.055,r))*.6);
  col+=flash*vec3(.34,.39,.47)*exp(-length(q-vec2(.16,.14))*3.2)*.8;}
 gl_FragColor=vec4(col,1.);
}
