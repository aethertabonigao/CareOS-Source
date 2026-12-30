package com.careos.design;

import javax.sound.sampled.*;

public final class AlertChime {
    private static final AudioFormat FORMAT=new AudioFormat(22_050,16,1,true,false);
    private static final byte[] TONE=create();
    private AlertChime(){}

    public static void play(){
        Thread.startVirtualThread(()->{
            try(var line=AudioSystem.getSourceDataLine(FORMAT)){
                line.open(FORMAT);line.start();line.write(TONE,0,TONE.length);line.drain();
            }catch(LineUnavailableException|IllegalArgumentException unavailable){
                java.awt.Toolkit.getDefaultToolkit().beep();
            }
        });
    }
    private static byte[] create(){
        int span=2450,gap=625;
        byte[] data=new byte[(span*2+gap)*2];
        for(int note=0;note<2;note++){
            double frequency=note==0?660:880;
            for(int i=0;i<span;i++){
                double envelope=Math.min(1,i/125.0)*Math.pow(1-i/(double)span,1.65);
                int sample=(int)(4900*envelope*Math.sin(2*Math.PI*frequency*i/FORMAT.getSampleRate()));
                int offset=(note*(span+gap)+i)*2;
                data[offset]=(byte)sample;data[offset+1]=(byte)(sample>>8);
            }
        }
        return data;
    }
}
