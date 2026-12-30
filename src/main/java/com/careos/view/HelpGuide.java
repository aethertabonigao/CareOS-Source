package com.careos.view;

import com.careos.design.Glyph;
import com.careos.security.Permission;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import static com.careos.design.RecordInspector.label;
import static com.careos.security.Permission.*;

final class HelpGuide extends HBox {
    HelpGuide(boolean signedIn,Set<Permission> permissions){
        var topics=new LinkedHashMap<String,List<String>>();
        topics.put("Getting started",List.of(
            "Open CareOS.exe from the extracted Windows folder.",
            "Sign in with your assigned staff username or email and password. If a database password field appears, enter the Supabase password supplied by your CareOS administrator.",
            "If you need an account, choose Request an employee account. Sign in after an administrator approves the request."));
        if(signedIn){
            topics.put("Find your way",List.of(
                "Open Main Dashboard from the sidebar or click the CareOS logo.",
                "Press Ctrl+K to find a patient, doctor, or page. Use the arrow keys and Enter to open a result.",
                "Use Open tabs to return to a record, F5 to refresh the active tab, or F1 to open Help."));
            if(permissions.contains(PATIENT_VIEW))topics.put("Patient records",List.of(
                "Open Patient directory and search by name or medical record number.",
                "Select a patient with one click. Double-click their row or press Enter to open the chart.",
                "Use Memos for staff notes and Files for patient attachments when those actions are available."));
            if(permissions.contains(DOCTOR_DIRECTORY))topics.put("Doctor profiles",List.of(
                "Open Doctor directory and double-click a physician, or find them with Ctrl+K.",
                "The profile opens in a workspace tab. Appointment visibility and editing depend on your access."));
            if(permissions.contains(PHARMACY_VIEW)||permissions.contains(INVENTORY_VIEW))topics.put("Pharmacy and stock",List.of(
                "Open Pharmacy to review prescriptions or Inventory to find a medicine batch.",
                "Select a row to preview it. Double-click or press Enter to open the medicine tab.",
                "Authorized inventory staff can receive stock and manage the medicine image from the batch tab."));
            if(permissions.contains(BED_VIEW))topics.put("Hospital building",List.of(
                "Open Hospital building. Click a room block to preview its status. Double-click the room to open its bed roster in a tab.",
                "If you manage floor plans, switch to Edit layout to move rooms or make changes."));
            if(permissions.contains(CHAT_USE))topics.put("Staff chat",List.of(
                "Open the chat bubble at the lower right. Select a channel or choose New for a direct message or group.",
                "Use Actions on a message to reply, react, or edit a message you sent. Use Attach to share a file.",
                "Use the Conversation menu to pin or mute a conversation. Keep patient details in their chart."));
            topics.put("Personalize CareOS",List.of(
                "In Settings → Appearance, use Enable animations to control motion in CareOS.",
                "In Settings → Profile, choose a photo or use your initials and avatar color.",
                "Open the bell for workspace alerts. Right-click it to change the notification sound setting."));
        }
        ListView<String> list=new ListView<>();list.getItems().setAll(topics.keySet());
        list.setPrefWidth(176);list.setMinWidth(176);list.setAccessibleText("Help topics");
        VBox detail=new VBox(11);detail.getStyleClass().add("help-topic");detail.setPadding(new Insets(6,13,6,7));
        ScrollPane scroll=new ScrollPane(detail);scroll.setFitToWidth(true);scroll.setPrefViewportWidth(430);scroll.setPrefViewportHeight(300);
        HBox.setHgrow(scroll,Priority.ALWAYS);
        list.getSelectionModel().selectedItemProperty().addListener((o,a,topic)->{
            if(topic==null)return;
            detail.getChildren().setAll(new HBox(9,Glyph.HELP.view(),label(topic,"panel-title")));
            int index=1;
            for(String step:topics.get(topic)){
                Label number=label(Integer.toString(index++),"help-number");
                Label instruction=label(step,"help-step");instruction.setMaxWidth(Double.MAX_VALUE);HBox.setHgrow(instruction,Priority.ALWAYS);
                var row=new HBox(10,number,instruction);row.setAlignment(Pos.TOP_LEFT);detail.getChildren().add(row);
            }
            scroll.setVvalue(0);
        });
        list.getSelectionModel().selectFirst();
        setSpacing(14);getChildren().addAll(list,scroll);
    }
}
