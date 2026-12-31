// Only the shade behind the text, for phones that cannot draw the weather. page: 0 playing screen, 1 library
uniform vec2 res; uniform float hor,page; uniform vec3 ink;
void main(){
 float y=gl_FragCoord.y/res.y;
 float play=.80*(1.-smoothstep(.10,.50,y))+.38*smoothstep(.84,1.,y);
 float list=.46+.42*(1.-smoothstep(hor-.03,hor+.075,y));
 float d=mix(play,list,page);
 gl_FragColor=vec4(ink*d,d);
}
