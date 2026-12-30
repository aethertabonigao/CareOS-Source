package com.careos.modules.inpatient;

import com.careos.design.Glyph;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import javafx.stage.Window;

import java.math.BigDecimal;
import java.util.*;
import java.util.function.*;

import static com.careos.modules.inpatient.HospitalLayout.*;

public final class HospitalLayoutView extends BorderPane {
    private static final Floor ALL_FLOORS=new Floor(0,"","All floors",0);
    public interface Actions {
        void save(long room,Draft draft);
        void remove(long room);
        void saveBed(long room,long bed,String label,long cents,BedStatus status);
        void removeBed(long room,long bed);
        void cleanBed(long bed);
    }

    private final Plan plan;
    private final Actions actions;
    private final Consumer<Room> selection,openRoom;
    private final boolean editable,canClean;
    private final ToggleButton edit=new ToggleButton("Edit layout");
    private final ComboBox<Floor> focus=new ComboBox<>();
    private final VBox tower=new VBox(5),details=new VBox(11);
    private final ObjectProperty<Room> selected=new SimpleObjectProperty<>();
    private final Label feedback=new Label();
    private long draggedRoom;

    public HospitalLayoutView(Plan plan,long selectedRoom,long focusedFloor,boolean editing,boolean editable,boolean canClean,
                              Actions actions,Consumer<Room> selection,Consumer<Room> openRoom,Consumer<Boolean> changeMode,LongConsumer focusChanged,Runnable refresh){
        this.plan=plan;this.actions=actions;this.selection=selection;this.openRoom=openRoom;this.editable=editable;this.canClean=canClean;
        getStyleClass().add("hospital-layout");
        setMinHeight(550);
        Button reload=new Button("Refresh status");reload.setOnAction(e->refresh.run());
        focus.getItems().add(ALL_FLOORS);focus.getItems().addAll(plan.floors());focus.setValue(ALL_FLOORS);focus.setAccessibleText("Focus floor");
        edit.getStyleClass().add("layout-mode");
        edit.setSelected(editable&&editing);
        edit.selectedProperty().addListener((o,a,b)->{changeMode.accept(b);render();});
        Button add=new Button("Add room",Glyph.ADD.view());
        add.disableProperty().bind(edit.selectedProperty().not());
        add.setOnAction(e->addAtFreeCell());
        FlowPane tools=new FlowPane(8,8,focus,reload);
        if(editable)tools.getChildren().addAll(edit,add);
        if(plan.floors().isEmpty())edit.setDisable(true);
        FlowPane key=new FlowPane(12,5);
        for(String status:List.of("AVAILABLE","OCCUPIED","CLEANING","RESTRICTED","MAINTENANCE","CLOSED"))key.getChildren().add(badge(status));
        feedback.getStyleClass().add("support");feedback.setWrapText(true);
        VBox header=new VBox(9,tools,key,feedback);header.setPadding(new Insets(0,0,10,0));setTop(header);
        tower.getStyleClass().add("tower-grid");tower.setFillWidth(true);
        ScrollPane map=new ScrollPane(tower);map.setFitToWidth(true);map.setPrefViewportHeight(615);map.setMinViewportWidth(420);
        details.getStyleClass().addAll("panel","room-inspector");details.setPrefWidth(265);
        ScrollPane inspector=new ScrollPane(details);inspector.setFitToWidth(true);inspector.setMinWidth(225);inspector.setPrefWidth(265);
        HBox body=new HBox(14,map,inspector);HBox.setHgrow(map,Priority.ALWAYS);setCenter(body);
        plan.floors().stream().filter(floor->floor.id()==focusedFloor).findFirst().ifPresent(focus::setValue);
        focus.valueProperty().addListener((o,a,b)->{focusChanged.accept(b==null?0:b.id());render();});
        selected.addListener((o,a,b)->{selection.accept(b);renderDetails();highlightSelected();});
        plan.rooms().stream().filter(r->r.id()==selectedRoom).findFirst().ifPresent(selected::set);
        render();
    }

