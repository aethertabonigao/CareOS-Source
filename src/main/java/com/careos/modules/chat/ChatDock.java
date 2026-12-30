package com.careos.modules.chat;

import com.careos.design.AvatarView;
import com.careos.design.Glyph;
import com.careos.modules.files.LocalFiles;
import com.careos.remote.Workspace;
import com.careos.security.Session;
import javafx.animation.*;
import javafx.geometry.*;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.image.Image;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import javafx.util.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BiConsumer;

/** Collapsible staff-room panel layered above the current worksheet. */
public final class ChatDock extends VBox {
    private final Workspace.Chat gateway;
    private final Session session;
    private final Executor executor;
    private final BiConsumer<Long,Long> seen;
    private final VBox panel=new VBox(9),messages=new VBox(7);
    private final TextArea compose=new TextArea();
    private final ScrollPane transcript=new ScrollPane(messages);
    private final Label status=new Label(),workspace=new Label();
    private final Label activeTitle=new Label("Staff channel"),composeContext=new Label();
    private final Button send=new Button("Send"),toggle=new Button();
    private final Button attach=new Button("Attach"),older=new Button("Load older");
    private final MenuItem pin=new MenuItem(),mute=new MenuItem();
    private final MenuButton details=new MenuButton("Conversation");
    private final TextField find=new TextField();
    private final HBox context=new HBox(7);
    private final ListView<StaffChat.Conversation> channels=new ListView<>();
    private final CheckBox monitor=new CheckBox("Monitor");
    private final Timeline polling;
    private final PauseTransition findDelay=new PauseTransition(Duration.millis(260));
    private boolean busy,disposed,stickToBottom=true,updatingChannels;
    private long channel=1;
    private StaffChat.Message replying,editing;
    private LocalFiles.Payload attachment;
    private List<StaffChat.Message> earlier=List.of();
    private boolean hasEarlier;
    private String shownQuery="";
    private final Map<Long,String> drafts=new HashMap<>();
    private List<StaffChat.Message> last=List.of();
    private record AvatarKey(long employee,String revision){}
    private final Map<AvatarKey,Image> portraits=new LinkedHashMap<>(160,.75f,true);
    private final Map<AvatarKey,List<AvatarView>> waitingAvatars=new LinkedHashMap<>();
    private boolean loadingAvatars;

