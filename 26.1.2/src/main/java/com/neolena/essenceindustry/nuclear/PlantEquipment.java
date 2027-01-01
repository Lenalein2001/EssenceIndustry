package com.neolena.essenceindustry.nuclear;

import static com.neolena.essenceindustry.nuclear.PlantMesh.*;

/** Cosmetic equipment is keyed to the existing plant manifests. No space is reserved outside the build. */
final class PlantEquipment {
    static final int ENRICHER=0, RECOVERY=1, PRESS=2, REACTOR=3;
    private static final int FRAME=0x354858, INSET=0x182732, CAP=0xb6c8c9, JACK=0x8298a7, COPPER=0xbe7953;
    private static final int[] TINT={0x42c7ce,0xb88add,0xf09944,0x88cc65};
    static int tint(int kind){return TINT[kind];}
    static void draw(PlantMesh m,int kind,boolean front,boolean roof,PanelReading reading,double phase){
        boolean active=reading.running();
        int band=tint(kind), glow=active?band:0x344354;
        switch(kind){
            case ENRICHER -> {
                // Each bearing housing sits above a centrifuge. The two central actuators stay accessible.
                if(roof)for(int side:new int[]{-1,1}){
                    double x=side;
                    m.box(x-.19,5,-5.4,x+.19,5.21,-.57,FRAME,STEEL);
                    for(double z:new double[]{-4.5,-2.5}){
                        m.drum(x,5,z,.86,5.16,.83,FRAME,0);
                        m.drum(x,5.16,z,.81,5.34,.68,CAP,0);
                        m.drum(x,5.34,z,.67,5.69,.67,FRAME,0);
                        m.drum(x,5.69,z,.69,5.76,.69,band,0);
                        m.drum(x,5.76,z,.69,5.87,.55,JACK,0);
                        m.drum(x,5.87,z,.46,5.91,.46,INSET,0);
                        m.drum(x,5.91,z,.29,5.96,.29,JACK,phase);
                        for(int i=0;i<6;i++){
                            double a=i*Math.PI/3+phase,dx=Math.cos(a)*.35,dz=Math.sin(a)*.35;
                            m.box(x+dx-.048,5.91,z+dz-.048,x+dx+.048,5.97,z+dz+.048,CAP,STEEL);
                        }
                    }
                }
                if(front){
                    // Integral motor cabinets carry the upper drive beam to the base.
                    for(int side:new int[]{-1,1}){
                        double x=side*2;
                        m.box(x-.39,.12,0,x+.39,4.93,.27,FRAME,PANEL);
                        m.box(x-.33,.48,.27,x+.33,1.87,.36,JACK,PANEL);
                        m.box(x-.32,2.01,.27,x+.32,3.98,.32,INSET,STEEL);
                        m.box(x-.22,2.1,.32,x+.22,3.9,.37,JACK,VENT);
                        m.box(x-.35,4.12,.27,x+.35,4.83,.38,CAP,PANEL);
                        m.face(x-.235,4.21,.385,.47,.055,glow);
                        m.box(x-.46,0,0,x+.46,.43,.42,FRAME,STEEL);
                    }
                    m.box(-1.61,4.12,0,1.61,4.78,.21,FRAME,PANEL);
                    for(int j=0;j<4;j++){
                        double x=-1.52+j*.775;
                        m.box(x,4.21,.21,x+.715,4.7,.26,JACK,VENT);
                    }
                    m.box(-1.61,4.02,0,1.61,4.12,.26,band,STEEL);
                }
            }
            case RECOVERY -> {
                // A closed return manifold passes behind the vessel caps. Paired heat exchangers flank it.
                if(roof){
                    for(int side:new int[]{-1,1}){
                        double x=side*2.52;
                        m.box(x-.76,5,-4.65,x+.76,5.13,-.37,FRAME,STEEL);
                        m.box(x-.64,5.13,-4.53,x+.64,5.72,-.49,JACK,VENT);
                        for(int j=0;j<9;j++){
                            double z=-4.49+j*.462;
                            m.box(x-.7,5.16,z,x+.7,5.84,z+.115,CAP,STEEL);
                        }
                        m.box(x-.73,5.13,-.49,x+.73,5.78,-.31,FRAME,PANEL);
                        m.box(x-.54,5.24,-.31,x+.54,5.67,-.26,JACK,VENT);
                        m.box(x-.64,5.13,-.31,x+.64,5.21,-.25,band,STEEL);
                        double pipe=side*1.48;
                        m.box(pipe-.12,5,-3.78,pipe+.12,5.58,-3.54,COPPER,STEEL);
                        m.box(pipe-.18,5,-3.84,pipe+.18,5.15,-3.48,FRAME,STEEL);
                    }
                    m.box(-1.88,5.36,-3.78,1.88,5.6,-3.54,COPPER,STEEL);
                    for(int side:new int[]{-1,1}){
                        double x=side*1.48;
                        m.box(x-.16,5.3,-3.82,x+.16,5.64,-3.5,FRAME,STEEL);
                    }
                }
                if(front){
                    for(int s:new int[]{-1,1}){
                        double x=s*2.99;
                        m.box(x-.48,.16,0,x+.48,4.85,.29,FRAME,PANEL);
                        m.box(x-.34,.38,.29,x+.34,4.66,.35,INSET,STEEL);
                        for(int j=0;j<2;j++){
                            double p=x+(j-.5)*.37;
                            m.box(p-.099,.57,.35,p+.099,4.5,.55,j==0?COPPER:JACK,STEEL);
                        }
                        for(double y:new double[]{.42,1.83,3.91,4.44})
                            m.box(x-.395,y,.29,x+.395,y+.17,.61,JACK,PANEL);
                        m.box(x-.5,0,0,x+.5,.42,.64,FRAME,STEEL);
                    }
                    m.box(-2.51,4.15,0,2.51,4.88,.18,FRAME,STEEL);
                    for(int j=0;j<5;j++){
                        double x=-2.44+j*.982;
                        m.box(x,4.29,.18,x+.94,4.77,.22,CAP,PANEL);
                    }
                    m.face(-2.36,4.196,.185,4.72,.038,glow);
                    m.box(-2.51,2,0,2.51,2.14,.22,FRAME,STEEL);
                    for(int s:new int[]{-1,1}){
                        double x=s*1.52;
                        m.box(x-.87,.19,0,x+.87,.87,.11,FRAME,PANEL);
                        m.box(x-.77,.28,.11,x+.77,.78,.15,JACK,VENT);
                    }
                }
            }
            case PRESS -> {
                // The punch sits one block to the right of center. Leave both skylights clear.
                if(roof){
                    m.box(.55,4,-3.87,1.45,4.21,-.06,FRAME,STEEL);
                    m.box(.59,4.21,-3.68,1.41,4.65,-.27,JACK,PANEL);
                    m.box(.54,4.65,-3.8,1.46,4.83,-.16,FRAME,STEEL);
                    m.box(.63,4.83,-3.63,1.37,4.93,-.33,band,STEEL);
                    m.box(-.38,4,-3.66,.55,4.52,-1.47,FRAME,VENT);
                    m.box(-.34,4.52,-3.69,.54,4.61,-1.44,CAP,PANEL);
                }
                if(front){
                    m.box(-3.43,3.08,0,3.43,3.91,.33,FRAME,STEEL);
                    m.box(-3.48,3.77,.33,3.48,3.95,.49,JACK,STEEL);
                    m.box(-3.43,3.06,.33,3.43,3.2,.52,band,STEEL);
                    m.box(-2.63,3.36,.33,2.63,3.62,.38,INSET,STEEL);
                    for(int s:new int[]{-1,1}){
                        double x=3.08*s;
                        m.box(x-.31,.11,0,x+.31,3.08,.32,FRAME,STEEL);
                        m.box(x-.16,.44,.32,x+.16,2.92,.47,JACK,STEEL);
                        m.box(x-.39,0,0,x+.39,.51,.55,FRAME,PANEL);
                        m.box(x-.34,2.69,.32,x+.34,3.06,.57,CAP,PANEL);
                    }
                    // The high-mounted cycle indicator remains visible past a connected pipe.
                    for(int i=0;i<14;i++){
                        double x=i<10?-2.56+i*.30:1.53+(i-10)*.272;
                        boolean lit=reading.progress()*14>1000*i;
                        m.face(x,3.437,.383,.235,.095,lit?(active?0xffbc53:0xcb7640):0x354854);
                    }
                    m.box(.52,3.2,.38,1.48,3.77,.56,FRAME,PANEL);
                    m.box(.61,3.29,.56,1.39,3.69,.60,JACK,VENT);
                    m.face(.64,3.215,.565,.72,.047,glow);
                    m.box(-2.77,2,0,2.77,2.12,.23,FRAME,STEEL);
                    m.box(-2.77,.13,0,2.77,.72,.14,FRAME,STEEL);
                    for(int i=-2;i<=2;i++)
                        m.box(i-.46,.23,.14,i+.46,.62,.18,JACK,VENT);
                }
            }
        }
    }
    private PlantEquipment(){}
}
