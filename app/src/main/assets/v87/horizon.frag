#version 300 es
precision highp float;
in vec2 vP;out vec4 result;

 
 
 
 uniform float uTime;
 uniform sampler2D orbits;
 uniform vec2 lean;
 float hash(vec2 p){vec3 a=fract(p.xyx*vec3(.1031,.11369,.13787));a+=dot(a,a.yzx+19.19);return fract((a.x+a.y)*a.z);}
 float noise(vec2 p){
   vec2 a=floor(p),w=fract(p);w=w*w*(3.-2.*w);
   return mix(mix(hash(a),hash(a+vec2(1,0)),w.x),mix(hash(a+vec2(0,1)),hash(a+1.),w.x),w.y);
 }
 void main(){
   
   vec2 p=mat2(.985,-.173,.173,.985)*(vP-lean*.045);
   float r=length(p),b=r*10.9;
   vec2 n=p/max(r,.0001);
   vec4 farRay=texture(orbits,vec2(b/14.,256.5/257.));
   vec3 dir=vec3(n*(farRay.g*2.-1.),farRay.b*2.-1.);
   vec2 sky=vec2(atan(dir.x,dir.z),asin(clamp(dir.y,-1.,1.)))+lean*.08;
   vec2 uv=sky*105.;
   float star=hash(floor(uv));
   float blur=length(fwidth(uv));
   float point=smoothstep(.89,1.,star)*exp(-dot(fract(uv)-.5,fract(uv)-.5)*40.)/(1.+blur);
   vec3 haze=vec3(.018,.032,.082)*pow(noise(sky*6.),2.);
   vec3 light=vec3(0.);float visibility=1.;
   float inclination=.16+.032*sin(uTime*.17)+lean.y*.034;
   float phi=atan(inclination,-n.y);
   for(int i=0;i<3;i++){
     float inv=texture(orbits,vec2(b/14.,(.5+255.*phi/9.424778)/257.)).r/2.8;
     float rad=1./max(.001,inv);
     float a=atan(cos(phi),n.x*sin(phi));
     float spin=uTime*1.6*pow(3./max(rad,3.),1.5);
     vec2 cell=vec2(rad*3.+.13*sin(4.*a+spin),a+spin);
     float clouds=noise(cell*vec2(.91,4.))+.38*noise(cell*vec2(4.,7.));
     float fine=sin(35.*rad+1.4*clouds-3.*a-spin)*exp(-min(10.,35.*fwidth(rad)));
     float gas=smoothstep(2.98,3.48,rad)*(1.-smoothstep(6.3,11.7,rad));
     float shift=sqrt(max(.04,1.-1.5*inv))/(1.+.79*n.x*sin(phi)*sqrt(max(0.,inv*.5)));
     float flux=gas*(.45+clouds+.19*fine)*pow(shift,3.)*pow(4.7/max(rad,3.),1.64);
     vec3 color=mix(vec3(1.,.124,.027),vec3(1.,.67,.31),smoothstep(.34,1.12,shift+inv));
     light+=visibility*flux*color*2.12;
     visibility*=1.-gas*.87;
     phi+=3.14159265;
   }
   float ring=abs(b-2.598076);
   light+=vec3(1.,.62,.31)*(1.5*exp(-ring*49.)+.27*exp(-ring*6.));
   light+=vec3(.18,.073,.023)*exp(-abs(p.y+.06)*14.-r*1.9);
   light+=visibility*farRay.a*(haze+point*vec3(.80,.88,1.));
   vec3 c=1.-exp(-light);
   result=vec4(c,1.-smoothstep(.88,1.,r));
 }