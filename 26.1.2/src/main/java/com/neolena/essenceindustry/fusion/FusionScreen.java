package com.neolena.essenceindustry.fusion;

import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.network.chat.Component;

/** Server-synchronized fusion console. Resource changes are exclusively server commands. */
public final class FusionScreen extends AbstractContainerScreen<FusionMenu> {
 private static final int W=420,H=298,BG=0xff101b24,PANEL=0xff1b2b36,INSET=0xff0c151c,LINE=0xff385564,
  TEXT=0xffe0edf2,MUTED=0xff94adbb,CYAN=0xff7bdaee,AMBER=0xffffc780,GREEN=0xff9bd6af;
 private float uiScale=1;
 private int x,y,tab,ticks;
 private Button start,stop,minus,plus;
 private final Button[] tabs=new Button[3];
 public FusionScreen(FusionMenu menu,Inventory inventory,Component title){super(menu,inventory,title,W,H);}
 private void send(int id){if(minecraft.gameMode!=null)minecraft.gameMode.handleInventoryButtonClick(menu.containerId,id);}
 private boolean shift(){return com.mojang.blaze3d.platform.InputConstants.isKeyDown(minecraft.getWindow(),org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_SHIFT)||com.mojang.blaze3d.platform.InputConstants.isKeyDown(minecraft.getWindow(),org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_SHIFT);}
 @Override public boolean isPauseScreen(){return false;}
 @Override protected void init(){
  super.init();
  uiScale=Math.min(1,Math.min((width-4f)/W,(height-4f)/H));
  x=(int)((width/uiScale-W)/2);y=(int)((height/uiScale-H)/2);leftPos=x;topPos=y;
  String[] names={"Overview","Fuel chain","Connections"};
  for(int i=0;i<3;i++){int index=i;tabs[i]=addRenderableWidget(Button.builder(Component.literal(names[i]),b->{tab=index;refresh();}).bounds(x+12+i*132,y+32,128,18).build());}
  start=button("Start",12,247,66,()->send(0),null);
  stop=button("Stop",82,247,62,()->send(1),"Stop reactions. Stored fluids remain available.");
  minus=button("-",204,247,22,()->send(shift()?4:2),"Reduce intensity by 1%; hold Shift for 10%.");
  plus=button("+",386,247,22,()->send(shift()?5:3),"Increase intensity by 1%; hold Shift for 10%.");
  button("Build",316,8,44,()->send(10),"Open the authored structure plan.");
  button("Guide",364,8,44,()->{if(minecraft.player!=null)guideme.GuidesCommon.openGuide(minecraft.player,com.neolena.essenceindustry.guide.FieldGuideClient.ID,guideme.PageAnchor.page(com.neolena.essenceindustry.EssenceIndustry.id("fusion.md")));},"Read the fusion startup and fuel guide.");
  if(uiScale<1)for(var child:children())if(child instanceof Button button)button.setTooltip(null);
  refresh();
 }
 private Button button(String label,int xx,int yy,int w,Runnable action,String help){
  var builder=Button.builder(Component.literal(label),b->{action.run();refresh();}).bounds(x+xx,y+yy,w,18);
  if(help!=null)builder.tooltip(Tooltip.create(Component.literal(help)));
  return addRenderableWidget(builder.build());
 }
 @Override protected void containerTick(){super.containerTick();ticks++;refresh();}
 private void refresh(){if(start==null)return;boolean main=tab==0;
  start.visible=stop.visible=minus.visible=plus.visible=main;
  boolean active=menu.phase()==1||menu.phase()==2;
  start.active=!active&&menu.canStart();stop.active=menu.requested();minus.active=menu.target()>1;plus.active=menu.target()<100;
  for(int i=0;i<tabs.length;i++)tabs[i].active=i!=tab;
 }
 @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float dt){
  // Screen extracts backgrounds separately, before this contents pass.
  g.pose().pushMatrix();g.pose().scale(uiScale,uiScale);
  super.extractContents(g,(int)(mx/uiScale),(int)(my/uiScale),dt);g.pose().popMatrix();
  // Keep JEI and other screen overlays in ordinary screen coordinates.
  net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.client.event.ScreenEvent.Render.Foreground(this,g,mx,my,dt));
  extractCarriedItem(g,mx,my);extractSnapbackItem(g);extractTooltip(g,mx,my);
 }
 @Override public void extractBackground(GuiGraphicsExtractor g,int mx,int my,float dt){
  g.fill(0,0,width,height,0xb8101820);
  g.pose().pushMatrix();g.pose().scale(uiScale,uiScale);
  g.fill(x,y,x+W,y+H,BG);g.outline(x,y,W,H,LINE);
  text(g,menu.stellarator()?"STELLARATOR":"TOKAMAK",12,12,TEXT);
  int logicalX=(int)(mx/uiScale),logicalY=(int)(my/uiScale);
  if(tab==0)overview(g,logicalX,logicalY);else if(tab==1)chain(g,logicalX,logicalY);else connections(g,logicalX,logicalY);
  text(g,"Steam supplies turbines | Support FE powers confinement",12,282,MUTED);
  g.pose().popMatrix();
 }
 @Override public int getLeftPos(){return Math.round(x*uiScale);}
 @Override public int getTopPos(){return Math.round(y*uiScale);}
 @Override public int getImageWidth(){return Math.round(W*uiScale);}
 @Override public int getImageHeight(){return Math.round(H*uiScale);}
 @Override protected void extractLabels(GuiGraphicsExtractor g,int mx,int my){}
 private void overview(GuiGraphicsExtractor g,int mx,int my){
  panel(g,12,59,396,31);
  int phase=menu.phase();long steamRate=menu.steamRateUnits();
  String reason=menu.issue().getString();
  String state=phase==5?"Suspended":!menu.formed()?"Structure incomplete":switch(phase){
   case 1->"Ignition sequence";
   case 2->"Fusion active";
   case 3->"Reactions paused";
   case 4->"Cooling down";
   default->"Standby";
  };
  text(g,state,20,65,phase==2?GREEN:AMBER);
  if(phase==2)reason=steamRate>0?"Boiling water for the steam loop":"Plasma active. Boiler has no measured output yet.";
  else if(phase==1)reason="Magnetic confinement warming up";
  else if(phase==0&&menu.canStart())reason="Ready to ignite";
  label(g,reason,20,77,380,MUTED);
  panel(g,12,98,122,135);panel(g,142,98,136,135);panel(g,286,98,122,135);
  text(g,"SUPPLY",20,105,MUTED);text(g,"PLASMA",150,105,MUTED);text(g,"OUTPUT",294,105,MUTED);
  gauge(g,"Deuterium",menu.deuterium(),menu.fuelCapacity(),20,121,106,CYAN,"fuel");
  gauge(g,"Tritium",menu.tritium(),menu.fuelCapacity(),20,148,106,0xffc4a1ff,"fuel");
  gauge(g,"Water",menu.water(),menu.waterCapacity(),20,175,106,0xff6fa9ee,"mB");
  gauge(g,"Support reserve",menu.energy(),menu.energyCapacity(),20,202,106,AMBER,"FE");
  gauge(g,"Steam",menu.steam(),menu.steamCapacity(),294,121,106,CYAN,"mB");
  gauge(g,"Helium exhaust",menu.helium(),menu.heliumCapacity(),294,157,106,0xffc1d8e2,"fuel");
  text(g,"STEAM RATE",294,197,MUTED);
  String rate=steamRate>0&&steamRate<10_000?String.format(Locale.ROOT,"%.2f",steamRate/1000d):number(steamRate/1000);
  label(g,rate+" mB/t",294,211,106,steamRate>0?CYAN:TEXT);
  ring(g,210,157,phase==2||phase==1);
  String plasma=phase==1?String.format(Locale.ROOT,"%.1f s",Math.ceil(menu.warmup()/2d)/10d)
          :phase==2?"Active":phase==3?"Paused":"Offline";
  text(g,plasma,210-font.width(plasma)/2,153,TEXT);
  text(g,"STORED HEAT",150,191,MUTED);
  label(g,number(menu.storedHeat())+" / "+number(menu.heatCapacity())+" HU",150,205,120,CYAN);
  text(g,"Target intensity",240,252,TEXT);right(g,menu.target()+"%",379,252,CYAN);
  text(g,"Support power is an INPUT. No direct FE output.",12,269,MUTED);
  hover(g,mx,my,142,187,136,46,"Thermal output: "+number(menu.heatPerCycle())+" HU per reaction.\nBoiler capacity: "+number(menu.boilerCapacity())+" mB/t.\nSteam cost: "+number(menu.heatPerSteamMb())+" HU/mB.\nIgnition: "+number(menu.ignitionCost())+" FE; support: "+number(menu.supportPerCycle())+" FE per reaction.\nUnconverted heat remains stored.");
  hover(g,mx,my,12,59,396,31,state+"\n"+reason);
  hover(g,mx,my,12,247,66,18,start.active?"Ignition needs "+exact(menu.ignitionCost()+menu.supportPerCycle())+" FE in reserve."
          :menu.requested()?"Start already requested. Stop cancels it."
          :reason.isBlank()?"Check supplies and output space.":reason);
  hover(g,mx,my,286,98,122,135,"Average boiler output over the last 20 game ticks. Route steam to a turbine.\n"+
          "Steam: "+exact(menu.steam())+" / "+exact(menu.steamCapacity())+" mB.\n"+
          "Helium: "+String.format(Locale.ROOT,"%,.3f / %,.3f mB",menu.helium()/1000d,menu.heliumCapacity()/1000d)+".\n"+
          "Cooling can continue after stopping. Clear blocked outputs to resume reactions.");
 }
 private void chain(GuiGraphicsExtractor g,int mx,int my){
  text(g,"FOLLOW THE MATERIAL",12,64,CYAN);text(g,"Separate fuel preparation from thermal generation",12,78,MUTED);
  node(g,12,100,104,44,"Water","Fluid input",0xff6fa9ee);
  arrow(g,121,122);node(g,140,100,132,44,"Isotope separation","Powered process",CYAN);
  arrow(g,277,122);node(g,296,100,112,44,"Deuterium","Fuel injector",CYAN);
  node(g,12,158,104,44,"Lithium feed","Solid input",0xffc4a1ff);
  arrow(g,121,180);node(g,140,158,132,44,"Lithium activation","Fission OR powered",0xffc4a1ff);
  arrow(g,277,180);node(g,296,158,112,44,"Tritium","Fuel injector",0xffc4a1ff);
  panel(g,12,217,396,49);text(g,"D + T",22,227,CYAN);arrow(g,68,231);text(g,menu.stellarator()?"STELLARATOR":"TOKAMAK",menu.stellarator()?81:88,227,TEXT);
  arrow(g,150,231);text(g,"Steam",170,227,CYAN);arrow(g,208,231);text(g,"TURBINE",228,227,TEXT);arrow(g,287,231);text(g,"FE",307,227,GREEN);
  text(g,"Water + support FE in",22,250,MUTED);text(g,"Helium exhaust out",228,250,MUTED);
  hover(g,mx,my,140,158,132,44,"Two tritium routes: fission-reactor irradiation or a powered neutron activator.\nBoth consume lithium feed; choose the route that fits your infrastructure.");
  hover(g,mx,my,140,100,132,44,"Isotope separator: water and power in, deuterium out.\nCheck JEI for batch quantities and energy costs.");
 }
 private void connections(GuiGraphicsExtractor g,int mx,int my){
  text(g,"PIPE AND CABLE CONNECTIONS",12,64,CYAN);text(g,"Dedicated roles keep fuel, cooling and power distinct",12,78,MUTED);
  String[][] rows={{"Ignition assembly","IN","FE","Startup + confinement"},{"Fuel injector","IN","D + T","Independent fuel tanks"},{"Thermal connection","IN","Water","Steam-loop feed"},{"Thermal connection","OUT","Steam","Connect to turbine"},{"Thermal connection","OUT","Helium","Keep output available"}};
  for(int i=0;i<rows.length;i++){int yy=99+i*29;panel(g,12,yy,396,25);text(g,rows[i][0],20,yy+8,TEXT);text(g,rows[i][1],154,yy+8,i<3?CYAN:AMBER);text(g,rows[i][2],185,yy+8,TEXT);label(g,rows[i][3],248,yy+8,152,MUTED);}
  text(g,menu.stellarator()?"Facing the console, from left to right":"Ports are on the straight service sections.",12,251,TEXT);text(g,menu.stellarator()?"Power, fuel, two thermal connections.":"Check the port label before connecting a pipe.",12,265,MUTED);
  hover(g,mx,my,12,99,396,25,"Supply FE for ignition and confinement.\nConnect the steam output to a turbine to generate electricity.");
 }
 private void ring(GuiGraphicsExtractor g,int cx,int cy,boolean active){
  if(menu.stellarator()){
   for(int i=0;i<100;i++){
    double a=i*Math.PI/50,r=1+.095*Math.cos(5*a);
    int xx=x+cx+(int)Math.round(Math.cos(a)*39*r),yy=y+cy+(int)Math.round(Math.sin(a)*23*r);
    g.fill(xx-2,yy-2,xx+2,yy+2,LINE);
    if(active)g.fill(xx-1,yy-1,xx+1,yy+1,Math.floorMod(i-ticks,20)<5?0xfff7f1ff:0xffae8aff);
    if(i%5==0)g.fill(xx-1,yy-3,xx+1,yy+3,0xffd69770);
   }
   return;
  }
  for(int i=0;i<48;i++){double a=i*Math.PI*2/48;int xx=cx+(int)Math.round(Math.cos(a)*42),yy=cy+(int)Math.round(Math.sin(a)*24);g.fill(x+xx-2,y+yy-2,x+xx+3,y+yy+3,LINE);}
  for(int i=0;i<48;i++){double a=i*Math.PI*2/48;int xx=cx+(int)Math.round(Math.cos(a)*34),yy=cy+(int)Math.round(Math.sin(a)*18);int color=active?((i+ticks/2)%12<3?0xffe5fbff:CYAN):0xff426474;g.fill(x+xx-1,y+yy-1,x+xx+2,y+yy+2,color);}
  for(int i=0;i<8;i++){double a=i*Math.PI/4;int xx=cx+(int)Math.round(Math.cos(a)*43),yy=cy+(int)Math.round(Math.sin(a)*25);g.fill(x+xx-3,y+yy-4,x+xx+4,y+yy+5,0xffb28f73);}
 }
 private void node(GuiGraphicsExtractor g,int xx,int yy,int w,int h,String name,String detail,int color){panel(g,xx,yy,w,h);g.fill(x+xx,y+yy,x+xx+3,y+yy+h,color);label(g,name,xx+9,yy+9,w-16,TEXT);label(g,detail,xx+9,yy+26,w-16,MUTED);}
 private void arrow(GuiGraphicsExtractor g,int xx,int yy){g.fill(x+xx,y+yy,x+xx+11,y+yy+1,LINE);g.fill(x+xx+8,y+yy-2,x+xx+9,y+yy+3,CYAN);g.fill(x+xx+9,y+yy-1,x+xx+10,y+yy+2,CYAN);g.fill(x+xx+10,y+yy,x+xx+12,y+yy+1,CYAN);}
 private void gauge(GuiGraphicsExtractor g,String name,long amount,long cap,int xx,int yy,int w,int color,String unit){label(g,name,xx,yy,w,MUTED);right(g,unit.equals("fuel")?String.format(Locale.ROOT,"%.3f mB",amount/1000d):number(amount)+" "+unit,xx+w,yy+10,TEXT);g.fill(x+xx,y+yy+21,x+xx+w,y+yy+24,INSET);int fill=(int)(w*Math.clamp(amount/(double)Math.max(1,cap),0,1));g.fill(x+xx,y+yy+21,x+xx+fill,y+yy+24,color);}
 private void panel(GuiGraphicsExtractor g,int xx,int yy,int w,int h){g.fill(x+xx,y+yy,x+xx+w,y+yy+h,PANEL);g.outline(x+xx,y+yy,w,h,LINE);}
 private void text(GuiGraphicsExtractor g,String s,int xx,int yy,int color){g.text(font,s,x+xx,y+yy,color,false);}
 private void right(GuiGraphicsExtractor g,String s,int end,int yy,int color){text(g,s,end-font.width(s),yy,color);}
 private void label(GuiGraphicsExtractor g,String s,int xx,int yy,int w,int color){String out=font.width(s)<=w?s:font.plainSubstrByWidth(s,Math.max(0,w-font.width("...")))+"...";text(g,out,xx,yy,color);}
 private void hover(GuiGraphicsExtractor g,int mx,int my,int xx,int yy,int w,int h,String message){if(mx>=x+xx&&mx<x+xx+w&&my>=y+yy&&my<y+yy+h)g.setTooltipForNextFrame(font,font.split(Component.literal(message),Math.min(240,width-16)),(int)(mx*uiScale),(int)(my*uiScale));}
 // Widgets retain logical layout coordinates; every pointer event follows the same transform as rendering.
 private net.minecraft.client.input.MouseButtonEvent logical(net.minecraft.client.input.MouseButtonEvent e){return new net.minecraft.client.input.MouseButtonEvent(e.x()/uiScale,e.y()/uiScale,e.buttonInfo());}
 @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent e,boolean twice){return super.mouseClicked(logical(e),twice);}
 @Override public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent e){return super.mouseReleased(logical(e));}
 @Override public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent e,double dx,double dy){return super.mouseDragged(logical(e),dx/uiScale,dy/uiScale);}
 @Override public void mouseMoved(double mx,double my){super.mouseMoved(mx/uiScale,my/uiScale);}
 @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){return super.mouseScrolled(mx/uiScale,my/uiScale,dx,dy);}
 private static String number(long n){if(n>=1_000_000)return String.format(Locale.ROOT,"%.1fM",n/1_000_000d);if(n>=1000)return String.format(Locale.ROOT,"%.1fk",n/1000d);return Long.toString(n);}
 private static String exact(long n){return String.format(Locale.ROOT,"%,d",n);}
}
