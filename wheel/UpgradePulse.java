import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import javax.imageio.ImageIO;
class UpgradePulse {
 static final int COUNT=32, COLS=4;
 static final Path DIR=Path.of("pack/Common/UI/Custom/Pages");
 static void sheet()throws Exception{
  int w=26,h=26;
  var image=new BufferedImage(w*COLS,h*(COUNT/COLS),BufferedImage.TYPE_INT_ARGB);
  for(int frame=0;frame<COUNT;frame++){
   int ox=frame%COLS*w,oy=frame/COLS*h;
   double t=.5-.5*Math.cos(2*Math.PI*frame/COUNT);
   {
    var g=image.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
    g.translate(ox+13,oy+13);
    g.scale(.76+.24*t,.76+.24*t);
    g.setColor(new Color(0x071b31));g.fillOval(-12,-12,24,24);
    g.setColor(new Color(0x55caff));g.setStroke(new BasicStroke(1.5f));g.drawOval(-11,-11,22,22);
    g.setColor(Color.WHITE);
    var glyph=new Font("Segoe UI",Font.BOLD,18).createGlyphVector(g.getFontRenderContext(),"!").getOutline();
    var b=glyph.getBounds2D();g.translate(-b.getCenterX(),-b.getCenterY());g.fill(glyph);g.dispose();
   }
  }
  ImageIO.write(image,"png",DIR.resolve("AvailableMark.png").toFile());
 }
 static void halo(int level)throws Exception{
  double t=.5-.5*Math.cos(Math.PI*level/10);
  var image=new BufferedImage(208,120,BufferedImage.TYPE_INT_ARGB);
  int edge=new Color((int)(30+105*t),(int)(123+108*t),255).getRGB();
  for(int y=0;y<120;y++)for(int x=0;x<208;x++){
   double dx=Math.abs(x-103.5)-92,dy=Math.abs(y-59.5)-48;
   if(Math.max(dx,dy)<-2)continue;
   double d=Math.hypot(Math.max(dx,0),Math.max(dy,0));
   if(d>=12)continue;
   int a=(int)Math.round((35+218*t)*Math.pow(1-d/12,1.65));
   image.setRGB(x,y,d==0?edge:(a<<24)|0x199fff);
  }
  ImageIO.write(image,"png",DIR.resolve("SkillHalo"+(level==0?"":level)+".png").toFile());
 }
 public static void main(String[] args)throws Exception{
  var font=new Font("Segoe UI",Font.BOLD,15);
  var ctx=new java.awt.font.FontRenderContext(null,true,true);
  for(String name:new String[]{"Minimum Blocks -1","Minimum Logs -1","Crit Chance +2%","Crit Damage +5%","Auto-Replant"})
   if(font.getStringBounds(name,ctx).getWidth()>176)throw new AssertionError(name);
  sheet();for(int i=0;i<=10;i++)halo(i);
 }
}
