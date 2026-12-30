package com.careos.design;

import javafx.scene.Node;
import javafx.scene.Group;
import javafx.scene.control.Label;
import javafx.scene.layout.*;
import javafx.scene.shape.SVGPath;
import javafx.geometry.Pos;

public final class Brand {
    private Brand() {}

    public static Node symbol(double size){
        SVGPath mark=new SVGPath();
        mark.setContent("M8 17 L8 12 L16 7 L24 12 L24 17 L20 19.5 L20 14.5 L16 12 L12 14.5 L12 19.5 Z M8 21 L12 18.5 L12 23 L16 25.5 L20 23 L20 19 L24 21.5 L24 25 L16 30 L8 25 Z M14 16 L16 14.75 L18 16 L18 19 L16 20.25 L14 19 Z");
        mark.getStyleClass().add("brand-mark");
        double scale=size/32;
        mark.setScaleX(scale);mark.setScaleY(scale);
        // Scale the child of the Group so its measured visual extent stays centered in the tile.
        Group visual=new Group(mark);
        StackPane tile=new StackPane(visual);
        tile.setAlignment(Pos.CENTER);
        tile.getStyleClass().add("brand-tile");
        tile.setMinSize(size,size);
        tile.setPrefSize(size,size);
        tile.setMaxSize(size,size);
        return tile;
    }

    public static HBox lockup(double size){
        Label name=new Label("CareOS");name.getStyleClass().add("wordmark");
        HBox row=new HBox(10,symbol(size),name);row.setAlignment(Pos.CENTER_LEFT);return row;
    }

}
