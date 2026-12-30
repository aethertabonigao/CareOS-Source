package com.careos.design;

import javafx.animation.*;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class DashboardClock extends VBox {
    private static final DateTimeFormatter TIME=DateTimeFormatter.ofPattern("h:mm:ss a",Locale.ENGLISH);
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy",Locale.ENGLISH);
    private static final DateTimeFormatter ZONE=DateTimeFormatter.ofPattern("z",Locale.ENGLISH);

    public DashboardClock(Label subtitle,String hospital){
        Label time=new Label(),zone=new Label();
        time.getStyleClass().add("dashboard-time");zone.getStyleClass().add("support");
        time.setId("dashboard-clock");time.setAccessibleText("Current local time");
        getStyleClass().add("dashboard-clock");setAlignment(Pos.CENTER_RIGHT);setSpacing(2);
        getChildren().addAll(time,zone);
        Runnable update=()->{
            ZonedDateTime now=ZonedDateTime.now();
            time.setText(TIME.format(now));zone.setText(ZONE.format(now));
            subtitle.setText(DATE.format(now)+"   ·   "+hospital);
        };
        var tick=new Timeline(new KeyFrame(Duration.millis(250),e->update.run()));tick.setCycleCount(Animation.INDEFINITE);
        sceneProperty().addListener((o,old,scene)->{if(scene==null)tick.stop();else{update.run();tick.play();}});
        update.run();
    }
}
