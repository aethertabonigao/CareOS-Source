package com.careos.modules.dashboard;

import com.careos.modules.dashboard.DashboardService.*;
import java.time.format.DateTimeFormatter;
import java.time.LocalDate;
import java.util.*;
import java.util.function.IntConsumer;
import java.util.function.LongConsumer;
import java.util.function.Consumer;
import javafx.animation.*;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.canvas.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.*;
import javafx.scene.shape.Circle;
import javafx.scene.text.Font;
import javafx.scene.input.KeyCode;
import javafx.util.Duration;

public final class DashboardView {
    private static final Color MINT=Color.web("#4BD6A2"), BLUE=Color.web("#72A7FA"),
            AMBER=Color.web("#FBB965"), PURPLE=Color.web("#AB95F7"), MUTED=Color.web("#898995");
    private static final List<Color> PALETTE=List.of(MINT,BLUE,PURPLE,AMBER,Color.web("#F793A7"));
    private DashboardView(){}

    public static Node build(Snapshot data,int days,IntConsumer change,Runnable visits,LongConsumer open,Consumer<LocalDate> dayVisits,Consumer<String> departmentVisits,boolean reducedMotion){
        GridPane grid=new GridPane();grid.setHgap(14);grid.setVgap(14);
        for(int i=0;i<4;i++){ColumnConstraints col=new ColumnConstraints();col.setPercentWidth(25);col.setFillWidth(true);grid.getColumnConstraints().add(col);}
        grid.add(kpi("Active patients",data.activePatients(),"In an open encounter","◎",MINT,data.days(),Day::queued,visits),0,0);
        grid.add(kpi("Waiting now",data.waiting(),"Checked in and waiting","≋",AMBER,data.days(),Day::queued,visits),1,0);
        grid.add(kpi("Today's appointments",data.today(),"Scheduled for this date","▣",BLUE,data.days(),Day::scheduled,visits),2,0);
        grid.add(kpi("Completed visits",data.completed(),"Appointments in the last "+days+" days","✓",PURPLE,data.days(),Day::completed,visits),3,0);
        ComboBox<Integer> range=new ComboBox<>();range.getItems().addAll(7,14,30);range.setValue(days);
        range.setConverter(new javafx.util.StringConverter<>() {
            public String toString(Integer n){return n==null?"":"Last "+n+" days";}
            public Integer fromString(String text){return days;}
        });
        range.valueProperty().addListener((o,a,b)->{if(b!=null)change.accept(b);});
        VBox volume=panel("Appointment volume","Bookings and completed visits by appointment date",range);
        volume.getChildren().add(plotControls(data.days(),true,dayVisits,reducedMotion));
        grid.add(volume,0,1,2,1);
        VBox distribution=panel("Department mix","Share of scheduled activity in the selected range",null);
        distribution.getChildren().add(departmentBars(data.departments(),departmentVisits,reducedMotion));grid.add(distribution,2,1,2,1);
        VBox trend=panel("Check-in activity","Queue entries and completions by appointment date",null);
        trend.getChildren().add(plotControls(data.days(),false,dayVisits,reducedMotion));
        grid.add(trend,0,2,2,1);
        VBox queue=panel("Priority patient queue","Serving first, then staff-assigned priority",null);
        Hyperlink worklist=new Hyperlink("Open visit worklist");worklist.setOnAction(e->visits.run());
        queue.getChildren().addAll(queue(data.queue(),open),worklist);grid.add(queue,2,2,2,1);
        return grid;
    }

    private interface Amount{long value(Day day);}
    private static Node kpi(String title,long metric,String description,String icon,Color color,List<Day> days,Amount amount,Runnable action){
        Label glyph=label(icon,"kpi-icon");glyph.setTextFill(color);
        Label value=label(String.format(Locale.ROOT,"%,d",metric),"metric");
        Canvas spark=new Canvas(66,28);var graphics=spark.getGraphicsContext2D();graphics.setFill(color.deriveColor(0,1,1,.7));
        var recent=days.subList(Math.max(0,days.size()-7),days.size());
        long max=Math.max(1,recent.stream().mapToLong(amount::value).max().orElse(0));
        for(int i=0;i<recent.size();i++){double height=Math.max(2,24.0*amount.value(recent.get(i))/max);graphics.fillRoundRect(i*9,28-height,5,height,4,4);}
        HBox numbers=new HBox(6,value,spacer(),spark);numbers.setAlignment(Pos.CENTER_LEFT);
        VBox body=new VBox(4,glyph,label(title,"metric-label"),numbers,label(description,"support"));
        Button card=new Button();card.setGraphic(body);card.setMaxWidth(Double.MAX_VALUE);body.prefWidthProperty().bind(card.widthProperty().subtract(32));
        card.getStyleClass().add("kpi-card");card.setAccessibleText(title+": "+metric);card.setTooltip(new Tooltip(description+". Open visits."));card.setOnAction(e->action.run());
        card.setStyle("-accent: "+hex(color)+";");return card;
    }