    public ChatDock(Workspace.Chat gateway,Session session,Executor executor,BiConsumer<Long,Long> seen,boolean canMonitor){
        this.gateway=gateway;this.session=session;this.executor=executor;this.seen=seen;
        setAlignment(Pos.BOTTOM_RIGHT);setSpacing(8);setMaxSize(Region.USE_PREF_SIZE,Region.USE_PREF_SIZE);setPickOnBounds(false);
        panel.getStyleClass().add("chat-panel");panel.setPrefWidth(620);panel.setPadding(new Insets(14));
        VBox heading=new VBox(3,label("Staff conversations","panel-title"),workspace);workspace.getStyleClass().add("support");workspace.setText("Direct messages and groups");
        Region spacer=new Region();HBox.setHgrow(spacer,Priority.ALWAYS);
        Button expand=new Button("Expand"),close=new Button("Close");
        expand.setOnAction(e->{
            boolean wide=expand.getText().equals("Expand");
            panel.setPrefWidth(wide?Math.min(910,getScene().getWidth()-52):620);
            transcript.setPrefViewportHeight(wide?Math.min(480,getScene().getHeight()-300):292);
            expand.setText(wide?"Compact":"Expand");
        });
        close.setOnAction(e->setOpen(false));
        HBox header=new HBox(8,heading,spacer);header.setAlignment(Pos.CENTER_LEFT);
        if(canMonitor)header.getChildren().add(monitor);
        header.getChildren().addAll(expand,close);
        monitor.selectedProperty().addListener((o,a,b)->{switchChannel(1);resetConversation();updateSend();refresh();});
        channels.setAccessibleText("Conversations");channels.getStyleClass().add("chat-channel-list");
        channels.setMinWidth(157);channels.setPrefWidth(177);
        channels.getSelectionModel().selectedItemProperty().addListener((o,a,b)->{if(!updatingChannels&&b!=null){switchChannel(b.id());refresh();}});
        channels.setCellFactory(list->new ListCell<>(){
            @Override protected void updateItem(StaffChat.Conversation item,boolean empty){
                super.updateItem(item,empty);
                if(empty||item==null){setGraphic(null);setText(null);setAccessibleText(null);return;}
                String kind=switch(item.kind()){case "DIRECT"->"Direct message";case "GROUP"->"Group";default->"Staff channel";};
                String detail=kind+(item.pinned()?" · Pinned":"")+(item.muted()?" · Muted":"")+(item.unread()==0?"":" · "+item.unread()+" unread");
                Label name=label(item.title(),"record-value");name.setMaxWidth(151);name.setWrapText(false);
                if(item.unread()>0)name.getStyleClass().add("chat-unread");
                setGraphic(new VBox(3,name,label(detail,"support")));setAccessibleText(item.title()+", "+detail);
            }
        });
        MenuButton create=new MenuButton("New",Glyph.ADD.view());
        MenuItem direct=new MenuItem("Direct message"),group=new MenuItem("Group chat");
        direct.setOnAction(e->create(true));group.setOnAction(e->create(false));create.getItems().addAll(direct,group);
        create.disableProperty().bind(monitor.selectedProperty());
        transcript.setFitToWidth(true);transcript.setPrefViewportHeight(292);messages.setPadding(new Insets(5));
        find.setPromptText("Find messages or files");find.setAccessibleText("Find in conversation");
        find.textProperty().addListener((o,a,b)->findDelay.playFromStart());findDelay.setOnFinished(e->refresh());
        Button clear=new Button("Clear");clear.disableProperty().bind(find.textProperty().isEmpty());
        clear.setOnAction(e->find.clear());HBox.setHgrow(find,Priority.ALWAYS);
        MenuItem people=new MenuItem("View members");people.setOnAction(e->showMembers());
        details.getItems().addAll(pin,mute,people);
        activeTitle.getStyleClass().add("panel-title");
        HBox.setHgrow(activeTitle,Priority.ALWAYS);activeTitle.setMaxWidth(Double.MAX_VALUE);
        HBox conversationHeader=new HBox(8,activeTitle,details);conversationHeader.setAlignment(Pos.CENTER_LEFT);
        older.setOnAction(e->loadOlder());
        compose.setPromptText("Message staff…");compose.setWrapText(true);compose.setPrefRowCount(2);compose.setMinWidth(85);
        compose.setOnKeyPressed(e->{if(e.isControlDown()&&e.getCode()==KeyCode.ENTER){post();e.consume();}});
        compose.textProperty().addListener((o,a,b)->updateSend());
        send.setMinWidth(66);send.getStyleClass().add("primary");send.setOnAction(e->post());updateSend();
        status.getStyleClass().add("support");status.setWrapText(true);
        attach.setMinWidth(Region.USE_PREF_SIZE);attach.setOnAction(e->chooseAttachment());
        Button cancel=new Button("Clear");cancel.setOnAction(e->clearContext(true));
        composeContext.setWrapText(true);HBox.setHgrow(composeContext,Priority.ALWAYS);
        context.getStyleClass().add("chat-compose-context");context.setAlignment(Pos.CENTER_LEFT);
        context.getChildren().addAll(composeContext,cancel);context.setVisible(false);context.managedProperty().bind(context.visibleProperty());
        HBox composer=new HBox(8,attach,compose,send);HBox.setHgrow(compose,Priority.ALWAYS);composer.setAlignment(Pos.BOTTOM_CENTER);
        create.setMaxWidth(Double.MAX_VALUE);
        VBox rail=new VBox(6,create,channels),conversation=new VBox(8,conversationHeader,new HBox(6,find,clear),transcript,context,composer,status);
        VBox.setVgrow(channels,Priority.ALWAYS);HBox.setHgrow(conversation,Priority.ALWAYS);
        panel.getChildren().addAll(header,label("Authorized moderators can monitor conversations. Keep patient details in the chart.","support"),
            new HBox(11,rail,conversation));
        toggle.getStyleClass().add("chat-launcher");toggle.setId("chat-launcher");toggle.setGraphic(Glyph.CHAT.view());
        toggle.setAccessibleText("Open staff chat");toggle.setTooltip(new Tooltip("Open staff chat"));toggle.setOnAction(e->setOpen(!panel.isVisible()));
        panel.setVisible(false);panel.setManaged(false);getChildren().addAll(panel,toggle);
        polling=new Timeline(new KeyFrame(Duration.seconds(3),e->refresh()));polling.setCycleCount(Animation.INDEFINITE);
    }

