import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import javax.imageio.ImageIO;
import static java.lang.Math.*;

class Radial {
    static final int N=1024;
    static final Path dir=Path.of("pack/Common/UI/Custom/Pages");
    static final String[] names={"Hatchet","Sword","Cancel","Pickaxe","Upgrades"};
    static BufferedImage layer(){return new BufferedImage(N,N,BufferedImage.TYPE_INT_ARGB);}
    static Graphics2D drawing(BufferedImage img){
        var g=img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.translate(512,512);g.scale(2,2);return g;
    }
    static double fade(double a,double b,double d){double t=max(0,min(1,(d-a)/(b-a)));return t*t*(3-2*t);}
    static int rgba(int rgb,double alpha){return ((int)round(255*max(0,min(1,alpha)))<<24)|rgb;}
    static void stroke(Graphics2D g,double size,int rgb,double alpha){
        g.setColor(new Color(rgba(rgb,alpha),true));
        g.setStroke(new BasicStroke((float)size,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
    }
    static void circle(Graphics2D g,int r){g.drawOval(-r,-r,2*r,2*r);}
    static BufferedImage base(){
        var img=layer();
        for(int y=0;y<N;y++)for(int x=0;x<N;x++){
            double r=hypot((x+.5)/2-256,(y+.5)/2-256);
            double a=(.53+.31*fade(74,84,r)-.13*fade(111,184,r))*(1-fade(163,250,r));
            img.setRGB(x,y,rgba(r<79?0x0d1720:0x0a1726,a));
        }
        var g=drawing(img);
        stroke(g,3,0x060b12,.75);circle(g,79);
        stroke(g,1.3,0xb3c5d1,.8);circle(g,79);
        stroke(g,.8,0x8098aa,.62);circle(g,84);
        stroke(g,.9,0xa6bbc7,.38);circle(g,204);
        for(int i=0;i<4;i++){
            g.rotate(PI/4);
            g.setPaint(new GradientPaint(0,-82,new Color(187,208,218,174),0,-225,new Color(144,171,185,0)));
            g.setStroke(new BasicStroke(1.2f));g.drawLine(0,-85,0,-225);
            g.rotate(PI/4);
        }
        g.dispose();return img;
    }
    static BufferedImage highlight(int index,boolean active){
        var img=layer();double a=index*PI/2;
        for(int y=0;y<N;y++)for(int x=0;x<N;x++){
            double u=(x+.5)/2-256,v=(y+.5)/2-256,r=hypot(u,v);
            double front=u*sin(a)-v*cos(a),side=abs(u*cos(a)+v*sin(a));
            double edge=index==4?77-r:min(min((front-side)*.7071-1,r-85),205-r);
            double inner=fade(-.5,.5,edge);
            double fill=active?.11:.38;
            double light=exp(-abs(edge)/4.3)*.47+exp(-edge*edge/1.5)*.63;
            if(edge < -32)continue;
            int rgb=light>.4?0xffdf84:light>.13?0xffb637:0xd38a26;
            img.setRGB(x,y,rgba(rgb,inner*fill*(.82+.18*cos(r*.062)) + light*(active?.44:1)));
        }
        var g=drawing(img);g.rotate(a);
        if(active){
            stroke(g,3.5,0xffce66,1);g.drawArc(-86,-86,172,172,54,72);
            g.fillPolygon(new int[]{-6,0,6,0},new int[]{-191,-198,-191,-184},4);
        }
        g.dispose();return img;
    }
    static void poly(Graphics2D g,int color,int... xy){
        Polygon p=new Polygon();
        for(int i=0;i<xy.length;i+=2)p.addPoint(xy[i],xy[i+1]);
        g.setColor(new Color(color));g.fill(p);
    }
    static final Area[] silhouettes=new Area[4];
    static void loadProjections() throws Exception {
        for(int id:new int[]{0,1,3}){
            Area shape=new Area();
            for(String line:Files.readAllLines(Path.of("projections",names[id]+".txt"))){
                var xy=line.split(" ");
                Path2D.Double poly=new Path2D.Double();
                poly.moveTo(Double.parseDouble(xy[0]),Double.parseDouble(xy[1]));
                for(int i=2;i<xy.length;i+=2)poly.lineTo(Double.parseDouble(xy[i]),Double.parseDouble(xy[i+1]));
                poly.closePath();
                shape.add(new Area(poly));
            }
            silhouettes[id]=shape;
        }
    }
    static void icon(Graphics2D g,int id){
        Area shape=silhouettes[id];
        Rectangle2D bounds=shape.getBounds2D();
        double scale=min(85/bounds.getWidth(),68/bounds.getHeight());
        g.scale(scale,scale);
        g.translate(-bounds.getCenterX(),-bounds.getCenterY());
        g.setColor(new Color(0xf4f7fa));
        g.fill(shape);
    }
    static void label(Graphics2D g,String s,int y){
        g.setFont(new Font("Segoe UI",Font.BOLD,17));
        int x=-g.getFontMetrics().stringWidth(s)/2;
        g.setColor(new Color(0,0,0,210));g.drawString(s,x,y+1);
        g.setColor(new Color(0xf4f7fa));g.drawString(s,x,y);
    }
    static BufferedImage front(){
        var img=layer();var g=drawing(img);
        for(int i:new int[]{0,1,3}){
            var k=(Graphics2D)g.create();k.translate(146*sin(i*PI/2),-134*cos(i*PI/2));
            var h=(Graphics2D)k.create();h.translate(0,-16);icon(h,i);h.dispose();
            label(k,names[i],38);k.dispose();
        }
        stroke(g,4,0xffffff,1);g.drawLine(-12,133,12,157);g.drawLine(12,133,-12,157);
        stroke(g,2,0xf1d9a0,1);g.drawLine(0,-27,0,-15);g.drawLine(-17,-15,17,-15);
        for(int x:new int[]{-17,17})g.drawLine(x,-15,x,-5);
        for(int x:new int[]{-17,0,17}){
            int y=x==0?-30:-3;
            poly(g,0xffda8b,x-6,y,x,y-6,x+6,y,x,y+6);
        }
        label(g,"Upgrades",27);g.dispose();return img;
    }
    static void save(String file,BufferedImage img)throws Exception{ImageIO.write(img,"png",dir.resolve(file+".png").toFile());}
    public static void main(String[] args)throws Exception{
        loadProjections();var bg=base();var fg=front();save("WheelBase",bg);save("WheelIcons",fg);
        for(int i=0;i<5;i++){
            if(i!=2 && i!=4){
                var tab=new BufferedImage(96,96,BufferedImage.TYPE_INT_ARGB);
                var pen=tab.createGraphics();
                pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                pen.translate(48,48);icon(pen,i);pen.dispose();save("Mode"+names[i],tab);
            }
            save(names[i]+"Hover",highlight(i,false));
            if(i!=2 && i!=4)save(names[i]+"Active",highlight(i,true));
        }
        var preview=new BufferedImage(1100,560,BufferedImage.TYPE_INT_RGB);
        var g=preview.createGraphics();g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setPaint(new GradientPaint(0,0,new Color(0x7e99aa),30,500,new Color(0x385241)));g.fillRect(0,0,1100,560);
        for(int x:new int[]{19,569}){
            for(String n:new String[]{"WheelBase","PickaxeActive",x==19?"":"SwordHover","WheelIcons"})
                if(!n.isEmpty())g.drawImage(ImageIO.read(dir.resolve(n+".png").toFile()),x,24,512,512,null);
        }
        g.dispose();ImageIO.write(preview,"png",Path.of("wheel-preview.png").toFile());
    }
}
