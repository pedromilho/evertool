import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.io.*;
import java.nio.file.*;
import java.util.*;
class TierArt {
 // Native blade and grip rectangles, exclusive upper bounds.
 static final int[][] samples={
  {0,27,26,62, 0,2,20,7},
  {36,0,64,14, 0,0,8,30},
  {18,18,24,64, 17,6,23,12},
  {6,0,51,14, 21,14,49,19},
  {7,0,30,45, 0,5,6,40},
  {16,0,22,44, 0,31,6,51}};
 static int[] grip,frame;
 static int tier,gold,shine;
 static final int[][] supports={{25,50,36,61},{7,53,18,64}};
 static int[] palette(BufferedImage ref,int i,int start){
  int[] box=start==8?supports[i==2?0:1]:samples[i];start%=8;var colors=new ArrayList<Integer>();
  for(int y=box[start+1];y<box[start+3];y++)for(int x=box[start];x<box[start+2];x++){
   int c=ref.getRGB(x,y);
   if((c>>>24)==255)colors.add(c&0xffffff);
  }
  colors.sort(Comparator.comparingInt(c->3*(c>>16)+6*((c>>8)&255)+(c&255)));
  double[] cuts=start==0?new double[]{.025,.17,.40,.64,.84,.974}:new double[]{.01,.18,.35,.54,.72,.88};
  return Arrays.stream(cuts).mapToInt(q->colors.get((int)(colors.size()*q))).toArray();
 }
 static final int BLUE=0x239dff;
 static int mix(int a,int b,double t){
  t=Math.clamp(t,0,1);int c=0;
  for(int i=0;i<24;i+=8)c|=(int)(((a>>i)&255)*(1-t)+((b>>i)&255)*t)<<i;
  return c;
 }
 static int pixel(int[] p,int j,int x,int y,int w,int h){
  double u=(x+.5)/w,v=(y+.5)/h;
  boolean rim=x==0||x==w-1;
  if(j==0){
   int seam=(y+x/2)%6;
   return grip[rim?1:seam==0?2:x==2&&seam==1?5:x<4?4:3];
  }
  if(j==9||j==10){
   double r=Math.hypot(x-4,y-4);
   return x+y<6&&x+y>3&&Math.abs(x-y)<2?0xffffff:r<3?mix(BLUE,0xffffff,.72-r*.17):mix(BLUE,0x082d93,(r-3)*.32);
  }
  if(j==1){
   if(tier==5 && y==1)return x<3?shine:gold;
   return frame[y==0?4:y==h-1?1:x==2?5:2];
  }
  if(j<9){
   if(x==w/2 && h>=8 && (y==2||y==h-3))return BLUE;
   if(x==1 && h>6 && y>0 && y<h-1)return frame[y==h/3?5:3];
   return frame[x==0?4:x==w-1?1:y==h-1?1:2];
  }
  // Longitudinal polish with a single texel cutting edge, no random speckle.
  double t=u+.26*v;
  int base=t<.35?2:t<.72?3:t<.93?4:3;
  if(y==0)return p[t>.64&&t<.95?5:4];
  if(y==h-1&&h>=4)return p[2];
  if(x==0&&w>4)return p[1];
  return p[base];
 }
 record Face(String form,double[] a){}
 static BufferedImage render(String f,ArrayList<Face> faces,BufferedImage tex,double angle,int size){
  BufferedImage img=new BufferedImage(size,size,2);
  Graphics2D g=img.createGraphics();
  Rectangle2D bounds=null;
  var maps=new ArrayList<AffineTransform>();
  var patches=new ArrayList<BufferedImage>();
  for(var face:faces)if(face.form.equals(f)){
   var a=face.a;int w=(int)a[3],h=(int)a[4];
   var m=AffineTransform.getRotateInstance(Math.toRadians(angle));
   m.concatenate(new AffineTransform(a[8]/w,a[9]/w,a[10]/h,a[11]/h,a[6]-(a[8]+a[10])/2,a[7]-(a[9]+a[11])/2));
   var rect=m.createTransformedShape(new Rectangle(w,h)).getBounds2D();
   bounds=bounds==null?rect:bounds.createUnion(rect);
   maps.add(m);patches.add(tex.getSubimage((int)a[1],(int)a[2],w,h));
  }
  double scale=size*.93/Math.max(bounds.getWidth(),bounds.getHeight());
  g.translate(size/2,size/2);g.scale(scale,scale);g.translate(-bounds.getCenterX(),-bounds.getCenterY());
  for(int i=0;i<maps.size();i++)g.drawImage(patches.get(i),maps.get(i),null);
  g.dispose();return img;
 }
 public static void main(String[] args)throws Exception{

  var faces=new ArrayList<Face>();
  for(String l:Files.readAllLines(Path.of("faces.txt"))){
   var s=l.split(" ",2);faces.add(new Face(s[0],Arrays.stream(s[1].split(" ")).mapToDouble(Double::parseDouble).toArray()));
  }
  faces.sort(Comparator.comparingDouble(e->e.a[5]));
  var labels=Files.readAllLines(Path.of("tiers.txt"));
  var board=new BufferedImage(1320,962,1);
  var g=board.createGraphics();g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
  g.setColor(new Color(0x101723));g.fillRect(0,0,1320,962);
  File icons=new File("pack/Common/Icons/ItemsGenerated");icons.mkdirs();
  for(int i=0;i<6;i++){
   var s=labels.get(i).split(" ");
   var ref=ImageIO.read(new File("ref"+s[0]+".png"));
   tier=i;if(i==5){gold=ref.getRGB(16,49);shine=ref.getRGB(11,47);}var p=palette(ref,i,0);frame=(i==2||i==5)?palette(ref,i,8):p;grip=palette(ref,i,4);
   var tex=new BufferedImage(64,64,2);
   for(String l:Files.readAllLines(Path.of("layout.txt"))){
    var a=Arrays.stream(l.split(" ")).mapToInt(Integer::parseInt).toArray();
    int w=a[3],h=a[4];
    for(int x=0;x<w;x++)for(int y=0;y<h;y++)
     tex.setRGB(a[1]+x,a[2]+y,0xff000000|pixel(p,a[0],Math.clamp(x,0,w-1),Math.clamp(y,0,h-1),w,h));
   }
   ImageIO.write(tex,"png",new File("pack/Common/Items/Evertool/"+s[0]+".png"));
   int left=i*220;
   g.setColor(new Color(0x1b2738));g.fillRoundRect(left+5,8,210,946,18,18);
   g.setColor(new Color(p[5]));g.setFont(new Font("Segoe UI",1,21));g.drawString("T"+(i+1)+"   "+s[0],left+21,44);
   g.setColor(new Color(0xbac8da));g.setFont(new Font("Segoe UI",0,16));g.drawString(s[1],left+22,70);
   g.setFont(new Font("Segoe UI",1,13));
   g.drawString("NATIVE     /     EVERTOOL",left+23,811);
   for(int part=0;part<2;part++){
    int[] box=samples[i]; int k=part*4, top=827+part*58;
    int w=box[k+2]-box[k],h=box[k+3]-box[k+1];
    int unit=Math.min(80/w,48/h);
    g.drawImage(ref.getSubimage(box[k],box[k+1],w,h),left+55-w*unit/2,top+24-h*unit/2,w*unit,h*unit,null);
    int[] swatch=part==0?p:grip;
    for(int a=0;a<6;a++){
     g.setColor(new Color(swatch[a]));g.fillRect(left+110+15*a,top+11,15,26);
    }
   }
   int row=0;
   for(String f:new String[]{"Pickaxe","Hatchet","Sword"}){
    g.drawImage(render(f,faces,tex,0,202),left+9,95+row*232,null);
    var icon=render(f,faces,tex,f.equals("Sword")?42:30,64);
    ImageIO.write(icon,"png",new File(icons,"Evertool_"+f+(i==0?"":"_T"+(i+1))+".png"));row++;
   }
  }
  g.dispose();ImageIO.write(board,"png",new File("tiers-preview.png"));
 }
}
