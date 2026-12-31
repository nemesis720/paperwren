// The sky is soft, so it is drawn small and scaled up. A little grain hides colour steps in the dark parts.
precision highp float;
uniform sampler2D tex; uniform vec2 res;
void main(){
 float g=fract(52.9829189*fract(dot(gl_FragCoord.xy,vec2(.06711056,.00583715))));
 gl_FragColor=vec4(texture2D(tex,gl_FragCoord.xy/res).rgb+(g-.5)/160.,1.);
}
