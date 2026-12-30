package com.careos.modules.patients;

import com.careos.design.*;
import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.*;
import static com.careos.design.RecordInspector.*;

public final class PatientChartView extends VBox {
    private final TabPane sections=new TabPane();

    public PatientChartView(PatientRecords.Chart chart,String selected,
            Function<List<Map<String,String>>,TableView<Map<String,String>>> tables,
            Consumer<String> saveMemo,Runnable refresh,LongConsumer viewBill,Node files){
        setSpacing(14);setPadding(new Insets(18,20,16,20));
        String initials=Arrays.stream(chart.name().strip().split("\\s+")).limit(2).map(x->x.substring(0,1).toUpperCase(Locale.ROOT)).reduce("",String::concat);
        Label avatar=label(initials,"chart-avatar");avatar.setMinSize(48,48);avatar.setAlignment(Pos.CENTER);
        VBox identity=new VBox(4,label(chart.name(),"title"),label(chart.mrn()+"   ·   Patient record","muted"));
        Region spacer=new Region();HBox.setHgrow(spacer,Priority.ALWAYS);
        Button reload=new Button("Refresh");reload.setOnAction(e->refresh.run());
        HBox header=new HBox(13,avatar,identity,spacer,reload);header.setAlignment(Pos.CENTER_LEFT);header.getStyleClass().add("chart-header");
        getChildren().add(header);
        sections.getStyleClass().add("chart-tabs");sections.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);VBox.setVgrow(sections,Priority.ALWAYS);
        sections.getTabs().add(new Tab("Overview",overview(chart,title->sections.getTabs().stream()
                .filter(tab->tab.getText().equals(title)).findFirst().ifPresent(tab->sections.getSelectionModel().select(tab)))));
        chart.sections().forEach((title,rows)->{
            Node body=switch(title){
                case "Memos" -> memos(rows,saveMemo);
                default -> RecordInspector.split(tables.apply(rows),title.equals("Billing")?"Invoice details":"Record details",
                    "Open detailed invoice",title.equals("Billing")?row->viewBill.accept(Long.parseLong(row.get("Visit"))):null);
            };
            sections.getTabs().add(new Tab(title,body));
        });
        if(files!=null)sections.getTabs().add(new Tab("Files",files));
        getChildren().add(sections);
        sections.getTabs().stream().filter(t->t.getText().equals(selected)).findFirst().ifPresent(t->sections.getSelectionModel().select(t));
    }

    public String selectedSection(){return sections.getSelectionModel().getSelectedItem().getText();}

    private static Node overview(PatientRecords.Chart chart,Consumer<String> open){
        FlowPane profile=new FlowPane(28,16);profile.getStyleClass().add("panel");
        String birth=chart.birthDate().format(DateTimeFormatter.ofPattern("d MMM yyyy",Locale.ENGLISH));
        int age=Period.between(chart.birthDate(),LocalDate.now()).getYears();
        profile.getChildren().addAll(fact("Medical record number",chart.mrn()),fact("Date of birth",birth+" · "+age+" years"),
                fact("Contact",chart.contact()==null||chart.contact().isBlank()?"None recorded":chart.contact()));
        if(chart.allergies()!=null)profile.getChildren().add(fact("Allergies",chart.allergies().isBlank()?"None recorded":chart.allergies()));
        VBox details=new VBox(12,label("Patient information","panel-title"),profile);
        details.setPadding(new Insets(14,2,16,0));
        TilePane recent=new TilePane(12,12);recent.setPrefColumns(2);recent.setPrefTileWidth(365);
        recent(chart,"Encounters","Latest encounter",new String[]{"Appointment","Department","Status"},open).ifPresent(recent.getChildren()::add);
        recent(chart,"Clinical notes","Latest clinical note",new String[]{"Diagnosis","Author","Recorded"},open).ifPresent(recent.getChildren()::add);
        recent(chart,"Admissions","Latest admission",new String[]{"Admitted","Status","Room"},open).ifPresent(recent.getChildren()::add);
        recent(chart,"Memos","Latest staff memo",new String[]{"Memo","Author"},open).ifPresent(recent.getChildren()::add);
        if(!recent.getChildren().isEmpty())details.getChildren().addAll(label("Recent activity","panel-title"),recent);
        ScrollPane overview=new ScrollPane(details);overview.setFitToWidth(true);return overview;
    }

    private static Optional<VBox> recent(PatientRecords.Chart chart,String section,String title,String[] fields,Consumer<String> open){
        var entries=chart.sections().getOrDefault(section,List.of());
        if(entries.isEmpty())return Optional.empty();
        Map<String,String> first=entries.getFirst();
        VBox tile=new VBox(8,label(title,"panel-title"));tile.getStyleClass().add("panel");tile.setPrefWidth(365);tile.setMaxWidth(Double.MAX_VALUE);
        for(String field:fields){
            String value=first.get(field);
            if(value!=null&&!value.isBlank())tile.getChildren().add(fact(field,value.length()>140?value.substring(0,140)+"…":value));
        }
        Button full=new Button("Open "+section.toLowerCase(Locale.ROOT));full.setOnAction(e->open.accept(section));tile.getChildren().add(full);
        return Optional.of(tile);
    }

    private static Node memos(List<Map<String,String>> rows,Consumer<String> save){
        TextArea memo=new TextArea();memo.setPromptText("Write a coordination memo for authorized staff");memo.setPrefRowCount(3);memo.setWrapText(true);
        Label length=label("0 / 2,000","support");
        Button add=new Button("Add memo");add.getStyleClass().add("primary");add.setDisable(true);
        memo.textProperty().addListener((o,a,b)->{length.setText(String.format(Locale.ROOT,"%,d / 2,000",b.length()));add.setDisable(b.isBlank()||b.length()>2000);});
        add.setOnAction(e->save.accept(memo.getText()));
        VBox list=new VBox(9);list.setPadding(new Insets(4));
        for(var row:rows){
            VBox entry=new VBox(5,label(row.get("Author"),"panel-title"),label(row.get("Recorded")+" UTC","support"),label(row.get("Memo"),"record-value"));
            entry.getStyleClass().add("panel");list.getChildren().add(entry);
        }
        if(rows.isEmpty())list.getChildren().add(label("No memos yet.","muted"));
        ScrollPane history=new ScrollPane(list);history.setFitToWidth(true);VBox.setVgrow(history,Priority.ALWAYS);
        VBox content=new VBox(9,label("Patient memos","panel-title"),label("Use memos for staff coordination. Record clinical findings through the clinical workflow.","muted"),memo,new HBox(12,add,length),history);
        content.setPadding(new Insets(14,0,0,0));return content;
    }
}