    private static VBox panel(String title,String summary,Node control){
        VBox labels=new VBox(4,label(title,"panel-title"),label(summary,"support"));
        HBox header=new HBox(10,labels,spacer());if(control!=null)header.getChildren().add(control);
        header.setAlignment(Pos.TOP_LEFT);VBox box=new VBox(10,header);box.getStyleClass().add("panel");return box;
    }

    private static Node departmentBars(Map<String,Long> groups,Consumer<String> open,boolean reducedMotion){
        long total=groups.values().stream().mapToLong(Long::longValue).sum();
        if(total==0)return label("No appointments in this range.","empty-state");
        Label amount=label(String.format(Locale.ROOT,"%,d",total),"metric");
        HBox totalRow=new HBox(9,amount,label("appointments across "+groups.size()+" departments","support"));
        totalRow.setAlignment(Pos.CENTER_LEFT);
        VBox ranking=new VBox(6);
        int index=0;
        for(var entry:groups.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey())).toList()){
            Color color=PALETTE.get(index++%PALETTE.size());
            double share=(double)entry.getValue()/total;
            Label name=label(entry.getKey(),"chart-department"),value=label(
                String.format(Locale.ROOT,"%,d   ·   %.0f%%",entry.getValue(),share*100),"chart-readout");
            HBox heading=new HBox(8,name,spacer(),value);heading.setAlignment(Pos.CENTER_LEFT);
            Region fill=new Region();fill.setStyle("-fx-background-color: linear-gradient(to right, "+hex(color.deriveColor(0,.91,.7,1))+", "+hex(color)+"); -fx-background-radius: 4;");
            StackPane track=new StackPane(fill);track.getStyleClass().add("department-track");
            track.setAlignment(Pos.CENTER_LEFT);track.setMinHeight(5);track.setPrefHeight(5);track.setMaxHeight(5);
            fill.setMinWidth(0);
            SimpleDoubleProperty progress=new SimpleDoubleProperty(reducedMotion?1:0);
            fill.maxWidthProperty().bind(track.widthProperty().multiply(share).multiply(progress));
            if(!reducedMotion)new Timeline(new KeyFrame(Duration.millis(410+(index-1)*35),
                new KeyValue(progress,1,Interpolator.EASE_OUT))).play();
            VBox detail=new VBox(5,heading,track);
            Button choice=new Button();choice.setGraphic(detail);choice.setMaxWidth(Double.MAX_VALUE);
            detail.prefWidthProperty().bind(choice.widthProperty().subtract(24));
            choice.getStyleClass().add("department-bar-row");
            choice.setAccessibleText(entry.getKey()+", "+entry.getValue()+" appointments. Open department visits.");
            choice.setOnAction(e->open.accept(entry.getKey()));ranking.getChildren().add(choice);
        }
        ScrollPane scroll=new ScrollPane(ranking);scroll.setFitToWidth(true);scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setPrefViewportHeight(Math.min(210,ranking.getChildren().size()*45));
        return new VBox(7,totalRow,scroll);
    }

    private static Node plotControls(List<Day> days,boolean bars,Consumer<LocalDate> open,boolean reducedMotion){
        Label readout=label("","chart-readout");readout.setWrapText(true);
        Button drill=new Button("View visits for day");
        Plot plot=new Plot(days,bars,open,day->readout.setText(day.date().format(DateTimeFormatter.ofPattern("MMM d",Locale.ENGLISH))+"  ·  "+day.scheduled()+" booked  ·  "+day.queued()+" checked in  ·  "+day.completed()+" completed"),reducedMotion);
        drill.setOnAction(e->plot.openSelected());
        CheckBox primary=new CheckBox(bars?"Appointments":"Checked in"),completed=new CheckBox("Completed");
        primary.setSelected(true);completed.setSelected(true);
        primary.selectedProperty().addListener((o,a,b)->plot.series(b,completed.isSelected()));
        completed.selectedProperty().addListener((o,a,b)->plot.series(primary.isSelected(),b));
        HBox selection=new HBox(8,readout,spacer(),drill);selection.setAlignment(Pos.CENTER_LEFT);
        HBox keys=new HBox(12,new Circle(3.5,bars?BLUE:PURPLE),primary,new Circle(3.5,MINT),completed);keys.setAlignment(Pos.CENTER_LEFT);
        return new VBox(6,plot,keys,selection);
    }

    private static Node queue(List<Map<String,String>> rows,LongConsumer open){
        VBox box=new VBox(3);
        GridPane head=new GridPane();head.getStyleClass().add("queue-head");
        columns(head);head.addRow(0,label("QUEUE","support"),label("PATIENT","support"),label("PRIORITY","support"),label("STATUS","support"));box.getChildren().add(head);
        for(var row:rows.stream().limit(4).toList()){
            GridPane detail=new GridPane();columns(detail);
            Label priority=label(row.get("Priority"),"status-chip");
            if(!row.get("Priority").equals("Routine")) priority.getStyleClass().add("status-priority");
            detail.addRow(0,label(row.get("Queue"),"queue-code"),label(row.get("Patient"),"queue-name"),priority,label(row.get("Status"),"support"));
            Button entry=new Button();entry.setGraphic(detail);entry.setMaxWidth(Double.MAX_VALUE);entry.getStyleClass().add("queue-row");
            detail.prefWidthProperty().bind(entry.widthProperty().subtract(18));entry.setAccessibleText(row.get("Queue")+" "+row.get("Patient")+" "+row.get("Priority"));entry.setOnAction(e->open.accept(Long.parseLong(row.get("Visit"))));
            box.getChildren().add(entry);
        }
        if(rows.isEmpty())box.getChildren().add(label("No patients are waiting in your worklist.","empty-state"));return box;
    }
    private static void columns(GridPane grid){for(int percent:new int[]{16,42,22,20}){ColumnConstraints col=new ColumnConstraints();col.setPercentWidth(percent);grid.getColumnConstraints().add(col);}}
    private static Label label(String text,String style){Label l=new Label(text);l.getStyleClass().add(style);return l;}
    private static Region spacer(){Region r=new Region();HBox.setHgrow(r,Priority.ALWAYS);return r;}
    private static String hex(Color color){return String.format("#%02x%02x%02x",Math.round(255*color.getRed()),Math.round(255*color.getGreen()),Math.round(255*color.getBlue()));}

    private static final class Plot extends Region {
        private final Canvas canvas=new Canvas();
        private final List<Day> days;
        private final boolean bars;
        private final Tooltip hover=new Tooltip();
        private final SimpleDoubleProperty reveal=new SimpleDoubleProperty(1);
        private final Consumer<LocalDate> open;
        private final Consumer<Day> inspect;
        private int selected;
        private boolean primary=true,completed=true;
        Plot(List<Day> days,boolean bars,Consumer<LocalDate> open,Consumer<Day> inspect,boolean reducedMotion){
            this.days=days;this.bars=bars;setMinHeight(bars?125:105);setPrefHeight(bars?136:114);getChildren().add(canvas);
            this.open=open;this.inspect=inspect;selected=days.size()-1;inspect.accept(days.get(selected));
            setFocusTraversable(true);
            Tooltip.install(this,hover);setAccessibleText(bars?"Appointments and completed visits":"Checked-in and completed visits");
            canvas.setOnMouseMoved(e->{Day d=days.get(at(e.getX()));hover.setText(d.date()+" · "+(bars?d.scheduled()+" appointments":d.queued()+" check-ins")+" · "+d.completed()+" completed");});
            canvas.setOnMouseClicked(e->{requestFocus();select(at(e.getX()));});setCursor(javafx.scene.Cursor.HAND);
            setOnKeyPressed(e->{
                if(e.getCode()==KeyCode.LEFT||e.getCode()==KeyCode.RIGHT){select(Math.clamp(selected+(e.getCode()==KeyCode.LEFT?-1:1),0,days.size()-1));e.consume();}
                if(e.getCode()==KeyCode.ENTER){openSelected();e.consume();}
            });
            if(!reducedMotion){reveal.set(0);reveal.addListener((o,a,b)->requestLayout());new Timeline(new KeyFrame(Duration.millis(480),new KeyValue(reveal,1,Interpolator.EASE_OUT))).play();}
        }
        private int at(double x){return Math.clamp((int)((x-27)/Math.max(1,canvas.getWidth()-35)*days.size()),0,days.size()-1);}
        private void select(int index){selected=index;inspect.accept(days.get(index));requestLayout();}
        void openSelected(){open.accept(days.get(selected).date());}
        void series(boolean primary,boolean completed){this.primary=primary;this.completed=completed;requestLayout();}
        @Override protected void layoutChildren(){
            double width=getWidth(),height=getHeight(),left=27,top=8,bottom=height-23,scale=(width-left-8)/days.size();
            canvas.setWidth(width);canvas.setHeight(height);var g=canvas.getGraphicsContext2D();
            g.clearRect(0,0,width,height);g.setFont(Font.font("Segoe UI",10));
            g.setFill(Color.web("#88aacc",.13));g.fillRoundRect(left+scale*selected,top,scale,bottom-top,5,5);
            long highest=days.stream().mapToLong(d->bars?d.scheduled():Math.max(d.queued(),d.completed())).max().orElse(0);
            long step=Math.max(1,(long)Math.ceil(highest/3.0));
            for(int i=0;i<=3;i++){double y=bottom-(bottom-top)*i/3;g.setStroke(Color.web("#878791",.23));g.strokeLine(left,y,width-8,y);g.setFill(MUTED);g.fillText(Long.toString(step*i),1,y+3);}
            for(int i=0;i<days.size();i++){
                Day d=days.get(i);double x=left+scale*(i+.5);
                if(i%Math.max(1,(int)Math.ceil(days.size()/7.0))==0){g.setFill(MUTED);g.fillText(d.date().format(DateTimeFormatter.ofPattern("MMM d",Locale.ENGLISH)),x-13,height-6);}
                if(bars){double barWidth=Math.min(15,scale*.31);if(primary)bar(g,x-barWidth-2,d.scheduled()*reveal.get(),barWidth,bottom,top,step,BLUE);if(completed)bar(g,x+2,d.completed()*reveal.get(),barWidth,bottom,top,step,MINT);}
            }
            if(!bars){if(primary)line(g,Day::queued,left,scale,bottom,top,step,PURPLE);if(completed)line(g,Day::completed,left,scale,bottom,top,step,MINT);}
        }
        private static void bar(GraphicsContext g,double x,double count,double width,double floor,double top,long step,Color color){if(count==0)return;double h=(floor-top)*count/(step*3.0);g.setFill(new LinearGradient(0,0,0,1,true,CycleMethod.NO_CYCLE,new Stop(0,color),
                new Stop(1,color.deriveColor(0,1,.71,.76))));g.fillRoundRect(x,floor-h,width,h,Math.min(7,width),7);}
        private void line(GraphicsContext g,Amount values,double left,double scale,double floor,double top,long step,Color color){
            double[] xs=new double[days.size()],ys=new double[days.size()];
            for(int i=0;i<days.size();i++){xs[i]=left+scale*(i+.5);ys[i]=floor-(floor-top)*values.value(days.get(i))*reveal.get()/(step*3.0);}
            double[] areaX=Arrays.copyOf(xs,xs.length+2),areaY=Arrays.copyOf(ys,ys.length+2);
            areaX[xs.length]=xs[xs.length-1];areaX[xs.length+1]=xs[0];
            areaY[ys.length]=floor;areaY[ys.length+1]=floor;
            g.setFill(new LinearGradient(0,top,0,floor,false,CycleMethod.NO_CYCLE,
                new Stop(0,color.deriveColor(0,1,1,.27)),new Stop(1,Color.TRANSPARENT)));
            g.fillPolygon(areaX,areaY,areaX.length);
            g.setStroke(color);g.setLineWidth(2.4);g.strokePolyline(xs,ys,days.size());g.setFill(color);
            for(int i=0;i<days.size();i++)if(values.value(days.get(i))>0)g.fillOval(xs[i]-2,ys[i]-2,4,4);
        }
    }
}