    private void render(){
        feedback.setText(edit.isSelected()?"Drag a room to a vacant block to move it. Select a room and choose Edit room to resize it."
            :"Select a room to preview it. Double-click to open a room tab.");
        tower.getChildren().clear();
        List<Floor> floors=focusedFloors();
        for(Floor floor:floors)tower.getChildren().add(floor(floor));
        if(floors.isEmpty())tower.getChildren().add(label("No floors are configured for this branch.","muted"));
        renderDetails();
        highlightSelected();
    }

    private HBox floor(Floor floor){
        List<Room> rooms=plan.rooms().stream().filter(room->room.draft().floor()==floor.id()).toList();
        int rows=edit.isSelected()?ROWS:rooms.stream().mapToInt(room->room.draft().y()+room.draft().height()).max().orElse(1);
        String level=floor.level()<0?"B"+(-floor.level()):"%02d".formatted(floor.level());
        VBox tag=new VBox(2,label(level,"floor-level"),label(floor.level()<0?"Basement":"Floor","support"));
        tag.setMinWidth(62);tag.setAlignment(Pos.CENTER_LEFT);
        GridPane grid=new GridPane();grid.setHgap(4);grid.setVgap(4);grid.setMaxWidth(Double.MAX_VALUE);
        for(int x=0;x<COLUMNS;x++){
            ColumnConstraints col=new ColumnConstraints(20,42,Double.MAX_VALUE);
            col.setPercentWidth(100.0/COLUMNS);col.setFillWidth(true);grid.getColumnConstraints().add(col);
        }
        for(int y=0;y<rows;y++){
            RowConstraints row=new RowConstraints(edit.isSelected()?53:38);grid.getRowConstraints().add(row);
            for(int x=0;x<COLUMNS;x++){
                final int column=x,line=y;
                Pane cell=new Pane();cell.getStyleClass().add("tower-cell");
                if(edit.isSelected()){
                    cell.setOnMouseClicked(e->newRoom(floor,column,line));
                    cell.setOnDragOver(e->{if(draggedRoom!=0)e.acceptTransferModes(TransferMode.MOVE);e.consume();});
                    cell.setOnDragDropped(e->{boolean moved=move(floor,column,line);e.setDropCompleted(moved);e.consume();});
                }
                grid.add(cell,x,y);
            }
        }
        for(Room room:rooms){
            Draft d=room.draft();
            ToggleButton block=new ToggleButton();block.setUserData(room.id());block.setMaxSize(Double.MAX_VALUE,Double.MAX_VALUE);
            block.setAccessibleText(d.name()+" · "+display(room.status()));block.setTooltip(new Tooltip(d.name()+" · "+display(room.status())));
            block.getStyleClass().addAll("tower-room",tone(room.status()));
            Label title=label(d.name(),"tower-room-title");title.setTextOverrun(OverrunStyle.ELLIPSIS);
            Label status=label(d.width()==1?"●":display(room.status()),"tower-room-status");
            VBox contents=new VBox(3,title,status);contents.setMouseTransparent(true);
            block.setGraphic(contents);block.setOnAction(e->{selected.set(room);highlightSelected();});
            if(edit.isSelected()){
                block.setOnDragDetected(e->{Dragboard board=block.startDragAndDrop(TransferMode.MOVE);ClipboardContent payload=new ClipboardContent();payload.putString("careos-room");board.setContent(payload);draggedRoom=room.id();e.consume();});
                block.setOnDragDone(e->draggedRoom=0);
            }else{
                block.setOnMouseClicked(e->{
                    if(e.getButton()==MouseButton.PRIMARY&&e.getClickCount()==2&&e.isStillSincePress()){
                        selected.set(room);openRoom.accept(room);e.consume();
                    }
                });
                block.setOnKeyPressed(e->{
                    if(e.getCode()==KeyCode.ENTER){selected.set(room);openRoom.accept(room);e.consume();}
                });
            }
            grid.add(block,d.x(),d.y(),d.width(),d.height());
        }
        HBox band=new HBox(5,tag,grid);band.setAlignment(Pos.CENTER_LEFT);HBox.setHgrow(grid,Priority.ALWAYS);
        band.getStyleClass().add(floor.level()<0?"tower-basement":"tower-floor");
        return band;
    }

