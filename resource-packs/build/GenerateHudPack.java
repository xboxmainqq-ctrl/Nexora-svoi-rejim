import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.zip.*;
import javax.imageio.ImageIO;

public class GenerateHudPack {
  static final int CELL=32;
  public static void main(String[] args) throws Exception {
    BufferedImage atlas=new BufferedImage(512,512,BufferedImage.TYPE_INT_ARGB);
    Graphics2D root=atlas.createGraphics();
    root.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
    for(int i=0;i<9;i++) draw(root,i);
    root.dispose();
    BufferedImage icon=new BufferedImage(256,256,BufferedImage.TYPE_INT_ARGB);
    Graphics2D g=icon.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
    g.setPaint(new GradientPaint(0,0,new Color(7,19,34),256,256,new Color(24,30,51)));
    g.fillRect(0,0,256,256);
    g.setColor(new Color(24,183,219)); g.setStroke(new BasicStroke(3)); g.drawRoundRect(7,7,242,242,24,24);
    g.setColor(new Color(216,155,58)); g.setStroke(new BasicStroke(2)); g.drawRoundRect(14,14,228,228,20,20);
    Polygon crystal=new Polygon(new int[]{128,170,150,106,86},new int[]{25,89,149,149,89},5);
    g.setColor(new Color(20,160,204)); g.fillPolygon(crystal);
    g.setColor(new Color(174,247,255)); g.drawPolygon(crystal);
    g.setColor(new Color(100,224,243)); g.fillPolygon(new Polygon(new int[]{128,128,86},new int[]{25,149,89},3));
    g.setColor(new Color(246,198,107)); g.setStroke(new BasicStroke(3)); g.drawArc(65,48,126,126,205,130);
    g.setFont(new Font(Font.SANS_SERIF,Font.BOLD,35)); g.setColor(new Color(0,0,0,150)); g.drawString("NEXORA",42,204);
    g.setPaint(new GradientPaint(42,168,Color.WHITE,215,205,new Color(86,222,255))); g.drawString("NEXORA",39,200);
    g.dispose();

    String manifest="""
    {"format_version":2,"header":{"name":"NEXORA HUD Icons","description":"Цветные значки и эмблема NEXORA для скорборда","uuid":"f1a15a3a-5645-4f8c-81c4-685fd767a47b","version":[1,1,0],"min_engine_version":[1,20,0]},"modules":[{"type":"resources","uuid":"5db14b88-aa9d-4be6-a476-b92c5e349f44","version":[1,1,0]}]}
    """;
    String readme="NEXORA HUD Icons v1.1.0\nU+E200 player, E201 rank, E202 coins, E203 NexCoins, E204 kills, E205 deaths, E206 combat, E207 online, E208 NEXORA emblem.\nActivate this resource pack in Minecraft Bedrock.\n";
    Path out=Path.of("resource-packs/NEXORA_HUD_Icons.mcpack");
    Files.createDirectories(out.getParent());
    try(ZipOutputStream z=new ZipOutputStream(Files.newOutputStream(out))){
      put(z,"manifest.json",manifest.getBytes(StandardCharsets.UTF_8));
      put(z,"README.txt",readme.getBytes(StandardCharsets.UTF_8));
      putPng(z,"pack_icon.png",icon); putPng(z,"font/glyph_E2.png",atlas);
    }
    System.out.println("Generated "+out+" ("+Files.size(out)+" bytes)");
  }
  static void put(ZipOutputStream z,String n,byte[] b)throws IOException{z.putNextEntry(new ZipEntry(n));z.write(b);z.closeEntry();}
  static void putPng(ZipOutputStream z,String n,BufferedImage i)throws IOException{ByteArrayOutputStream b=new ByteArrayOutputStream();ImageIO.write(i,"png",b);put(z,n,b.toByteArray());}
  static void draw(Graphics2D root,int index){
    Graphics2D g=(Graphics2D)root.create((index%16)*CELL,(index/16)*CELL,CELL,CELL);
    g.setStroke(new BasicStroke(2,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
    switch(index){
      case 0 -> {g.setColor(new Color(102,217,255));g.fillOval(10,3,12,12);g.setColor(Color.WHITE);g.drawOval(10,3,12,12);g.setColor(new Color(19,143,181));g.fillRoundRect(6,17,20,13,5,5);}
      case 1 -> {Polygon p=new Polygon(new int[]{16,28,26,16,6,4},new int[]{2,7,20,30,20,7},6);g.setColor(new Color(217,154,40));g.fillPolygon(p);g.setColor(new Color(29,96,125));g.fillPolygon(new Polygon(new int[]{16,24,22,16,10,8},new int[]{6,9,19,25,19,9},6));g.setColor(new Color(125,231,255));g.drawLine(16,7,16,24);}
      case 2 -> {g.setColor(new Color(181,106,10));g.fillOval(3,3,26,26);g.setColor(new Color(255,197,51));g.fillOval(6,6,20,20);g.setColor(new Color(138,74,0));g.setFont(new Font("SansSerif",Font.BOLD,17));g.drawString("$",10,22);}
      case 3 -> {Polygon p=new Polygon(new int[]{16,27,22,11,5},new int[]{2,11,27,27,11},5);g.setColor(new Color(21,153,208));g.fillPolygon(p);g.setColor(new Color(197,251,255));g.drawPolygon(p);g.setColor(new Color(108,235,255));g.fillPolygon(new Polygon(new int[]{16,16,5},new int[]{2,27,11},3));}
      case 4 -> {g.setColor(new Color(244,247,250));g.setStroke(new BasicStroke(4));g.drawLine(6,5,25,25);g.drawLine(26,5,7,25);g.setColor(new Color(245,196,107));g.setStroke(new BasicStroke(3));g.drawLine(4,4,11,4);g.drawLine(21,27,28,27);}
      case 5 -> {g.setColor(new Color(233,238,243));g.fillOval(6,3,20,20);g.fillRect(10,17,12,10);g.setColor(new Color(38,55,70));g.fillOval(10,11,5,5);g.fillOval(18,11,5,5);g.fillPolygon(new int[]{16,14,18},new int[]{16,20,20},3);}
      case 6 -> {g.setColor(new Color(232,91,74));g.fillOval(5,6,22,22);g.setColor(new Color(255,194,167));g.drawOval(5,6,22,22);g.setColor(new Color(244,182,94));g.fillRect(13,2,6,5);g.setColor(Color.WHITE);g.drawLine(16,17,16,10);g.drawLine(16,17,22,20);}
      case 7 -> {g.setColor(new Color(140,235,105));g.fillOval(4,6,9,9);g.setColor(new Color(73,199,122));g.fillOval(18,6,9,9);g.setColor(new Color(57,157,90));g.fillRoundRect(2,17,13,12,4,4);g.setColor(new Color(36,125,84));g.fillRoundRect(16,17,14,12,4,4);}
      case 8 -> {g.setColor(new Color(216,155,58));g.drawOval(3,3,26,26);Polygon p=new Polygon(new int[]{16,22,16,10},new int[]{3,13,27,13},4);g.setColor(new Color(22,184,216));g.fillPolygon(p);g.setColor(new Color(201,250,255));g.drawPolygon(p);g.setColor(new Color(246,198,107));g.drawLine(4,16,28,16);}
    }
    g.dispose();
  }
}