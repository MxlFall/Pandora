package com.mxlfall.pandora

import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLES20.*
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

/** Equirectangular image projection; only redraw when the viewpoint changes. */
internal class PandoraPanoramaView(context:Context,private val picture:Bitmap):GLSurfaceView(context){
    @Volatile private var yaw=0f
    @Volatile private var pitch=0f
    @Volatile private var fov=80f
    private var lastX=0f
    private var lastY=0f
    private var multi=false
    private val scale=ScaleGestureDetector(context,object:ScaleGestureDetector.SimpleOnScaleGestureListener(){
        override fun onScale(d:ScaleGestureDetector):Boolean{
            fov=(fov/d.scaleFactor).coerceIn(30f,110f);requestRender();return true
        }
    })
    init{
        setEGLContextClientVersion(2)
        setRenderer(object:Renderer{
            private var program=0
            private var texture=0
            private var aspect=1f
            private val vertices=ByteBuffer.allocateDirect(8*4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply{
                put(floatArrayOf(-1f,-1f,1f,-1f,-1f,1f,1f,1f));position(0)
            }
            private fun shader(type:Int,source:String):Int{
                val id=glCreateShader(type);glShaderSource(id,source);glCompileShader(id)
                val status=IntArray(1);glGetShaderiv(id,GL_COMPILE_STATUS,status,0)
                if(status[0]==0){glDeleteShader(id);return 0};return id
            }
            override fun onSurfaceCreated(gl:GL10?,config:EGLConfig?){
                glClearColor(0f,0f,0f,1f)
                val vs=shader(GL_VERTEX_SHADER,"attribute vec2 pos; varying vec2 xy; void main(){xy=pos;gl_Position=vec4(pos,0.0,1.0);}")
                val fs=shader(GL_FRAGMENT_SHADER,"""
                    precision mediump float;
                    varying vec2 xy;
                    uniform sampler2D tex;
                    uniform float yaw;
                    uniform float pitch;
                    uniform float scale;
                    uniform float aspect;
                    void main(){
                      vec3 v=normalize(vec3(xy.x*aspect*scale,xy.y*scale,1.0));
                      float cp=cos(pitch),sp=sin(pitch);
                      v=vec3(v.x,cp*v.y+sp*v.z,-sp*v.y+cp*v.z);
                      float u=fract(atan(v.x,v.z)/6.2831853+0.5+yaw/6.2831853);
                      float t=0.5-asin(clamp(v.y,-1.0,1.0))/3.14159265;
                      gl_FragColor=texture2D(tex,vec2(u,t));
                    }
                """.trimIndent())
                if(vs==0||fs==0)return
                program=glCreateProgram();glAttachShader(program,vs);glAttachShader(program,fs);glLinkProgram(program)
                glDeleteShader(vs);glDeleteShader(fs)
                val linked=IntArray(1);glGetProgramiv(program,GL_LINK_STATUS,linked,0)
                if(linked[0]==0){glDeleteProgram(program);program=0;return}
                val ids=IntArray(1);glGenTextures(1,ids,0);texture=ids[0]
                glBindTexture(GL_TEXTURE_2D,texture)
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR)
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR)
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE)
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE)
                val maximum=IntArray(1);glGetIntegerv(GL_MAX_TEXTURE_SIZE,maximum,0)
                if(picture.width>maximum[0]||picture.height>maximum[0]){texture=0;return}
                GLUtils.texImage2D(GL_TEXTURE_2D,0,picture,0)
                if(glGetError()!=GL_NO_ERROR)texture=0
            }
            override fun onSurfaceChanged(gl:GL10?,w:Int,h:Int){
                glViewport(0,0,w,h);aspect=w.toFloat()/h.coerceAtLeast(1)
            }
            override fun onDrawFrame(gl:GL10?){
                glClear(GL_COLOR_BUFFER_BIT)
                if(program==0||texture==0)return
                glUseProgram(program);glActiveTexture(GL_TEXTURE0);glBindTexture(GL_TEXTURE_2D,texture)
                glUniform1i(glGetUniformLocation(program,"tex"),0)
                glUniform1f(glGetUniformLocation(program,"yaw"),yaw)
                glUniform1f(glGetUniformLocation(program,"pitch"),pitch)
                glUniform1f(glGetUniformLocation(program,"scale"),tan(fov*PI.toFloat()/360f))
                glUniform1f(glGetUniformLocation(program,"aspect"),aspect)
                val pos=glGetAttribLocation(program,"pos")
                vertices.position(0);glEnableVertexAttribArray(pos);glVertexAttribPointer(pos,2,GL_FLOAT,false,0,vertices)
                glDrawArrays(GL_TRIANGLE_STRIP,0,4);glDisableVertexAttribArray(pos)
            }
        })
        renderMode=RENDERMODE_WHEN_DIRTY
        contentDescription="Panorama 360 graus; arraste para olhar e use pinça para ampliar"
    }
    override fun onTouchEvent(e:MotionEvent):Boolean{
        scale.onTouchEvent(e)
        when(e.actionMasked){
            MotionEvent.ACTION_DOWN->{multi=false;lastX=e.x;lastY=e.y}
            MotionEvent.ACTION_POINTER_DOWN->multi=true
            MotionEvent.ACTION_MOVE->if(!multi&&e.pointerCount==1){
                yaw=(yaw-(e.x-lastX)/width.coerceAtLeast(1)*3f)%(2f*PI.toFloat())
                pitch=(pitch+(e.y-lastY)/height.coerceAtLeast(1)*2f).coerceIn(-1.5f,1.5f)
                lastX=e.x;lastY=e.y;requestRender()
            }
        }
        return true
    }
}
