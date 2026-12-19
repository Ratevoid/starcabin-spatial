#version 300 es
layout(location=0) in vec3 position;layout(location=1) in vec2 uv;uniform mat4 projectionMatrix, modelViewMatrix;

 
 
 out vec2 p;
 void main(){
 p=uv;
 gl_Position=projectionMatrix*modelViewMatrix*vec4(position,1.);
 
 }