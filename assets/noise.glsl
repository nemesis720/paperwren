// Whole numbers small enough that every graphics chip gets them exactly right. With fractions, chips that round
// differently disagree about the corners two patches share, and the clouds break into shards.
vec4 whole(vec4 x){return x-121.*floor((x+.5)/121.);}
vec4 mixup(vec4 x){return whole((22.*x+1.)*x);}
vec4 corners(vec2 i){vec4 p=whole(vec4(i,i+1.));return mixup(mixup(mixup(p.xzxz)+p.yyww)+7.)/121.;}
float h(vec2 p){return corners(floor(p+.5)).x;}
float n(vec2 p){vec2 i=floor(p),f=p-i;f=f*f*(3.-2.*f);vec4 c=corners(i);
 return mix(mix(c.x,c.y,f.x),mix(c.z,c.w,f.x),f.y);}
float fbm(vec2 p){float a=.5,s=0.;for(int i=0;i<5;i++){s+=a*n(p);p=mat2(1.6,1.2,-1.2,1.6)*p;a*=.5;}return s;}
