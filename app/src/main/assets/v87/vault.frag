#version 300 es
precision highp float;out vec4 pixel;

 
 in vec2 p;
 uniform float clock,depth,fade;
 float hash(vec2 p){return fract(52.982*fract(dot(p,vec2(.06711056,.00583715))));}
 float grain(vec2 p){
 vec2 i=floor(p),u=fract(p);u=u*u*(3.-2.*u);
 return mix(mix(hash(i),hash(i+vec2(1.,0.)),u.x),mix(hash(i+vec2(0.,1.)),hash(i+1.),u.x),u.y);
 }
 void main(){
 
 float z=p.y,dist=z-depth;
 float a=p.x+.027*z+.12*sin(.093*z+clock*.7+2.*p.x)+.103*clock;
 vec2 uv=vec2(cos(a)*13.+sin(a)*5.,z*.056+sin(a)*9.+clock*.44);
 float n=grain(uv)+.48*grain(uv*2.57)+.22*grain(uv*6.28);
 float lane=sin(5.*a+n*1.6+.023*z);
 float crest=exp(-abs(lane)*12.)+.23*exp(-abs(lane)*2.);
 float silk=sin(136.*a+17.*n+z*.86);
 float mist=pow(n*.58,3.)*(.33+.65*crest);
 float band=crest*(.2+.14*silk)+mist;
 vec3 tint=mix(vec3(.035,.27,.78),vec3(.27,.88,1.),smoothstep(.7,1.5,n));
 tint=mix(tint,vec3(1.,.52,.16),smoothstep(.5,1.,sin(2.*a+z*.043))*.65+smoothstep(145.,230.,z)*.35);
 float wave=exp(-abs(mod(z+clock*28.,64.)-32.)*.32);
 pixel=vec4(tint*band*(1.6+wave*3.),fade*smoothstep(.2,10.,dist)*(1.-smoothstep(70.,142.,dist)));
 }