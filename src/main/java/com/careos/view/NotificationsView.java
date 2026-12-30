package com.careos.view;

import com.careos.modules.notifications.NotificationInbox;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.function.Consumer;
import static com.careos.design.RecordInspector.label;

final class NotificationsView extends VBox {
    NotificationsView(NotificationInbox.Inbox inbox,Runnable markAll,Runnable openChat,Consumer<NotificationInbox.Notice> open){
        setSpacing(10);setMaxWidth(960);
        Button mark=new Button("Mark all as read");mark.setOnAction(e->markAll.run());mark.setDisable(inbox.summary().total()==0);
        HBox header=new HBox(10,label(inbox.summary().total()+" unread","status-chip"),mark);header.setAlignment(Pos.CENTER_LEFT);
        getChildren().add(header);
        if(openChat!=null){
            Button chat=new Button("Open staff chat");chat.setOnAction(e->openChat.run());
            getChildren().add(card("Staff chat",inbox.summary().chat()+" unread messages",inbox.summary().chat()>0,chat));
        }
        if(inbox.notices().isEmpty())getChildren().add(label("No account or visit notifications yet.","empty-state"));
        for(var notice:inbox.notices()){
            Button detail=new Button("Open");detail.setOnAction(e->open.accept(notice));
            getChildren().add(card(notice.title(),notice.detail()+"  ·  "+localTime(notice.time()),notice.unread(),detail));
        }
    }

    private static HBox card(String title,String detail,boolean unread,Button action){
        VBox text=new VBox(4,label(title,"panel-title"),label(detail,"support"));
        HBox.setHgrow(text,Priority.ALWAYS);
        HBox row=new HBox(12,text);
        if(unread)row.getChildren().add(label("New","status-chip"));
        row.getChildren().add(action);row.getStyleClass().add("notice-card");row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private static String localTime(String utc){
        return DateTimeFormatter.ofPattern("MMM d · HH:mm").withZone(ZoneId.systemDefault()).format(Instant.parse(utc.replace(' ','T')+"Z"));
    }
}