    public void setOpen(boolean open){
        panel.setVisible(open);panel.setManaged(open);toggle.setAccessibleText(open?"Close staff chat":"Open staff chat");
        toggle.setTooltip(new Tooltip(toggle.getAccessibleText()));
        if(open){stickToBottom=true;refresh();polling.play();}else polling.stop();
    }
    public void dispose(){disposed=true;polling.stop();findDelay.stop();portraits.clear();waitingAvatars.clear();}

    public void refresh(){
        if(!panel.isVisible()||busy||disposed)return;
        boolean reviewing=monitor.isSelected();long request=channel;
        String query=find.getText().strip();
        submit(()->{
            var feed=gateway.feed(session,request,reviewing);
            return query.isBlank()?feed:new StaffChat.Feed(feed.conversations(),request,gateway.findMessages(session,request,query,0,reviewing));
        },feed->{
            if(!panel.isVisible())return;
            if(reviewing!=monitor.isSelected()||request!=channel||!query.equals(find.getText().strip())){refresh();return;}
            updatingChannels=true;
            if(!channels.getItems().equals(feed.conversations()))channels.getItems().setAll(feed.conversations());
            feed.conversations().stream().filter(item->item.id()==channel).findFirst().ifPresent(item->{
                channels.getSelectionModel().select(item);activeTitle.setText(item.title());
                details.setDisable(reviewing);
                pin.setText(item.pinned()?"Unpin":"Pin to top");pin.setOnAction(e->flag(true,!item.pinned()));
                mute.setText(item.muted()?"Unmute notifications":"Mute notifications");mute.setOnAction(e->flag(false,!item.muted()));
            });
            updatingChannels=false;
            var data=feed.messages();
            boolean changedQuery=!shownQuery.equals(query);
            if(changedQuery){earlier=List.of();hasEarlier=data.size()==100;shownQuery=query;}
            if(!data.equals(last)||messages.getChildren().isEmpty()||changedQuery){
                if(earlier.isEmpty())hasEarlier=data.size()==100;
                else if(!last.isEmpty()&&!data.isEmpty()){
                    long first=Long.parseLong(data.getFirst().id());
                    var history=new LinkedHashMap<String,StaffChat.Message>();
                    earlier.forEach(message->history.put(message.id(),message));
                    last.stream().filter(message->Long.parseLong(message.id())<first).forEach(message->history.put(message.id(),message));
                    earlier=List.copyOf(history.values());
                }
                last=data;renderPage();
            }
            if(!reviewing&&query.isBlank()&&!data.isEmpty()&&feed.conversations().stream().anyMatch(item->item.id()==request&&item.unread()>0))
                seen.accept(request,Long.parseLong(data.getLast().id()));
            if(!query.isBlank())status.setText(data.size()+(data.size()==100?"+":"")+" matching messages");
            else if(reviewing)status.setText("Monitor view includes hidden messages.");
            loadAvatars();
        });
    }

    private void switchChannel(long next){
        if(next==channel)return;
        if(editing==null)drafts.put(channel,compose.getText());
        channel=next;resetConversation();
    }

    private void resetConversation(){
        clearContext(false);
        compose.setText(drafts.getOrDefault(channel,""));
        find.clear();shownQuery="";last=List.of();earlier=List.of();hasEarlier=false;
        messages.getChildren().clear();waitingAvatars.clear();stickToBottom=true;
        status.setText("Ctrl+Enter to send");
    }

