package com.careos.design;

import javafx.animation.*;
import javafx.application.Platform;
import javafx.geometry.*;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.*;
import javafx.util.Duration;
import java.util.List;
import java.util.concurrent.CompletionStage;
import java.util.function.Function;

public final class WorkspaceSearch extends StackPane {
    public record Result(String title,String context,Glyph icon,Runnable open){}

    private final TextField input=new TextField();
    private final ListView<Result> results=new ListView<>();
    private final Label feedback=new Label();
    private final PauseTransition debounce=new PauseTransition(Duration.millis(170));
    private final Runnable dismiss;
    private boolean closed;
    private long generation;

    public WorkspaceSearch(Function<String,List<Result>> local,
                           Function<String,CompletionStage<List<Result>>> lookup,Runnable dismiss,boolean reducedMotion){
        this.dismiss=dismiss;
        getStyleClass().add("search-overlay");
        setAlignment(Pos.TOP_CENTER);
        setPadding(new Insets(100,20,20,20));
        setOnMouseClicked(e->{if(e.getTarget()==this)close();});
        input.setPromptText("Search patients, staff, or workspace pages");
        input.setAccessibleText("Search workspace");
        HBox.setHgrow(input,Priority.ALWAYS);
        Label shortcut=new Label("Esc");shortcut.getStyleClass().add("search-keycap");
        HBox prompt=new HBox(12,Glyph.SEARCH.view(),input,shortcut);
        prompt.setAlignment(Pos.CENTER_LEFT);prompt.getStyleClass().add("search-prompt");
        results.setFocusTraversable(false);results.setFixedCellSize(49);results.setMinHeight(0);
        results.setCellFactory(list->new ListCell<>(){
            @Override protected void updateItem(Result result,boolean empty){
                super.updateItem(result,empty);
                if(empty||result==null){setGraphic(null);setAccessibleText(null);return;}
                Label name=new Label(result.title());name.getStyleClass().add("search-result-title");
                Label context=new Label(result.context());context.getStyleClass().add("support");
                HBox row=new HBox(12,result.icon().view(),new VBox(3,name,context));
                row.setAlignment(Pos.CENTER_LEFT);setGraphic(row);
                setAccessibleText(result.title()+" · "+result.context());
                setOnMouseClicked(event->{if(!isEmpty()&&event.getButton()==javafx.scene.input.MouseButton.PRIMARY)open(getItem());});
            }
        });
        feedback.getStyleClass().add("support");
        Label keys=new Label("↑ ↓  Select     Enter  Open");keys.getStyleClass().add("support");
        Region gap=new Region();HBox.setHgrow(gap,Priority.ALWAYS);
        HBox footer=new HBox(10,feedback,gap,keys);footer.getStyleClass().add("search-footer");
        VBox surface=new VBox(prompt,results,footer);surface.getStyleClass().add("search-surface");
        surface.setMaxSize(620,Region.USE_PREF_SIZE);getChildren().add(surface);
        if(!reducedMotion){
            surface.setOpacity(0);surface.setTranslateY(-12);
            var fade=new FadeTransition(Duration.millis(180),surface);fade.setToValue(1);
            var slide=new TranslateTransition(Duration.millis(220),surface);slide.setToY(0);slide.setInterpolator(Interpolator.EASE_OUT);
            new ParallelTransition(fade,slide).play();
        }
        input.textProperty().addListener((o,a,b)->{
            generation++;debounce.stop();String query=b.strip();
            show(local.apply(query),query.length()>=2?"Searching…":null);
            if(query.length()>=2)debounce.playFromStart();
        });
        debounce.setOnFinished(e->{
            long request=generation;String query=input.getText().strip();
            lookup.apply(query).whenComplete((remote,error)->Platform.runLater(()->{
                if(closed||request!=generation)return;
                var found=new java.util.ArrayList<>(local.apply(query));
                if(error==null)found.addAll(remote);
                show(found,error==null?null:"Records are temporarily unavailable");
            }));
        });
        addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED,event->{
            switch(event.getCode()){
                case ESCAPE -> close();
                case ENTER -> open(results.getSelectionModel().getSelectedItem());
                case UP,DOWN -> {
                    if(results.getItems().isEmpty())return;
                    int target=Math.clamp(results.getSelectionModel().getSelectedIndex()+(event.getCode()==KeyCode.DOWN?1:-1),0,results.getItems().size()-1);
                    results.getSelectionModel().select(target);results.scrollTo(target);
                }
                default -> {return;}
            }
            event.consume();
        });
        show(local.apply(""),null);
    }

    private void show(List<Result> found,String status){
        results.getItems().setAll(found);results.getSelectionModel().selectFirst();
        results.setManaged(!found.isEmpty());results.setVisible(!found.isEmpty());
        results.setPrefHeight(12+Math.min(found.size(),6)*results.getFixedCellSize());
        feedback.setText(status!=null?status:found.isEmpty()?"No matching results":found.size()==1?"1 result":found.size()+" results");
    }
    public void focus(){Platform.runLater(input::requestFocus);}
    public void close(){if(!closed){closed=true;debounce.stop();dismiss.run();}}
    private void open(Result result){if(result!=null){close();result.open().run();}}
}