    private boolean move(Floor floor,int x,int y){
        var room=plan.rooms().stream().filter(r->r.id()==draggedRoom).findFirst().orElse(null);
        if(room==null)return false;
        Draft d=room.draft();
        if(d.floor()==floor.id()&&d.x()==x&&d.y()==y)return false;
        selected.set(room);
        actions.save(room.id(),new Draft(floor.id(),d.department(),d.name(),d.kind(),x,y,d.width(),d.height(),d.status()));
        return true;
    }

    private void highlightSelected(){
        Room room=selected.get();
        for(Node band:tower.getChildren()){
            if(band instanceof HBox box&&box.getChildren().getLast() instanceof GridPane grid){
                for(Node cell:grid.getChildren())if(cell instanceof ToggleButton block)block.setSelected(room!=null&&Objects.equals(block.getUserData(),room.id()));
            }
        }
    }

    private void renderDetails(){
        Room room=selected.get();details.getChildren().clear();
        if(room==null){details.getChildren().addAll(label("Room inspector","panel-title"),label("Choose a room block on the map.","muted"));return;}
        Draft d=room.draft();
        String floor=plan.floors().stream().filter(f->f.id()==d.floor()).findFirst().map(Floor::name).orElse("");
        String dept=plan.departments().stream().filter(p->p.id()==d.department()).findFirst().map(Department::name).orElse("");
        details.getChildren().addAll(label(d.name(),"panel-title"),label(d.kind()+" · "+floor,"muted"),badge(room.status()),label(dept,"record-value"));
        if(!edit.isSelected()){
            Button expand=new Button("Open room details");expand.setOnAction(e->openRoom.accept(room));
            details.getChildren().add(expand);
        }
        if(editable&&edit.isSelected()){
            Button change=new Button("Edit room");change.setOnAction(e->roomDialog(room,d));
            Button remove=new Button("Remove room");remove.setDisable(!room.beds().isEmpty());
            remove.setOnAction(e->{if(confirm("Remove "+d.name()+" from the plan?"))actions.remove(room.id());});
            details.getChildren().add(new FlowPane(6,6,change,remove));
        }
        details.getChildren().add(label(room.beds().isEmpty()?"No beds assigned":room.count("OCCUPIED")+" occupied of "+room.beds().size()+" beds","panel-title"));
        for(var bed:room.beds()){
            VBox item=new VBox(5,label("Bed "+bed.label(),"record-value"),badge(bed.status()));
            item.getStyleClass().add("room-bed");
            if(canClean&&bed.status().equals("CLEANING")){
                Button clean=new Button("Mark clean");clean.setOnAction(e->{if(confirm("Mark this bed clean?"))actions.cleanBed(bed.id());});item.getChildren().add(clean);
            }
            if(editable&&edit.isSelected()&&!Set.of("OCCUPIED","CLEANING").contains(bed.status())){
                Button change=new Button("Edit bed");change.setOnAction(e->bedDialog(room,bed));
                Button remove=new Button("Remove bed");remove.setOnAction(e->{if(confirm("Remove unused bed "+bed.label()+"?"))actions.removeBed(room.id(),bed.id());});
                item.getChildren().add(new FlowPane(6,6,change,remove));
            }
            details.getChildren().add(item);
        }
        if(editable&&edit.isSelected()){
            Button add=new Button("Add bed",Glyph.ADD.view());add.setOnAction(e->bedDialog(room,null));details.getChildren().add(add);
        }
    }