    private void create(boolean direct){
        submit(()->gateway.contacts(session),contacts->{
            Dialog<ButtonType> dialog=new Dialog<>();dialog.setTitle(direct?"New direct message":"New group chat");
            dialog.initOwner(getScene().getWindow());dialog.getDialogPane().getStylesheets().addAll(getScene().getStylesheets());
            TextField title=new TextField();title.setPromptText("Group name");
            ListView<StaffChat.Contact> choices=new ListView<>();choices.getItems().setAll(contacts);
            choices.getSelectionModel().setSelectionMode(direct?SelectionMode.SINGLE:SelectionMode.MULTIPLE);
            choices.setPrefSize(345,210);choices.setPlaceholder(new Label("No other staff have chat access."));
            VBox fields=new VBox(9,new Label(direct?"Select a coworker":"Select coworkers (Ctrl or Shift for multiple)"),choices);
            if(!direct)fields.getChildren().addFirst(title);
            dialog.getDialogPane().setContent(fields);dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK,ButtonType.CANCEL);
            dialog.getDialogPane().lookupButton(ButtonType.OK).disableProperty().bind(
                javafx.beans.binding.Bindings.isEmpty(choices.getSelectionModel().getSelectedItems())
                    .or(direct?new javafx.beans.property.SimpleBooleanProperty(false):title.textProperty().isEmpty()));
            if(dialog.showAndWait().orElse(ButtonType.CANCEL)!=ButtonType.OK)return;
            Set<Long> members=new HashSet<>();
            choices.getSelectionModel().getSelectedItems().forEach(contact->members.add(contact.id()));
            String name=title.getText();
            submit(()->gateway.create(session,name,members,direct),id->{switchChannel(id);refresh();});
        });
    }

    private void flag(boolean pinned,boolean enabled){
        long target=channel;
        submit(()->{gateway.setConversationFlag(session,target,pinned,enabled);return true;},ok->refresh());
    }

    private void showMembers(){
        long target=channel;
        submit(()->gateway.members(session,target),members->{
            ListView<String> list=new ListView<>();list.getItems().setAll(members);list.setPrefSize(320,195);
            Dialog<Void> dialog=new Dialog<>();dialog.setTitle("Conversation members");dialog.initOwner(getScene().getWindow());
            dialog.getDialogPane().getStylesheets().addAll(getScene().getStylesheets());
            dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);dialog.getDialogPane().setContent(list);dialog.show();
        });
    }

    private void loadOlder(){
        var displayed=earlier.isEmpty()?last:earlier;
        if(displayed.isEmpty())return;
        long target=channel,before=Long.parseLong(displayed.getFirst().id());
        String term=find.getText().strip();boolean reviewing=monitor.isSelected();
        submit(()->gateway.findMessages(session,target,term,before,reviewing),rows->{
            if(target!=channel||!term.equals(find.getText().strip())||reviewing!=monitor.isSelected())return;
            List<StaffChat.Message> combined=new ArrayList<>(rows);combined.addAll(earlier);
            earlier=List.copyOf(combined);hasEarlier=rows.size()==100;renderPage();
        });
    }

    private void renderPage(){
        var displayed=new ArrayList<>(earlier);displayed.addAll(last);render(displayed);
    }

    private void render(List<StaffChat.Message> rows){
        boolean bottom=stickToBottom||transcript.getVvalue()>.92;stickToBottom=false;
        messages.getChildren().clear();
        waitingAvatars.clear();
        if(hasEarlier)messages.getChildren().add(older);
        if(rows.isEmpty())messages.getChildren().add(label(shownQuery.isBlank()?"No messages yet.":"No matching messages.","muted"));
        for(StaffChat.Message message:rows){
            String name=message.author()+(message.hidden()?" · Hidden":"");
            VBox bubble=new VBox(5);bubble.getStyleClass().add("chat-message");
            if(message.mine())bubble.getStyleClass().add("chat-mine");
            AvatarView avatar=new AvatarView(28);avatar.getStyleClass().add("chat-avatar");avatar.identity(message.author(),"Mint");
            if(message.avatarRevision()!=null){
                AvatarKey key=new AvatarKey(message.authorId(),message.avatarRevision());
                Image image=portraits.get(key);
                if(image!=null)avatar.photo(image);
                else waitingAvatars.computeIfAbsent(key,ignored->new ArrayList<>()).add(avatar);
            }
            HBox meta=new HBox(7,avatar,label(name,"record-value"),label(time(message.time())+(message.edited()?" · Edited":""),"support"));
            meta.setAlignment(Pos.CENTER_LEFT);bubble.getChildren().add(meta);
            if(message.replyAuthor()!=null)bubble.getChildren().add(label(message.replyAuthor()+" · "+excerpt(message.replyBody()),"chat-quote"));
            bubble.getChildren().add(label(message.body(),"record-value"));
            if(message.attachment()!=null){
                if(monitor.isSelected())bubble.getChildren().add(label("Attachment · "+message.attachment(),"support"));
                else{
                    Button file=new Button("Save "+message.attachment());file.setWrapText(true);file.setOnAction(e->download(message));
                    bubble.getChildren().add(file);
                }
            }
            if(monitor.isSelected()&&!message.hidden()){
                Button hide=new Button("Hide message");hide.setOnAction(e->{
                    Alert confirm=new Alert(Alert.AlertType.CONFIRMATION,"Remove this message from the staff view and keep it for monitor review?",ButtonType.CANCEL,ButtonType.OK);
                    if(getScene()!=null)confirm.initOwner(getScene().getWindow());
                    if(confirm.showAndWait().orElse(ButtonType.CANCEL)==ButtonType.OK)submit(()->{gateway.hide(session,message.id());return true;},
                        r->refreshMessage(channel,message));
                });bubble.getChildren().add(hide);
            }else if(!monitor.isSelected()){
                long target=channel,id=Long.parseLong(message.id());
                MenuButton actions=new MenuButton("Actions");actions.getStyleClass().add("chat-action");
                MenuItem reply=new MenuItem("Reply");reply.setOnAction(e->startReply(message));actions.getItems().add(reply);
                if(message.mine()){
                    MenuItem edit=new MenuItem("Edit");edit.setOnAction(e->startEdit(message));actions.getItems().add(edit);
                }
                FlowPane quick=new FlowPane(5,5);quick.getChildren().add(actions);
                for(String reaction:List.of("Like","Thanks","Seen")){
                    boolean selected=message.myReactions().contains(reaction);
                    var change=(Runnable)()->submit(()->{gateway.react(session,target,id,reaction,!selected);return true;},
                        ok->refreshMessage(target,message));
                    MenuItem item=new MenuItem((selected?"Remove ":"")+reaction);item.setOnAction(e->change.run());actions.getItems().add(item);
                    if(message.reactions().containsKey(reaction)){
                        Button count=new Button(reaction+" "+message.reactions().get(reaction));
                        count.getStyleClass().add(selected?"chat-reaction-active":"chat-action");
                        count.setOnAction(e->change.run());quick.getChildren().add(count);
                    }
                }
                bubble.getChildren().add(quick);
            }
            messages.getChildren().add(bubble);
        }
        if(bottom)javafx.application.Platform.runLater(()->transcript.setVvalue(1));
        loadAvatars();
    }

    private void loadAvatars(){
        if(loadingAvatars||waitingAvatars.isEmpty()||disposed||!panel.isVisible())return;
        var authors=new LinkedHashSet<Long>();
        waitingAvatars.keySet().stream().map(AvatarKey::employee).distinct().limit(100).forEach(authors::add);
        long target=channel;boolean reviewing=monitor.isSelected();loadingAvatars=true;
        CompletableFuture.supplyAsync(()->gateway.avatars(session,target,reviewing,authors),executor)
            .whenComplete((photos,error)->javafx.application.Platform.runLater(()->{
                loadingAvatars=false;
                if(disposed||error!=null||target!=channel||reviewing!=monitor.isSelected())return;
                for(var photo:photos){
                    AvatarKey key=new AvatarKey(photo.employee(),photo.revision());
                    Image image=AvatarView.decode(photo.image());
                    if(image==null||image.isError())continue;
                    portraits.put(key,image);
                    var waiting=waitingAvatars.remove(key);
                    if(waiting!=null)waiting.forEach(avatar->avatar.photo(image));
                }
                while(portraits.size()>160)portraits.remove(portraits.keySet().iterator().next());
            }));
    }

    private void refreshMessage(long target,StaffChat.Message message){
        if(target==channel&&earlier.contains(message)){
            long id=Long.parseLong(message.id());
            boolean reviewing=monitor.isSelected();
            submit(()->gateway.findMessages(session,target,"",id+1,reviewing),records->{
                if(target!=channel)return;
                var updated=records.stream().filter(candidate->candidate.id().equals(message.id())).findFirst();
                earlier=earlier.stream().flatMap(old->old.id().equals(message.id())?updated.stream():java.util.stream.Stream.of(old)).toList();
                renderPage();
                refresh();
            });
        }else refresh();
    }

    private void post(){
        if(send.isDisabled())return;
        String text=compose.getText();
        long destination=channel;
        StaffChat.Message edit=editing;
        Long reply=replying==null?null:Long.valueOf(replying.id());
        LocalFiles.Payload file=attachment;
        submit(()->{
            if(edit!=null)gateway.edit(session,destination,Long.parseLong(edit.id()),text);
            else gateway.post(session,destination,text,reply,file);
            return true;
        },sent->{
            if(destination==channel&&compose.getText().equals(text))compose.clear();
            else drafts.remove(destination,text);
            if(destination==channel){
                clearContext(false);drafts.remove(destination);
                if(edit!=null&&compose.getText().isEmpty())compose.setText(draftBeforeEdit);
                if(!find.getText().isBlank())find.clear();
                stickToBottom=edit==null;
            }
            if(edit!=null)refreshMessage(destination,edit);else refresh();
        });
    }

    private String draftBeforeEdit="";

    private void startReply(StaffChat.Message message){
        if(editing!=null)clearContext(true);
        replying=message;updateSend();compose.requestFocus();
    }

    private void startEdit(StaffChat.Message message){
        if(editing==null)draftBeforeEdit=compose.getText();
        replying=null;attachment=null;editing=message;compose.setText(message.body());updateSend();
        compose.requestFocus();compose.positionCaret(compose.getLength());
    }

    private void clearContext(boolean restoreDraft){
        if(restoreDraft&&editing!=null)compose.setText(draftBeforeEdit);
        editing=null;replying=null;attachment=null;updateSend();
    }

    private void chooseAttachment(){
        if(busy)return;
        FileChooser chooser=new FileChooser();chooser.setTitle("Attach to conversation");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PDF, images and text","*.pdf","*.png","*.jpg","*.jpeg","*.txt"));
        var selected=chooser.showOpenDialog(getScene().getWindow());
        if(selected==null)return;
        long destination=channel;
        submit(()->LocalFiles.read(selected.toPath(),false),file->{
            if(channel==destination&&!monitor.isSelected()){attachment=file;updateSend();}
        });
    }

    private void download(StaffChat.Message message){
        if(busy)return;
        FileChooser chooser=new FileChooser();chooser.setTitle("Save attachment");chooser.setInitialFileName(message.attachment());
        var selected=chooser.showSaveDialog(getScene().getWindow());if(selected==null)return;
        long destination=channel;
        submit(()->{var file=gateway.attachment(session,destination,Long.parseLong(message.id()));LocalFiles.save(selected.toPath(),file.bytes());return file.name();},
            name->status.setText("Saved "+name));
    }

    private void updateSend(){
        compose.setDisable(monitor.isSelected());
        attach.setDisable(busy||monitor.isSelected()||editing!=null);
        send.setText(editing==null?"Send":"Save edit");
        send.setDisable(busy||monitor.isSelected()||(compose.getText().isBlank()&&attachment==null)||compose.getText().length()>1000);
        String text=editing!=null?"Editing message":replying!=null?"Replying to "+replying.author()+" · "+excerpt(replying.body()):"";
        if(attachment!=null)text+=(text.isEmpty()?"":"\n")+"Attachment · "+attachment.name();
        composeContext.setText(text);context.setVisible(!text.isEmpty());
    }

    private static String excerpt(String text){String line=text.replaceAll("\\s+"," ");return line.length()>90?line.substring(0,87)+"…":line;}

    private <T> void submit(Callable<T> call,java.util.function.Consumer<T> success){
        if(busy||disposed)return;busy=true;updateSend();
        CompletableFuture.supplyAsync(()->{try{return call.call();}catch(Exception error){throw new CompletionException(error);}},executor).whenComplete((value,error)->javafx.application.Platform.runLater(()->{
            busy=false;if(disposed)return;updateSend();
            if(error==null)success.accept(value);
            else status.setText(error.getCause()==null?"Chat operation failed.":error.getCause().getMessage());
        }));
    }
    private static String time(String stamp){
        try{return DateTimeFormatter.ofPattern("MMM d · HH:mm").withZone(ZoneId.systemDefault()).format(Instant.parse(stamp.replace(' ','T')+(stamp.contains(" ")?"Z":"")));}
        catch(Exception error){return stamp;}
    }
    private static Label label(String text,String style){Label label=new Label(text);label.getStyleClass().add(style);label.setWrapText(true);return label;}
}
