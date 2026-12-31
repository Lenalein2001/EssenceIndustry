package com.neolena.essenceindustry.fusion;

/** Local emissive status strips. No world relights, packets or per-tick block changes. */
final class FusionLighting {
    private FusionLighting(){}
    static int strip(String phase,double power,double crest,boolean stellarator){
        double glow=Math.clamp(power,0.,1.);
        return switch(phase){
            case "warning" -> mix(0xff5026,0xffb956,crest*.85);
            case "starting" -> mix(0xfa7625,0xffefa0,glow*(.54+.46*crest));
            case "shutdown" -> mix(0x443352,0xf26c43,glow);
            case "running" -> stellarator
                ?mix(0x674ae0,0x8cfcff,glow*(.18+.82*crest))
                :mix(0x1062ad,0x84ffdb,glow*(.18+.82*crest));
            default -> 0xff30475c;
        };
    }
    private static int mix(int a,int b,double t){
        int r=(int)((a>>16)*(1-t)+(b>>16)*t);
        int g=(int)(((a>>8)&255)*(1-t)+((b>>8)&255)*t);
        int blue=(int)((a&255)*(1-t)+(b&255)*t);
        return 0xff000000|(r<<16)|(g<<8)|blue;
    }
}
