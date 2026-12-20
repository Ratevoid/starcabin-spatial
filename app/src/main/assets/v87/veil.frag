#version 300 es
precision highp float;out vec4 frag;

 
 
 uniform float clockT,fold,heat,cloud,pulse;
 float hash(vec2 p){
   vec3 q=fract(vec3(p.xyx)*vec3(.1031,.1030,.0973));
   q+=dot(q,q.yzx+33.33);return fract((q.x+q.y)*q.z);
 }
 float dust(vec2 p){
   vec2 f=fract(p),i=floor(p); f=f*f*(3.-2.*f);
   return mix(mix(hash(i),hash(i+vec2(1,0)),f.x),mix(hash(i+vec2(0,1)),hash(i+1.),f.x),f.y);
 }
 float fog(vec2 p){
   mat2 spin=mat2(1.64,1.21,-1.21,1.64);
   float x=.52*dust(p);p=spin*p;
   x+=.27*dust(p);p=spin*p;
   return x+.14*dust(p)+.07*dust(spin*p);
 }
 void main(){
   
   
   vec2 angles=(gl_FragCoord.xy/vec2(768.,384.)-.5)*vec2(6.28318530718,3.14159265359);
   vec3 n=vec3(sin(angles.x)*cos(angles.y),sin(angles.y),-cos(angles.x)*cos(angles.y));
   float t=clockT;
   float r=max(.002,length(n.xy)+max(n.z,0.));
   float a=atan(n.y,n.x+.000001);
   float z=log(r+.015)-t*1.75;
   vec2 u=vec2(cos(a),sin(a));
   float f=fold;
   vec3 rgb=vec3(.001,.002,.009);
   float opacity=f;
   if(f>.001){
      // A dark pupil with chromatic ribbons shearing at different depths.
      float shear=a+.52*r-.48*t+.36*sin(3.*a+z*.71)+.075*sin(7.*a+z*1.4);
      vec2 bend=vec2(cos(shear),sin(shear));
      float w=fog(bend*3.3+vec2(z*.67,z*.54));
      float ray=fog(bend*vec2(14.,19.)+z);
      float thread=1.-abs(sin(5.*shear+2.2*w+z*.23));
      float arc=exp(-abs(r-.19-.06*sin(4.*a+t*2.3+ray))*38.);
      float whorl=smoothstep(.047,.26,r)*(.11+.89*smoothstep(.28,.85,w));
      vec3 hue=.53+.47*cos(vec3(0.,2.17,4.35)+2.*a+3.2*w+t*.93+z*.16);
      hue=mix(hue*hue,vec3(.14,.38,1.),.18);
      rgb+=hue*whorl*(.09+.61*ray+1.36*pow(thread,5.)+1.41*arc);
      rgb+=vec3(.52,.84,1.)*arc*ray*.33;
      rgb+=vec3(.1,.26,.58)*exp(-r*8.)*.46;
   }
   if(heat+cloud>.001){
      // The shock front hugs the edges of the bow. Wisps slide away
      // from the flight vector as the craft passes through the ice plume.
      float flow=log(.09+r)-t*1.34;
      float eddy=fog(u*3.2+vec2(flow,flow*.43));
      float jets=fog(u*16.+flow*2.+eddy*1.55);
      float x=r+.18*eddy+.081*jets+.085*n.y;
      float rim=smoothstep(.27,.73,x);
      float shock=exp(-abs(x-.57-.075*sin(3.*a+t*2.))*19.);
      float stream=smoothstep(.42,.78,jets);
      vec3 fire=mix(vec3(1.,.055,.012),vec3(1.,.56,.21),stream);
      vec3 ion=mix(vec3(.24,.29,1.),fire,smoothstep(.24,.63,x));
      float glow=heat*(rim*(.26+stream*.68)+shock*.57);
      vec2 uv=n.xy+.19*n.z;
      float swell=fog(uv*4.3+vec2(t*.21,-t*.53));
      float billow=fog(uv*8.4+vec2(t*.62,t*.28)+swell*1.83);
      float frost=fog(uv*17.+vec2(t*.38,-t*.77)+billow*2.1);
      float ice=.48*swell+.37*billow+.15*frost;
      float mist=cloud*(.18+.81*smoothstep(.29,.68,ice));
      vec3 vapor=mix(vec3(.18,.32,.56),vec3(1.,.98,.97),smoothstep(.24,.73,ice));
      opacity=clamp(mist+glow,0.,1.);
      rgb=(ion*glow+vapor*mist+heat*shock*vec3(.74,.32,.2))/max(.001,opacity);
   }
   rgb+=vec3(.5,.74,1.)*pulse;
   float alpha=max(opacity,pulse*.62); frag=vec4(rgb*alpha,alpha);
 }