#version 300 es
precision highp float;
out vec4 pixel;

    in vec3 wall;in vec3 info;uniform float phase;uniform vec3 eye;
    
    
    void main(){
      
      float dusk=1.-abs(phase-1.),night=max(0.,phase-1.);
      vec2 f=wall.xy*vec2(370.,267.);
      float pane=step(.18,fract(f.x))*step(.34,fract(f.y));
      float cell=fract(sin(dot(floor(f),vec2(19.1,75.19))+info.x*5.)*4616.4);
      vec3 sky=mix(vec3(.44,.66,.9),vec3(.98,.40,.21),dusk);
      sky=mix(sky,vec3(.018,.028,.065),night);
      vec3 wallCol=mix(vec3(.058,.086,.126),vec3(.5,.47,.43),info.x*.8);
      wallCol*=.25+info.y*1.33;
      wallCol*=mix(.62,1.,smoothstep(0.,.07,wall.y));
      wallCol+=vec3(.036,.055,.09)*step(.4,fract(wall.x*66.));
      wallCol=mix(wallCol,vec3(.056,.126,.23)*(.31+info.y*.86),pane*.84);
      wallCol=mix(wallCol,vec3(.24,.26,.28)*(.42+info.x),wall.z);
      wallCol*=mix(vec3(1.),vec3(.95,.44,.24),dusk)*(1.-.94*night);
      wallCol+=vec3(1.5,.74,.28)*pane*(1.-wall.z)*step(.74,cell)*phase*.6;
      vec3 rgb=mix(wallCol,sky,1.-exp(-info.z*.27));
      pixel=vec4(rgb,(1.-smoothstep(1.4,3.,info.z))*(1.-smoothstep(.48,1.32,eye.y)));
      pixel.rgb=mix(12.92*pixel.rgb,1.055*pow(max(pixel.rgb,vec3(0.)),vec3(1./2.4))-.055,step(vec3(.0031308),pixel.rgb));
    }