package com.careos.design;

import javafx.animation.AnimationTimer;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.*;
import javafx.scene.shape.StrokeLineCap;
import java.util.Random;

/** Slowly drifting light ribbons behind the CareOS sign-in screen. */
public final class SignInBackdrop extends StackPane {
    private static final int SAMPLES=90;
    private static final Color MINT=Color.web("#7ff4c6"),TEAL=Color.web("#52bcca"),BLUE=Color.web("#748eee");
    private record Dust(double x,double y,double size,double phase){}
    private final Canvas canvas=new Canvas();
    private final Dust[] dust=new Dust[84];

    public SignInBackdrop(boolean reducedMotion){
        var random=new Random(614);
        for(int i=0;i<dust.length;i++)dust[i]=new Dust(random.nextDouble(),random.nextDouble(),.55+random.nextDouble()*1.4,random.nextDouble()*Math.TAU);
        setMouseTransparent(true);getStyleClass().add("sign-in-backdrop");getChildren().add(canvas);
        canvas.widthProperty().bind(widthProperty());canvas.heightProperty().bind(heightProperty());
        widthProperty().addListener((o,a,b)->draw(0));heightProperty().addListener((o,a,b)->draw(0));
        if(reducedMotion)return;
        AnimationTimer motion=new AnimationTimer(){
            private long start,last;
            @Override public void handle(long now){
                if(start==0)start=now;
                if(now-last<33_000_000)return;
                last=now;draw((now-start)/1_000_000_000.0);
            }
        };
        sceneProperty().addListener((o,old,scene)->{if(scene==null)motion.stop();else motion.start();});
    }

    private void draw(double time){
        double w=canvas.getWidth(),h=canvas.getHeight();
        if(w<=0||h<=0)return;
        var g=canvas.getGraphicsContext2D();
        g.setFill(new LinearGradient(0,0,.95,1,true,CycleMethod.NO_CYCLE,
            new Stop(0,Color.web("#060d15")),new Stop(.58,Color.web("#0d1829")),new Stop(1,Color.web("#061019"))));
        g.fillRect(0,0,w,h);
        glow(g,w*.17,h*.59,w*.54,Color.web("#216c68",.49));
        glow(g,w*.88,h*.54,w*.46,Color.web("#263f81",.47));
        glow(g,w*.52,h*.99,w*.43,Color.web("#1b5f65",.30));
        g.setLineCap(StrokeLineCap.ROUND);
        ribbon(g,w,h,time,.77,.108,0,MINT);
        ribbon(g,w,h,time,.80,.128,.72,TEAL);
        ribbon(g,w,h,time,.32,.084,2.4,BLUE);
        for(Dust point:dust){
            double x=(point.x+time*.002+Math.sin(time*.19+point.phase)*.006)%1;
            double y=point.y+Math.cos(time*.15+point.phase)*.022;
            g.setFill(Color.color(.70,.89,1,.16+.13*Math.sin(time*.48+point.phase)));
            g.fillOval(x*w,y*h,point.size,point.size);
        }
    }

    private static void ribbon(GraphicsContext g,double w,double h,double time,double level,double amplitude,double phase,Color color){
        for(int strand=0;strand<15;strand++){
            double offset=strand/14.0-.5;
            double strength=.2+.64*(1-Math.abs(offset)*1.82);
            g.setStroke(new LinearGradient(0,0,1,0,true,CycleMethod.NO_CYCLE,
                new Stop(0,Color.TRANSPARENT),new Stop(.16,withAlpha(color,strength*.35)),
                new Stop(.48,withAlpha(color,strength*.09)),new Stop(.81,withAlpha(color,strength*.52)),new Stop(1,Color.TRANSPARENT)));
            g.setLineWidth(strand==7?1.55:.65);
            g.beginPath();
            for(int i=0;i<=SAMPLES;i++){
                double x=i/(double)SAMPLES;
                double y=level-.24*x+amplitude*Math.sin(x*6.5+phase+time*.32)
                    +offset*(.03+.15*Math.pow(Math.sin(x*Math.PI+phase*.1),2))
                    +.029*Math.sin(x*10+offset*2.5-time*.27+phase);
                if(i==0)g.moveTo(x*w,y*h);else g.lineTo(x*w,y*h);
            }
            g.stroke();
        }
    }

    private static Color withAlpha(Color color,double alpha){return Color.color(color.getRed(),color.getGreen(),color.getBlue(),alpha);}

    private static void glow(GraphicsContext g,double x,double y,double radius,Color color){
        g.setFill(new RadialGradient(0,0,x,y,radius,false,CycleMethod.NO_CYCLE,
            new Stop(0,color),new Stop(.5,withAlpha(color,color.getOpacity()*.36)),new Stop(1,Color.TRANSPARENT)));
        g.fillOval(x-radius,y-radius,radius*2,radius*2);
    }
}