    public static Node roomDetails(Plan plan,Room room){
        Draft draft=room.draft();
        Floor floor=plan.floors().stream().filter(f->f.id()==draft.floor()).findFirst().orElseThrow();
        String department=plan.departments().stream().filter(d->d.id()==draft.department())
            .map(Department::name).findFirst().orElse("Unassigned department");
        Label title=label(draft.name(),"room-detail-title");
        HBox heading=new HBox(14,new VBox(4,title,label(floor.building()+" · "+floor.name()+" · "+department,"support")),badge(room.status()));
        heading.setAlignment(Pos.CENTER_LEFT);
        HBox counts=new HBox(9,roomMetric("Beds",room.beds().size()),roomMetric("Available",room.beds().stream().filter(InpatientService.Bed::assignable).count()),
            roomMetric("Occupied",room.count("OCCUPIED")),roomMetric("Cleaning",room.count("CLEANING")));
        VBox roster=new VBox(8,label("Bed roster","panel-title"));roster.getStyleClass().add("panel");
        VBox body=new VBox(14,heading,label(draft.kind()+" · "+draft.width()+" × "+draft.height()+" blocks · "+display(draft.status().name()),"record-value"),
            counts,roster);
        body.getStyleClass().add("room-detail-page");
        if(room.beds().isEmpty())roster.getChildren().add(label("No beds are assigned to this room.","empty-state"));
        for(var bed:room.beds()){
            String rate="PHP "+BigDecimal.valueOf(bed.rateCents(),2).toPlainString()+" / day";
            Region space=new Region();HBox.setHgrow(space,Priority.ALWAYS);
            HBox row=new HBox(12,new VBox(3,label("Bed "+bed.label(),"record-value"),label(rate,"support")),space,badge(bed.status()));
            row.getStyleClass().add("room-bed");row.setAlignment(Pos.CENTER_LEFT);
            roster.getChildren().add(row);
        }
        ScrollPane scroll=new ScrollPane(body);scroll.setFitToWidth(true);return scroll;
    }

    private static Node roomMetric(String title,long value){
        VBox tile=new VBox(4,label(Long.toString(value),"room-detail-value"),label(title,"support"));
        tile.getStyleClass().add("room-detail-metric");tile.setMaxWidth(Double.MAX_VALUE);HBox.setHgrow(tile,Priority.ALWAYS);
        return tile;
    }

    private void newRoom(Floor floor,int x,int y){
        if(plan.departments().isEmpty())return;
        roomDialog(null,new Draft(floor.id(),plan.departments().getFirst().id(),"","",x,y,1,1,Status.OPEN));
    }

    private void addAtFreeCell(){
        for(Floor floor:focusedFloors()){
            boolean[][] taken=new boolean[ROWS][COLUMNS];
            for(Room room:plan.rooms()){
                Draft d=room.draft();
                if(d.floor()!=floor.id())continue;
                for(int y=d.y();y<d.y()+d.height();y++)Arrays.fill(taken[y],d.x(),d.x()+d.width(),true);
            }
            for(int y=0;y<ROWS;y++)for(int x=0;x<COLUMNS;x++)if(!taken[y][x]){newRoom(floor,x,y);return;}
        }
        feedback.setText("No vacant blocks in this view. Select another floor or move a room.");
    }

    private List<Floor> focusedFloors(){
        Floor floor=focus.getValue();
        return floor==null||floor.id()==0?plan.floors():List.of(floor);
    }

    private void roomDialog(Room room,Draft d){
        Dialog<ButtonType> dialog=dialog(room==null?"Add room":"Edit room");
        ComboBox<Floor> floor=options(plan.floors(),plan.floors().stream().filter(f->f.id()==d.floor()).findFirst().orElseThrow());
        ComboBox<Department> dept=options(plan.departments(),plan.departments().stream().filter(p->p.id()==d.department()).findFirst().orElseThrow());
        TextField name=new TextField(d.name()),type=new TextField(d.kind());
        ComboBox<Status> state=options(List.of(Status.values()),d.status());
        Spinner<Integer> col=new Spinner<>(1,COLUMNS,d.x()+1),row=new Spinner<>(1,ROWS,d.y()+1);
        Spinner<Integer> width=new Spinner<>(1,COLUMNS,d.width()),height=new Spinner<>(1,ROWS,d.height());
        GridPane fields=form();fields.addRow(0,new Label("Room name"),name);fields.addRow(1,new Label("Room type"),type);
        fields.addRow(2,new Label("Floor"),floor);fields.addRow(3,new Label("Department"),dept);fields.addRow(4,new Label("Room status"),state);
        fields.addRow(5,new Label("Start column and row"),new HBox(8,col,row));
        fields.addRow(6,new Label("Width and height in blocks"),new HBox(8,width,height));
        for(Spinner<Integer> input:List.of(col,row,width,height))input.setPrefWidth(76);
        dialog.getDialogPane().setContent(fields);
        if(dialog.showAndWait().orElse(ButtonType.CANCEL)==ButtonType.OK)
            actions.save(room==null?0:room.id(),new Draft(floor.getValue().id(),dept.getValue().id(),name.getText(),type.getText(),
                col.getValue()-1,row.getValue()-1,width.getValue(),height.getValue(),state.getValue()));
    }

