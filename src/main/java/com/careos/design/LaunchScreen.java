package com.careos.design;

import javafx.animation.*;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;

public final class LaunchScreen extends StackPane {
    private final Timeline opening;
    private boolean ready,elapsed,finished;
    private Runnable done=()->{};

    public LaunchScreen(){
        getStyleClass().add("launch-screen");
        Node emblem=Brand.symbol(68);
        Circle inner=new Circle(65),outer=new Circle(91);
        inner.getStyleClass().add("launch-ring");outer.getStyleClass().add("launch-ring");
        StackPane badge=new StackPane(inner,outer,emblem);badge.setPrefSize(192,192);badge.setMaxSize(192,192);
        Label name=new Label("CareOS");name.getStyleClass().add("launch-title");
        Label status=new Label("Opening your hospital workspace");status.getStyleClass().add("launch-caption");
        var progress=new SimpleDoubleProperty(0);
        StackPane track=new StackPane();track.setMaxWidth(248);track.setMinHeight(3);track.setMaxHeight(3);
        track.getStyleClass().add("launch-track");StackPane.setAlignment(track,Pos.CENTER);
        Rectangle light=new Rectangle(0,3);light.getStyleClass().add("launch-sweep");
        light.widthProperty().bind(track.widthProperty().multiply(progress));track.getChildren().add(light);StackPane.setAlignment(light,Pos.CENTER_LEFT);
        Button skip=new Button("Skip animation");skip.getStyleClass().add("quiet-button");skip.setOnAction(e->{elapsed=true;skip.setDisable(true);finish();});
        VBox content=new VBox(13,badge,name,status,track);content.setAlignment(Pos.CENTER);
        StackPane.setAlignment(skip,Pos.BOTTOM_RIGHT);StackPane.setMargin(skip,new Insets(18));getChildren().addAll(content,skip);
        var ease=Interpolator.EASE_BOTH;
        opening=new Timeline(
            new KeyFrame(Duration.ZERO,new KeyValue(emblem.opacityProperty(),.08),new KeyValue(emblem.scaleXProperty(),.69),
                new KeyValue(emblem.scaleYProperty(),.69),new KeyValue(name.opacityProperty(),0),new KeyValue(name.translateYProperty(),13),
                new KeyValue(status.opacityProperty(),0),new KeyValue(track.opacityProperty(),0),
                new KeyValue(inner.opacityProperty(),0),new KeyValue(outer.opacityProperty(),0),
                new KeyValue(inner.radiusProperty(),41),new KeyValue(outer.radiusProperty(),47)),
            new KeyFrame(Duration.millis(1350),new KeyValue(emblem.opacityProperty(),1,ease),
                new KeyValue(emblem.scaleXProperty(),1.08,ease),new KeyValue(emblem.scaleYProperty(),1.08,ease),
                new KeyValue(inner.radiusProperty(),61,ease),new KeyValue(inner.opacityProperty(),.78,ease)),
            new KeyFrame(Duration.millis(2300),new KeyValue(emblem.scaleXProperty(),1,ease),new KeyValue(emblem.scaleYProperty(),1,ease),
                new KeyValue(name.opacityProperty(),1,ease),new KeyValue(name.translateYProperty(),0,ease),
                new KeyValue(outer.opacityProperty(),.55,ease),new KeyValue(outer.radiusProperty(),75,ease)),
            new KeyFrame(Duration.millis(3150),new KeyValue(status.opacityProperty(),1,ease),
                new KeyValue(track.opacityProperty(),1,ease),new KeyValue(progress,.25,ease)),
            new KeyFrame(Duration.seconds(5),new KeyValue(progress,1,ease),new KeyValue(inner.radiusProperty(),75,ease),
                new KeyValue(outer.radiusProperty(),91,ease),new KeyValue(inner.opacityProperty(),.30,ease),
                new KeyValue(outer.opacityProperty(),.17,ease)));
        opening.setOnFinished(e->{elapsed=true;finish();});
    }

    public void start(Runnable onDone){done=onDone;opening.playFromStart();}
    public void ready(){ready=true;finish();}
    public void stop(){opening.stop();}
    private void finish(){if(ready&&elapsed&&!finished){finished=true;stop();done.run();}}
}
