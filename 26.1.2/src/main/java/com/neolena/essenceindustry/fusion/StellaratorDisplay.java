package com.neolena.essenceindustry.fusion;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.*;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** Pixel lettering remains legible on the actual world-space screen. */
final class StellaratorDisplay {
    static final Map<Character,String[]> FONT=new HashMap<>();
    static {
        String chars="ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789:/-. ";
        String[] glyphs={
            "01110/10001/10001/11111/10001/10001/10001","11110/10001/10001/11110/10001/10001/11110",
            "01111/10000/10000/10000/10000/10000/01111","11110/10001/10001/10001/10001/10001/11110",
            "11111/10000/10000/11110/10000/10000/11111","11111/10000/10000/11110/10000/10000/10000",
            "01111/10000/10000/10111/10001/10001/01111","10001/10001/10001/11111/10001/10001/10001",
            "11111/00100/00100/00100/00100/00100/11111","00111/00010/00010/00010/10010/10010/01100",
            "10001/10010/10100/11000/10100/10010/10001","10000/10000/10000/10000/10000/10000/11111",
            "10001/11011/10101/10101/10001/10001/10001","10001/11001/10101/10011/10001/10001/10001",
            "01110/10001/10001/10001/10001/10001/01110","11110/10001/10001/11110/10000/10000/10000",
            "01110/10001/10001/10001/10101/10010/01101","11110/10001/10001/11110/10100/10010/10001",
            "01111/10000/10000/01110/00001/00001/11110","11111/00100/00100/00100/00100/00100/00100",
            "10001/10001/10001/10001/10001/10001/01110","10001/10001/10001/10001/10001/01010/00100",
            "10001/10001/10001/10101/10101/10101/01010","10001/10001/01010/00100/01010/10001/10001",
            "10001/10001/01010/00100/00100/00100/00100","11111/00001/00010/00100/01000/10000/11111",
            "01110/10001/10011/10101/11001/10001/01110","00100/01100/00100/00100/00100/00100/01110",
            "01110/10001/00001/00010/00100/01000/11111","11110/00001/00001/01110/00001/00001/11110",
            "00010/00110/01010/10010/11111/00010/00010","11111/10000/10000/11110/00001/00001/11110",
            "01110/10000/10000/11110/10001/10001/01110","11111/00001/00010/00100/01000/01000/01000",
            "01110/10001/10001/01110/10001/10001/01110","01110/10001/10001/01111/00001/00001/01110",
            "00000/00100/00100/00000/00100/00100/00000","00001/00010/00010/00100/01000/01000/10000",
            "00000/00000/00000/11111/00000/00000/00000","00000/00000/00000/00000/00000/00100/00100",
            "00000/00000/00000/00000/00000/00000/00000"};
        if(chars.length()!=glyphs.length)throw new IllegalStateException("Display glyph count");
        for(int i=0;i<chars.length();i++)FONT.put(chars.charAt(i),glyphs[i].split("/"));
    }
    record Status(String phase,double intensity,long steam) {
        boolean running(){return phase.equals("running");}
    }
    static void draw(PoseStack.Pose pose,VertexConsumer out,Status status){
        int active=status.running()?0xff9770de:0xff7390a0;
        text(pose,out,"STELLARATOR",18.36f,3.48f,.020f,0xff94b7cc);
        // Five broad ring sectors echo the five real service bays, instead of a decorative progress bar.
        for(int sector=0;sector<5;sector++)for(int step=0;step<12;step++){
            double start=(sector+(step+.3)/13d)*Math.PI*2/5;
            double end=(sector+(step+1.3)/13d)*Math.PI*2/5;
            ring(pose,out,18.94f,2.87f,.43f,.33f,start,end,(sector*12+step)<Math.round(60*status.intensity)?active:0xff435767);
        }
        text(pose,out,"PLASMA",18.70f,2.97f,.013f,0xffb0c4ce);
        text(pose,out,status.intensity>0?"ON":"OFF",status.intensity>0?18.83f:18.78f,2.79f,.020f,active);
        text(pose,out,status.phase.toUpperCase(Locale.ROOT),19.63f,3.19f,.022f,status.running()?0xff56bfa2:0xffe2c789);
        text(pose,out,"20 FIELD COILS",19.63f,2.91f,.017f,0xff99afc0);
        text(pose,out,"5 FIELD PERIODS",19.63f,2.69f,.017f,0xff99afc0);
        text(pose,out,"STEAM "+String.format(Locale.ROOT,"%,d",status.steam).replace(',',' ')+" MB/T",18.36f,2.30f,.0145f,0xffa4aab6);
    }
    private static void ring(PoseStack.Pose pose,VertexConsumer out,float x,float y,float outer,float inner,double a,double b,int color){
        vertex(pose,out,x+(float)Math.cos(a)*outer,y+(float)Math.sin(a)*outer,color);
        vertex(pose,out,x+(float)Math.cos(b)*outer,y+(float)Math.sin(b)*outer,color);
        vertex(pose,out,x+(float)Math.cos(b)*inner,y+(float)Math.sin(b)*inner,color);
        vertex(pose,out,x+(float)Math.cos(a)*inner,y+(float)Math.sin(a)*inner,color);
    }
    private static void text(PoseStack.Pose pose,VertexConsumer out,String text,float x,float y,float pixel,int color){
        for(int i=0;i<text.length();i++) {String[] glyph=FONT.get(text.charAt(i));
            for(int row=0;row<7;row++)for(int col=0;col<5;col++)if(glyph[row].charAt(col)=='1'){
                float left=x+(i*6+col)*pixel,top=y-row*pixel;
                vertex(pose,out,left,top,color);vertex(pose,out,left,top-pixel,color);
                vertex(pose,out,left+pixel,top-pixel,color);vertex(pose,out,left+pixel,top,color);
            }
        }
    }
    private static void vertex(PoseStack.Pose pose,VertexConsumer out,float x,float y,int color){
        // North-facing console: local screen-right is decreasing world X.
        out.addVertex(pose,40-x,y,-1.786f).setColor(color).setUv(.5f,.5f)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(0,0,-1);
    }
}
