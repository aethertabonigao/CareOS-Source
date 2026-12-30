package com.careos.modules.administration;

import com.careos.security.Access;
import com.careos.security.Permission;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;

import java.util.*;
import java.util.function.Consumer;

import static com.careos.modules.administration.AccessAdministration.*;
import static com.careos.security.Permission.*;

public final class PermissionChecklistView extends VBox {
    private record Group(String heading,List<Permission> permissions){
        Group(String heading,Permission... permissions){this(heading,List.of(permissions));}
    }
    private static final List<Group> GROUPS=List.of(
        new Group("Workspace and staff",DASHBOARD_VIEW,DOCTOR_DIRECTORY,WORKFORCE_VIEW,CHAT_USE,CHAT_MONITOR),
        new Group("Patient records and reception",PATIENT_VIEW,PATIENT_CREATE,PATIENT_MEMO,PATIENT_FILE_VIEW,PATIENT_FILE_UPLOAD,
            VISIT_VIEW,APPOINTMENT_BOOK,APPOINTMENT_CHANGE,QUEUE_CHECK_IN,QUEUE_CALL),
        new Group("Clinical care and diagnostics",VITALS_RECORD,CLINICAL_VIEW,CONSULTATION_SIGN,LAB_VIEW,LAB_RELEASE),
        new Group("Pharmacy and inventory",PHARMACY_VIEW,PHARMACY_DISPENSE,INVENTORY_VIEW,INVENTORY_RECEIVE,MEDICINE_IMAGE_EDIT),
        new Group("Admissions and facilities",ADMISSION_VIEW,ADMISSION_CREATE,ADMISSION_TRANSFER,ADMISSION_PREPARE,ADMISSION_DISCHARGE,
            BED_VIEW,BED_CLEAN,HOSPITAL_LAYOUT_EDIT),
        new Group("Billing and administration",BILL_VIEW,PAYMENT_RECORD,VISIT_CLOSE,ADMISSION_BILL,ADMISSION_PAYMENT,AUDIT_VIEW,ACCESS_MANAGE)
    );

    private final Checklist data;
    private final Set<Grant> selected;
    private final VBox matrix=new VBox(5);
    private final Button save=new Button("Save checklist");
    private final Label tally=new Label();

    public PermissionChecklistView(String title,Checklist data,Consumer<Set<Grant>> saveAction,Runnable reset){
        this.data=data;selected=new LinkedHashSet<>(data.selected());
        setSpacing(9);getStyleClass().add("panel");
        TextField filter=new TextField();filter.setPromptText("Filter actions");filter.setMaxWidth(330);
        filter.textProperty().addListener((o,a,b)->render(b));
        tally.getStyleClass().add("support");
        save.getStyleClass().add("primary");save.setOnAction(e->saveAction.accept(Set.copyOf(selected)));
        FlowPane tools=new FlowPane(8,8,filter,save,tally);
        if(reset!=null&&data.editable()){
            Button clear=new Button("Reset to role permissions");clear.setOnAction(e->reset.run());tools.getChildren().add(clear);
        }
        ScrollPane scroll=new ScrollPane(matrix);scroll.setFitToWidth(true);scroll.setPrefViewportHeight(440);
        getChildren().addAll(label(title,"panel-title"),label(data.hint(),"muted"),tools,scroll);
        update();
        render("");
    }

    private void render(String query){
        String needle=query.strip().toLowerCase(Locale.ROOT);
        matrix.setMaxWidth(900);
        matrix.getChildren().setAll(row("Action",Arrays.stream(Access.Scope.values()).map(scope->label(switch(scope){
            case HOSPITAL->"Hospital"; case DEPARTMENT->"Department"; case ASSIGNED->"Assigned";
            case LAB->"Lab"; case PHARMACY->"Pharmacy";
        },"eyebrow")).toList()));
        for(Group g:GROUPS){
            var matches=g.permissions().stream().filter(p->p.code().contains(needle)||title(p).toLowerCase(Locale.ROOT).contains(needle)
                ||g.heading().toLowerCase(Locale.ROOT).contains(needle)).toList();
            if(matches.isEmpty())continue;
            matrix.getChildren().add(label(g.heading(),"panel-title"));
            for(Permission p:matches)matrix.getChildren().add(row(title(p),Arrays.stream(Access.Scope.values()).map(scope->cell(p,scope)).toList()));
        }
    }

    private Node cell(Permission p,Access.Scope scope){
        if(!AccessAdministration.scopes(p).contains(scope))return label("·","muted");
        Grant value=new Grant(p.code(),scope.name());
        CheckBox check=new CheckBox();check.setSelected(selected.contains(value));
        check.setAccessibleText(title(p)+" · "+scope.name());check.setTooltip(new Tooltip(check.getAccessibleText()));
        check.setDisable(!data.editable()||p==ACCESS_MANAGE);
        check.setOnAction(e->{if(check.isSelected())selected.add(value);else selected.remove(value);update();});
        return check;
    }

    private HBox row(String title,List<? extends Node> cells){
        Label name=label(title,"record-value");name.setMinWidth(190);name.setMaxWidth(Double.MAX_VALUE);
        HBox row=new HBox(5,name);row.setPadding(new Insets(3,4,3,4));HBox.setHgrow(name,Priority.ALWAYS);
        for(Node node:cells){
            StackPane cell=new StackPane(node);cell.setMinWidth(75);cell.setPrefWidth(82);row.getChildren().add(cell);
        }
        return row;
    }

    private void update(){
        save.setDisable(!data.editable()||selected.equals(data.selected()));
        tally.setText(selected.size()+" checked");
    }

    private static String title(Permission p){
        return switch(p){
            case PATIENT_FILE_VIEW->"View and export patient files"; case PATIENT_FILE_UPLOAD->"Upload patient files";
            case DOCTOR_DIRECTORY->"View doctor directory"; case CHAT_USE->"Open staff conversations";
            case CHAT_MONITOR->"Monitor and hide messages"; case HOSPITAL_LAYOUT_EDIT->"Edit rooms and beds";
            case MEDICINE_IMAGE_EDIT->"Manage medicine images"; case ACCESS_MANAGE->"Manage accounts and access";
            case VITALS_RECORD->"Record vital signs"; case VISIT_CLOSE->"Complete visits";
            default->{String t=p.name().toLowerCase(Locale.ROOT).replace('_',' ');yield Character.toUpperCase(t.charAt(0))+t.substring(1);}
        };
    }

    private static Label label(String text,String css){Label label=new Label(text);label.getStyleClass().add(css);return label;}
}
