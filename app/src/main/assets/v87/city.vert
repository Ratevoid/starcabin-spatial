#version 300 es
precision highp float;
in vec3 position;uniform mat4 projectionMatrix,viewMatrix;

    uniform mat3 basis; uniform vec3 eye; in vec3 facade;in vec2 tone;
    out vec3 wall;out vec3 info;
    
    
    void main(){
      vec3 p=position-eye;
      wall=facade;info=vec3(tone,length(p));
      gl_Position=projectionMatrix*vec4(mat3(viewMatrix)*(p*basis)*1000.,1.);
      
    }