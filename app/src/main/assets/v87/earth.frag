#version 300 es
precision highp float;
out vec4 pixel;

 precision highp sampler3D;
 uniform sampler3D field;
 uniform sampler2D earthWard,earthBase,earthLights,earthChina,earthMetro,earthBay,earthCloud;
 uniform vec3 eye,sunRay;
 uniform float phase,wind,fade;
 in vec3 ray;
 const float R=6371.;
 const vec3 up=vec3(0.,1.,0.);
 float sat(float v){return clamp(v,0.,1.);}
 float noise3(vec3 p){return texture(field,p/64.).r;}
 float detail(vec3 p){
   return .54*noise3(p)+.27*noise3(p.zxy*2.14)+.13*noise3(p.yzx*4.34)+.06*noise3(p*9.21);
 }
 // First positive crossing, including rays starting inside a layer.
 float hit(float b,float c){
   float d=b*b-c;
   if(d<0.)return -1.;
   return c<0.?sqrt(d)-b:(b<0.?c/(sqrt(d)-b):-1.);
 }
 vec2 coords(vec3 n){
   // Shanghai 31.23 N, 121.48 E. Look NNW across the Yangtze estuary.
   n.xz=mat2(.920505,-.390731,.390731,.920505)*n.xz;
   const float si=.518474806,co=.855092905;
   return vec2(121.48+degrees(atan(n.x,n.y*co+n.z*si)),degrees(asin(clamp(n.y*si-n.z*co,-1.,1.))));
 }
 float interior(vec2 uv){
   vec2 q=min(uv,1.-uv);
   return smoothstep(.015,.15,min(q.x,q.y));
 }
 float bands(vec2 p){
   vec2 uv=vec2(.54,.40)+p*vec2(.00060,.00112)+wind*.000012;
   return texture(earthCloud,uv).r*.72+texture(earthCloud,uv*3.24).r*.34;
 }
 float cover(vec2 p){
   return .47*noise3(vec3(p*.12,4.31))+.53*noise3(vec3(p*.038,1.9));
 }
 float density(vec3 p){
   float h=p.y+.00007848*dot(p.xz,p.xz);
   vec3 v=vec3(p.x+wind*.045,p.y*1.17,p.z+wind*.011);
   float mass=cover(v.xz);
   float cap=1.35+4.2*smoothstep(.24,.82,mass);
   float envelope=smoothstep(1.05,1.58,h)*(1.-smoothstep(cap-1.65,cap,h));
   if(envelope<.01)return 0.;
   float d=detail(v*1.42)+.71*(mass-.48)+.24*envelope-.758;
   return sat(d*4.)*envelope;
 }
 void main(){
   vec3 rd=normalize(ray),o=eye+vec3(0.,R,0.);
   float b=dot(o,rd),c=dot(eye,eye)+2.*R*eye.y;
   float h=c/(length(o)+R);
   float t=hit(b,c);
   float day=1.-smoothstep(.1,1.4,phase),dusk=1.-abs(phase-1.),night=max(0.,phase-1.);
   float mu=max(0.,dot(rd,sunRay));
   float tangent=b<0.?(c-b*b)/(R+sqrt(max(0.,R*R+c-b*b))):h;
   float aerial=exp(-max(0.,h)/8.);
   float rim=exp(-max(0.,tangent)/7.3);
   float elevation=b/length(o);
   float air=sat(aerial*1.4+rim*.95);
   float horizon=exp(-max(0.,elevation)*5.2);
   vec3 zenith=mix(vec3(.018,.11,.36),vec3(.013,.032,.113),dusk);
   vec3 haze=mix(vec3(.50,.715,.94),vec3(1.1,.31,.105),dusk);
   haze=mix(haze,vec3(.012,.029,.064),night);
   zenith=mix(zenith,vec3(.002,.005,.016),night);
   vec3 solar=mix(vec3(1.,.88,.67),vec3(1.,.40,.095),dusk);
   float aura=pow(mu,19.)*.36+pow(mu,180.)*.85+pow(mu,1900.)*2.;
   vec3 sky=mix(zenith,haze,horizon)*aerial;
   sky+=solar*(1.-night)*(aura*max(aerial,rim)+smoothstep(.999943,.99998,mu)*5.);
   vec3 limb=mix(vec3(.036,.29,1.25),vec3(.135,.39,1.08),dusk);
   limb=mix(limb,vec3(.017,.09,.26),night);
   float edge=exp(-max(0.,tangent)/10.);
   sky+=(limb*edge+mix(haze,solar,dusk)*pow(edge,3.3)*.65)*(1.-aerial);
   vec3 col=sky;
   float alpha=max(air,sat(sky.b*4.+sky.r*3.));
   if(t>0.){
     vec3 p=eye+t*rd,N=normalize(o+t*rd);
     vec2 ll=coords(N),uv=ll/vec2(360.,180.)+.5;
     vec2 cn=(ll-vec2(95.,17.))/vec2(41.,35.);
     vec2 bay=(ll-vec2(117.,27.))/vec2(9.,8.);
     vec3 albedo=mix(texture(earthBase,uv).rgb,texture(earthChina,cn).rgb,interior(cn));
     vec3 lights=mix(texture(earthLights,uv).rgb,texture(earthMetro,cn).rgb,interior(cn));
     float water=smoothstep(.022,.097,albedo.b-albedo.r);
     vec3 coast=texture(earthBay,bay).rgb;
     float local=interior(bay)*(1.-smoothstep(.52,.83,coast.r));
     water=mix(water,smoothstep(.018,.097,coast.b-coast.r),local);
     albedo=mix(albedo,coast,local*.87);
     vec2 ward=(ll-vec2(121.30,31.06))/vec2(.40,.34);
     float urbanDetail=interior(ward);
     vec3 buildings=texture(earthWard,ward).rgb;
     albedo=mix(albedo,buildings*vec3(.87,.92,.98),urbanDetail);
     water*=1.-urbanDetail;
     float grazing=1.-sat(-dot(rd,N));
     float glint=pow(max(0.,dot(reflect(rd,N),sunRay)),64.);
     float sunlit=smoothstep(-.045,.08,dot(N,sunRay));
     vec3 sea=vec3(.004,.036,.092)+vec3(.005,.075,.085)*albedo.b;
     vec3 land=pow(albedo,vec3(2.1))*vec3(.87,1.03,.90);
     float tex=detail(vec3(p.xz*3.7,1.15));
     vec3 surface=mix(land*(.60+tex*.74),sea,water);
     surface*=mix(vec3(.092,.15,.29),mix(vec3(1.12),vec3(1.54,.77,.36),dusk),sunlit);
     surface+=solar*water*glint*(.58+tex*.36)*sunlit;
     float urban=pow(max(0.,lights.r-.04),1.45);
     urban*=mix(1.,.1+1.3*smoothstep(.34,.65,buildings.r),urbanDetail);
     surface+=vec3(1.35,.57,.126)*urban*(.28+1.55*tex)*(1.-sunlit*.995);
     float shadow=cover(p.xz+vec2(wind*.045,wind*.011)+sunRay.xz*3.);
     surface*=1.-.39*smoothstep(.43,.64,shadow);
     float path=min(t,7./max(.04,-dot(N,rd)))*(1.-exp(-h/8.));
     float mist=1.-exp(-.007*path-.015*min(t,80.)*aerial);
     vec3 scatterCol=mix(vec3(.063,.225,.511),vec3(.30,.105,.075),dusk);
     scatterCol=mix(scatterCol,vec3(.006,.013,.031),night);
     col=mix(surface,scatterCol,mist);
     col+=limb*.60*pow(grazing,13.)*(1.-aerial);
     col=mix(col,haze,min(.95,aerial*(1.-exp(-t*.026))));
     alpha=1.;
   }
   // High cirrus, with a separate shadow on the curved ground.
   float high=hit(b,c-2.*R*9.-81.);
   vec3 ice=mix(vec3(.91,1.,1.09),vec3(1.25,.63,.35),dusk);
   ice=mix(ice,vec3(.05,.078,.14),night);
   if(high>0.&&(t<0.||high<t)){
     vec3 pos=eye+rd*high;
     float w=bands(pos.xz);
     float cir=smoothstep(.14,.91,w)*(.15+.26*smoothstep(6.,34.,h));
     col=mix(col,ice*(.48+.68*w),cir);alpha=max(alpha,cir);
   }
   if(h<155.){
     float first=h>5.65?hit(b,c-11.3*R-31.9225):0.;
     float last=h<1.05?hit(b,c-11.3*R-31.9225):hit(b,c-2.1*R-1.1025);
     if(last<0.||last<first)last=hit(b,c-11.3*R-31.9225);
     if(t>0.)last=min(t,last);
     if(first>=0.&&last>first){
       float span=min(last-first,23.);
       float stride=span/24.;
       float rand=fract(52.982*fract(dot(gl_FragCoord.xy,vec2(.06711,.00584))));
       float trans=1.;
       vec3 sum=vec3(0.);
       for(int i=0;i<24;i++){
          vec3 p=eye+rd*(first+(float(i)+.34+.32*rand)*stride);
          float d=density(p);
          if(d<.005)continue;
          float light=exp(-1.88*density(p+sunRay*.54)-1.05*density(p+sunRay*1.41));
          float top=smoothstep(1.15,4.4,p.y+dot(p.xz,p.xz)/12742.);
          vec3 base=mix(vec3(.069,.123,.232),vec3(.35,.48,.61),top);
          base*=1.-.84*night-.42*dusk;
          vec3 color=base+ice*(.16+.98*light)*(.55+.55*top+.58*pow(mu,8.));
          float op=1.-exp(-d*stride*2.45);
          sum+=trans*op*color;trans*=1.-op;
          if(trans<.014)break;
       }
       float hazeLoss=(1.-.82*smoothstep(15.,82.,h))*(1.-smoothstep(180.,570.,first));
       col=mix(col,col*trans+sum,hazeLoss);alpha=max(alpha,(1.-trans)*hazeLoss);
     }
   }
   if(alpha<.002)discard;
   pixel=vec4(col/max(alpha,.025),alpha*fade);
   pixel.rgb=mix(12.92*pixel.rgb,1.055*pow(max(pixel.rgb,vec3(0.)),vec3(1./2.4))-.055,step(vec3(.0031308),pixel.rgb));
 }
 