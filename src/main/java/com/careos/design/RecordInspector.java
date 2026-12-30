package com.careos.design;

import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.*;
import java.util.Map;
import java.util.function.Consumer;

public final class RecordInspector {
    private RecordInspector(){}

    public static <T> void openOnDoubleClick(TableView<T> table,Consumer<T> open){
        table.setRowFactory(view->{
            TableRow<T> row=new TableRow<>();
            row.setOnMouseClicked(e->{
                if(e.getButton()==MouseButton.PRIMARY&&e.getClickCount()==2&&!row.isEmpty()){
                    open.accept(row.getItem());e.consume();
                }
            });
            return row;
        });
        table.setOnKeyPressed(e->{
            T selected=table.getSelectionModel().getSelectedItem();
            if(selected!=null&&e.getCode()==KeyCode.ENTER){open.accept(selected);e.consume();}
        });
    }

    public static SplitPane split(TableView<Map<String,String>> table,String title,String openAction,Consumer<Map<String,String>> open){
        VBox detail=new VBox(9);detail.getStyleClass().add("record-inspector");detail.setPadding(new Insets(14));
        ScrollPane scroll=new ScrollPane(detail);scroll.setFitToWidth(true);scroll.setMinWidth(230);scroll.setPrefWidth(290);
        SplitPane view=new SplitPane(table,scroll);view.getStyleClass().add("record-split");view.setDividerPositions(.73);view.setPrefHeight(Math.max(310,table.getPrefHeight()));
        Consumer<Map<String,String>> show=row->{
            detail.getChildren().setAll(label(title,"panel-title"));
            if(row==null){detail.getChildren().add(label("Select a row to inspect its details.","muted"));return;}
            row.forEach((name,value)->{if(value!=null&&!value.isBlank())detail.getChildren().add(fact(name,value));});
            if(open!=null){Button navigate=new Button(openAction);navigate.setOnAction(e->open.accept(row));detail.getChildren().add(navigate);}
        };
        table.getSelectionModel().selectedItemProperty().addListener((o,a,b)->show.accept(b));
        show.accept(table.getSelectionModel().getSelectedItem());
        return view;
    }

    public static Node fact(String name,String value){
        Label text=label(value,"record-value");text.setMaxWidth(Double.MAX_VALUE);
        VBox pair=new VBox(3,label(name,"eyebrow"),text);pair.getStyleClass().add("record-fact");return pair;
    }

    public static Label label(String text,String style){Label label=new Label(text);label.getStyleClass().add(style);label.setWrapText(true);return label;}
}