    private void bedDialog(Room room,InpatientService.Bed bed){
        Dialog<ButtonType> dialog=dialog(bed==null?"Add bed":"Edit bed");
        TextField label=new TextField(bed==null?"":bed.label());
        TextField rate=new TextField(bed==null?"0.00":BigDecimal.valueOf(bed.rateCents(),2).toString());
        ComboBox<BedStatus> state=options(List.of(BedStatus.values()),bed==null?BedStatus.AVAILABLE:BedStatus.valueOf(bed.status()));
        GridPane fields=form();fields.addRow(0,new Label("Bed label"),label);fields.addRow(1,new Label("Daily rate (PHP)"),rate);
        fields.addRow(2,new Label("Bed status"),state);dialog.getDialogPane().setContent(fields);
        if(dialog.showAndWait().orElse(ButtonType.CANCEL)==ButtonType.OK){
            try{actions.saveBed(room.id(),bed==null?0:bed.id(),label.getText(),new BigDecimal(rate.getText().strip()).movePointRight(2).longValueExact(),state.getValue());}
            catch(ArithmeticException|NumberFormatException invalid){feedback.setText("Enter a peso rate with at most two decimal places.");}
        }
    }

    private Dialog<ButtonType> dialog(String title){
        Dialog<ButtonType> dialog=new Dialog<>();dialog.setTitle(title);
        Window owner=getScene().getWindow();dialog.initOwner(owner);
        dialog.getDialogPane().getStylesheets().addAll(getScene().getStylesheets());
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK,ButtonType.CANCEL);
        return dialog;
    }
    private boolean confirm(String prompt){
        Alert alert=new Alert(Alert.AlertType.CONFIRMATION,prompt,ButtonType.CANCEL,ButtonType.OK);
        alert.initOwner(getScene().getWindow());alert.getDialogPane().getStylesheets().addAll(getScene().getStylesheets());
        return alert.showAndWait().orElse(ButtonType.CANCEL)==ButtonType.OK;
    }
    private static GridPane form(){GridPane fields=new GridPane();fields.setHgap(12);fields.setVgap(9);fields.setPadding(new Insets(10));return fields;}
    private static <T> ComboBox<T> options(List<T> values,T selected){ComboBox<T> box=new ComboBox<>();box.getItems().setAll(values);box.setValue(selected);return box;}
    private static Label label(String text,String style){Label label=new Label(text);label.getStyleClass().add(style);return label;}
    private static Label badge(String status){Label badge=label(display(status),"room-badge");badge.getStyleClass().add(tone(status));return badge;}
    private static String display(String status){String text=status.toLowerCase(Locale.ROOT).replace('_',' ');return Character.toUpperCase(text.charAt(0))+text.substring(1);}
    private static String tone(String status){return switch(status){
        case "OPEN","AVAILABLE" -> "room-ready";
        case "OCCUPIED" -> "room-occupied";
        case "CLEANING","RESERVED" -> "room-pending";
        case "CLOSED","OUT_OF_SERVICE","MAINTENANCE","UNAVAILABLE" -> "room-offline";
        default -> "room-restricted";
    };}
}
