package com.careos.design;

import java.io.ByteArrayInputStream;
import java.util.Arrays;
import java.util.Locale;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Circle;

public final class AvatarView extends StackPane {
    private final double size;
    private final Label initials=new Label();

    public AvatarView(double size){
        this.size=size;
        setMinSize(size,size);setPrefSize(size,size);setMaxSize(size,size);
        initials.getStyleClass().add("avatar-initials");
        initials.setAlignment(Pos.CENTER);initials.setMinSize(size,size);
        initials.setStyle("-fx-font-size: "+Math.max(10,Math.round(size*.33))+"px;");
        getChildren().add(initials);
    }

    public void identity(String name,String accent){
        initials.setText(Arrays.stream(name.strip().split("\\s+")).filter(word->!word.isEmpty()).limit(2)
            .map(word->word.substring(0,word.offsetByCodePoints(0,1)).toUpperCase(Locale.ROOT))
            .reduce("",String::concat));
        initials.setId("avatar-"+accent.toLowerCase(Locale.ROOT));
    }

    public static Image decode(byte[] thumbnail){
        return thumbnail==null?null:new Image(new ByteArrayInputStream(thumbnail),128,128,true,true);
    }

    public void photo(Image image){
        if(image==null||image.isError()){getChildren().setAll(initials);return;}
        ImageView portrait=new ImageView(image);
        portrait.setFitWidth(size);portrait.setFitHeight(size);
        portrait.setClip(new Circle(size/2,size/2,size/2));
        portrait.getStyleClass().add("avatar-photo");
        getChildren().setAll(portrait);
    }
}
