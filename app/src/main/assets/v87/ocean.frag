#version 300 es
precision highp float;uniform highp sampler2D bathymetry;uniform vec3 viewer;out vec4 frag;
uniform float time,tide;
uniform vec4 ripples[6];
uniform vec3 sunA,sunB;


float hash(vec2 v){vec3 p=fract(v.xyx*vec3(.103,.113,.137));p+=dot(p,p.yzx+19.1);return fract((p.x+p.y)*p.z);}
float swell(vec2 uv){
 vec2 i=floor(uv),a=fract(uv);a=a*a*(3.-2.*a);
 return mix(mix(hash(i),hash(i+vec2(1,0)),a.x),mix(hash(i+vec2(0,1)),hash(i+1.),a.x),a.y);
}
float sunlit(vec3 r,vec3 l){
 float d=clamp(dot(r,l),0.,1.);
 return .28*pow(d,28.)+.8*pow(d,275.)+3.*pow(d,1700.);
}
void main(){
 vec2 uv=gl_FragCoord.xy/256.-1.;
 vec2 offset=uv*(18.+110.*uv*uv+480.*pow(abs(uv),vec2(12.)));
 vec2 pos=viewer.xz+offset;
 vec2 coord=(pos+vec2(96.5,144.5))/193.;
 float bed=any(greaterThan(abs(coord-.5),vec2(.5)))?-6.:texture(bathymetry,coord).r;
 float amp=smoothstep(-.15,.82,tide-bed)*(1.-smoothstep(80.,460.,length(pos)));
 float h=(.105*sin(dot(pos,vec2(.18,.36))+time*1.35)+.063*cos(dot(pos,vec2(-.44,.47))+time*1.87)+.025*sin(dot(pos,vec2(.83,.57))-time*2.19))*amp;
 vec4 water=vec4(pos,h,tide+h-bed);
 vec3 viewLocal=vec3(-offset.x,viewer.y-tide-h,-offset.y);

 
 vec2 p=water.xy;
 float distanceEye=length(viewLocal);
 float scale=1.-smoothstep(28.,360.,distanceEye);
 float front=0.;
 vec2 normalPush=vec2(0.);
 for(int i=0;i<6;i++){
  vec4 rp=ripples[i];float age=time-rp.z;
  if(age>0.&&age<4.5){
   vec2 v=p-rp.xy;float d=length(v);float s=d-age*4.8;
   float ring=exp(-abs(s)*1.55-age*.67)*rp.w;
   front+=ring*max(0.,cos(s*10.));normalPush+=v/max(.01,d)*ring*sin(s*10.)*.28;
  }
 }
 float a=swell(p*vec2(.51,1.2)+time*vec2(.19,.58));
 float b=swell(p*vec2(1.31,2.74)+vec2(time*.42,-time*.61)+a);
 float c=swell(p.yx*vec2(4.51,2.1)+vec2(time*.82,-time*.17)+b);
 float f=(a-.5)*.12+(b-.5)*.078+(c-.5)*.033;
 vec2 dn=vec2(-.024,.029)*sin(p.x*.4-p.y*.47-time*1.87)+vec2(.019,.038)*cos(dot(p,vec2(.18,.36))+time*1.35);
 vec2 detail=vec2(dFdx(f),dFdy(f));vec2 x=dFdx(p),y=dFdy(p);
 float det=x.x*y.y-x.y*y.x;
 dn+=clamp((detail.x*y.yx-detail.y*x.yx)*vec2(1.,-1.)/(sign(det)*max(abs(det),.0000001)+1e-10),-.32,.32)*.41;
 vec3 N=normalize(vec3(-dn.x*scale+normalPush.x,1.,-dn.y*scale+normalPush.y));
 vec3 V=normalize(viewLocal);vec3 reflected=reflect(-V,N);
 float fres=pow(1.-clamp(dot(V,N),0.,1.),4.);
 float shallows=1.-smoothstep(.18,2.6,water.w);
 vec3 depth=mix(vec3(.009,.086,.129),vec3(.047,.365,.33),shallows);
 depth*=.87+water.z*.8+.17*a;
 vec3 sky=mix(vec3(.34,.438,.48),vec3(.035,.132,.239),smoothstep(-.03,.41,reflected.y));
 sky+=vec3(.52,.22,.062)*pow(max(0.,dot(reflected,sunA)),10.);
 vec3 col=mix(depth,sky,.14+.76*fres);
 col+=vec3(1.5,.8,.36)*sunlit(reflected,sunA)+vec3(.42,.82,1.12)*sunlit(reflected,sunB);
 float shore=1.-smoothstep(.018,.32,water.w+f*1.4);
 float foam=shore*smoothstep(.31,.64,c*.62+b*.38)+.47*smoothstep(.146,.207,water.z+f)*smoothstep(.35,.8,b);
 col=mix(col,vec3(.65,.86,.83),min(.88,foam));
 col+=vec3(.3,.73,.74)*front;
 float fog=smoothstep(140.,6200.,distanceEye);
 col=mix(col,vec3(.096,.18,.222),fog*.82);
 frag=vec4(pow(max(col,vec3(0.)),vec3(.454545)),1.);
}
