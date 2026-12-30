package com.careos.design;

import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.*;

/** Small, monospace line icons drawn with JavaFX paths. */
public enum Glyph {
    HOME("2,7 8,2 14,7 14,14 10,14 10,10 6,10 6,14 2,14 2,7"),
    PEOPLE("8,8 11,6 11,4 9,2 7,2 5,4 5,6 8,8", "2,14 2,12 5,10 11,10 14,12 14,14"),
    ADD("8,3 8,13", "3,8 13,8"),
    CALENDAR("2,4 14,4 14,14 2,14 2,4", "2,7 14,7", "5,2 5,5", "11,2 11,5"),
    LIST("5,4 14,4", "5,8 14,8", "5,12 14,12", "2,4 2.5,4", "2,8 2.5,8", "2,12 2.5,12"),
    BED("2,3 2,13", "2,11 14,11 14,13", "2,8 12,8 14,10", "4,7 4,5 7,5 7,7"),
    LAB("5,2 11,2", "6,2 6,7 3,12 3,14 13,14 13,12 10,7 10,2", "5,10 11,10"),
    MEDICINE("3,9 9,3 12,3 14,5 14,8 8,14 5,14 3,12 3,9", "6,6 11,11"),
    BOX("2,5 8,2 14,5 14,11 8,14 2,11 2,5 8,8 14,5", "8,8 8,14"),
    MAP("2,3 7,3 7,7 14,7 14,14 2,14 2,3", "2,9 7,9 7,14"),
    BILL("3,2 13,2 13,14 10,12 8,14 6,12 3,14 3,2", "5,6 11,6", "5,9 10,9"),
    SHIELD("8,2 14,4 13,10 8,14 3,10 2,4 8,2", "5,8 7,10 11,6"),
    LOG("4,2 12,2 14,4 14,14 4,14 4,2", "6,6 11,6", "6,9 11,9", "6,12 10,12"),
    SETTINGS("6,2 10,2 11,5 14,6 14,10 11,11 10,14 6,14 5,11 2,10 2,6 5,5 6,2", "8,6 10,8 8,10 6,8 8,6"),
    HISTORY("2,7 2,4 5,4", "2,7 4,3 9,2 13,5 14,10 10,14 5,13", "8,5 8,8 11,9"),
    BELL("3,11 5,9 5,5 7,3 9,3 11,5 11,9 13,11 13,12 3,12 3,11", "7,14 9,14"),
    CHAT("2,3 14,3 14,11 7,11 4,14 4,11 2,11 2,3", "5,7 6,7", "8,7 9,7", "11,7 12,7"),
    SEARCH("6,2 9,3 11,6 10,9 7,11 4,10 2,7 3,4 6,2", "9.8,9.8 14,14"),
    HELP("5,5 6,3 10,3 12,5 12,7 8,9 8,10","8,13 8,14"),
    LEFT("10,3 5,8 10,13"), RIGHT("6,3 11,8 6,13"), DOWN("3,6 8,11 13,6"),
    STAR("8,2 10,6 14,6 11,9 12,14 8,11 4,14 5,9 2,6 6,6 8,2");

    private final String[] shapes;
    Glyph(String... shapes){this.shapes=shapes;}

    public Pane view(){
        Path path=new Path();
        for(String shape:shapes){
            boolean start=true;
            for(String point:shape.split(" ")){
                String[] pair=point.split(",");double x=Double.parseDouble(pair[0]),y=Double.parseDouble(pair[1]);
                path.getElements().add(start?new MoveTo(x,y):new LineTo(x,y));
                start=false;
            }
        }
        path.getStyleClass().add("nav-glyph");
        Pane area=new StackPane(path);area.setMinSize(16,16);area.setPrefSize(16,16);area.setMaxSize(16,16);area.setMouseTransparent(true);
        return area;
    }
}
