package com.neolena.essenceindustry.nuclear;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Vector3f;

/** Local +Z points out of the cabinet. All faces share one cutout atlas. */
final class PlantMesh {
    static final int FLAT=0, PANEL=1, STEEL=2, VENT=3, EMISSIVE=0xf000f0;
    private final PoseStack.Pose pose;
    private final VertexConsumer out;
    private final int light;
    private final Vector3f normal=new Vector3f();
    PlantMesh(PoseStack.Pose pose,VertexConsumer out,int light){
        this.pose=pose;this.out=out;this.light=light;
    }
    private void vertex(double x,double y,double z,float u,float v,int color,int lux){
        out.addVertex(pose,(float)x,(float)y,(float)z).setColor(0xff000000|color).setUv(u/256f,v/128f)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(lux).setNormal(normal.x,normal.y,normal.z);
    }
    private void axis(float x,float y,float z){normal.set(x,y,z);pose.transformNormal(normal,normal);}
    // Origin at lower left, followed by width and height vectors in local space.
    private void quad(double x,double y,double z,double dx,double dy,double dz,double ux,double uy,double uz,
                      int color,int lux,float u,float v,float w,float h){
        vertex(x,y,z,u,v+h,color,lux);
        vertex(x+dx,y+dy,z+dz,u+w,v+h,color,lux);
        vertex(x+dx+ux,y+dy+uy,z+dz+uz,u+w,v,color,lux);
        vertex(x+ux,y+uy,z+uz,u,v,color,lux);
    }
    void face(double x,double y,double z,double w,double h,int color){
        axis(0,0,1);quad(x,y,z,w,0,0,0,h,0,color,EMISSIVE,1,1,28,28);
    }
    void text(String line,double x,double y,double z,double pixel,int color){
        axis(0,0,1);
        for(int i=0;i<line.length();i++){
            int c=line.charAt(i);
            if(c!=' ')quad(x+i*6*pixel,y,z,pixel*5,0,0,0,pixel*7,0,color,EMISSIVE,c%32*8+.04f,32+c/32*12+.04f,4.92f,6.92f);
        }
    }
    void box(double a,double b,double c,double x,double y,double z,int color,int tile){
        double w=x-a,h=y-b,d=z-c;
        float u=tile*32+.45f;
        axis(0,0,1);quad(a,b,z,w,0,0,0,h,0,color,light,u,.45f,31.1f,31.1f);
        axis(0,0,-1);quad(x,b,c,-w,0,0,0,h,0,color,light,u,.45f,31.1f,31.1f);
        axis(1,0,0);quad(x,b,z,0,0,-d,0,h,0,color,light,u,.45f,31.1f,31.1f);
        axis(-1,0,0);quad(a,b,c,0,0,d,0,h,0,color,light,u,.45f,31.1f,31.1f);
        axis(0,1,0);quad(a,y,z,w,0,0,0,0,-d,color,light,u,.45f,31.1f,31.1f);
        axis(0,-1,0);quad(a,b,c,w,0,0,0,0,d,color,light,u,.45f,31.1f,31.1f);
    }
    /** Twelve-sided motor drum or tapered flange with a closed top. */
    void drum(double x,double y,double z,double r,double top,double end,int color,double angle){
        for(int i=0;i<12;i++){
            double a=angle+i*Math.PI/6,b=a+Math.PI/6;
            double xa=Math.cos(a),za=Math.sin(a),xb=Math.cos(b),zb=Math.sin(b);
            double slope=(r-end)/(top-y)*Math.cos(Math.PI/12),f=1/Math.sqrt(1+slope*slope);
            axis((float)(Math.cos((a+b)*.5)*f),(float)(slope*f),(float)(Math.sin((a+b)*.5)*f));
            vertex(x+xb*r,y,z+zb*r,64.5f,31,color,light);
            vertex(x+xa*r,y,z+za*r,95.5f,31,color,light);
            vertex(x+xa*end,top,z+za*end,95.5f,.5f,color,light);
            vertex(x+xb*end,top,z+zb*end,64.5f,.5f,color,light);
            axis(0,1,0);
            vertex(x,top,z,80,16,color,light);
            vertex(x+xb*end,top,z+zb*end,(float)(80+xb*15),(float)(16+zb*15),color,light);
            vertex(x+xa*end,top,z+za*end,(float)(80+xa*15),(float)(16+za*15),color,light);
            vertex(x,top,z,80,16,color,light);
        }
    }
}
