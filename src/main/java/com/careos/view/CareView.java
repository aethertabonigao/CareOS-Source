package com.careos.view;

import com.careos.app.LocalWorkspace;
import com.careos.model.*;
import com.careos.security.*;
import com.careos.design.*;
import com.careos.modules.dashboard.*;
import com.careos.modules.administration.*;
import com.careos.modules.inpatient.*;
import com.careos.modules.patients.*;
import com.careos.modules.pharmacy.InventoryService;
import com.careos.modules.files.LocalFiles;
import com.careos.modules.chat.*;
import com.careos.modules.notifications.NotificationInbox;
import static com.careos.security.Permission.*;
import java.time.format.DateTimeFormatter;
import com.careos.service.CareService;
import javafx.animation.*;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.collections.FXCollections;
import javafx.geometry.*;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import javafx.stage.Screen;
import javafx.stage.FileChooser;
import javafx.util.Duration;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

/** Java-built views: CSS is optional, no FXML or web frontend. */
public final class CareView implements AutoCloseable {
    private final Stage stage;
    private final com.careos.remote.Workspace.Accounts auth;
    private final com.careos.remote.Workspace.Care service;
    private final com.careos.remote.Workspace.Dashboard metrics;
    private final com.careos.remote.Workspace.Administration administration;
    private final com.careos.remote.Workspace.Inpatient inpatient;
    private final com.careos.remote.Workspace.Preferences preferences;
    private final com.careos.remote.Workspace.Charts charts;
    private final com.careos.remote.Workspace.Inventory inventory;
    private final com.careos.remote.Workspace.Profiles profiles;
    private final com.careos.remote.Workspace.Chat staffChat;
    private final com.careos.remote.Workspace.Registration registrations;
    private final com.careos.remote.Workspace.Notifications notifications;
    private final com.careos.remote.Workspace.Layout hospitalLayout;
    private final com.careos.remote.Workspace.Files patientFiles;
    private final com.careos.remote.Workspace.Doctors doctors;
    private List<HospitalLayout.Branch> branches=List.of();
    private HospitalLayout.Branch branch;
    private long selectedRoom;
    private long focusedHospitalFloor;
    private boolean editingLayout;
    private EmployeeProfiles.Profile profile;
    private AvatarView profileAvatar;
    private MenuButton profileButton;
    private Button notificationButton;
    private final Timeline notificationPoll=new Timeline(new KeyFrame(Duration.seconds(2),event->refreshNotificationBadge()));
    private boolean checkingNotifications;
    private boolean notificationSound=true;
    private NotificationInbox.Summary notificationBaseline;
    private VBox notificationToast;
    private final PauseTransition toastTimeout=new PauseTransition(Duration.seconds(5));
    private final ExecutorService liveWorker=Executors.newFixedThreadPool(2,job->{Thread t=new Thread(job,"careos-live");t.setDaemon(true);return t;});
    private ChatDock chat;
    private final TabPane workspace=new TabPane();
    private final Tab home=new Tab("Workspace");
    private final Tab overview=new Tab(WorkspaceNav.DASHBOARD);
    private Tab pageHost=home;
    private String activeRoute=WorkspaceNav.DASHBOARD;
    private LocalDate visitDate;
    private String visitDepartment;
    private final LaunchScreen launch=new LaunchScreen();
    private final Label breadcrumb=new Label();
    private final Map<Long,Tab> recordTabs=new HashMap<>();
    private final Map<Long,Tab> doctorTabs=new HashMap<>();
    private record DoctorRecord(long id) {}
    private final Map<MedicineRecord,Tab> medicineTabs=new HashMap<>();
    private record MedicineRecord(String batch,long prescription) {}
    private record RoomRecord(long branch,long room) {}
    private final Map<RoomRecord,Tab> roomTabs=new HashMap<>();
    private final Map<String,Set<String>> favorites=new HashMap<>();
    private final Map<String,List<String>> recent=new HashMap<>();
    private WorkspaceNav navigation;
    private Stage publicQueue;
    private Set<Permission> permissions=Set.of();
    private int range=7;
    private boolean billingView;
    private boolean reducedMotion;
    private boolean compactNav;
    private final ExecutorService worker=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"careos-database");t.setDaemon(true);return t;});
    private final BorderPane root=new BorderPane();
    private final StackPane desktop=new StackPane(root);
    private final Label status=new Label("Starting CareOS…");
    private final ProgressIndicator progress=new ProgressIndicator();
    private final PauseTransition idle=new PauseTransition(Duration.minutes(15));
    private Session session;
    private VBox content;
    private boolean dark=true;
    private boolean busy;
    private WorkspaceSearch searchOverlay;
    private Dialog<Void> helpDialog;
    private LocalWorkspace localWorkspace;
    private final BooleanProperty databasePasswordNeeded=new SimpleBooleanProperty();
    private long selectedVisit;
    private Long selectedRegistration;
    public CareView(Stage stage,com.careos.remote.Workspace.Accounts auth,com.careos.remote.Workspace.Care service,com.careos.remote.Workspace.Dashboard metrics,com.careos.remote.Workspace.Administration administration,com.careos.remote.Workspace.Inpatient inpatient,com.careos.remote.Workspace.Preferences preferences,com.careos.remote.Workspace.Charts charts,com.careos.remote.Workspace.Inventory inventory,com.careos.remote.Workspace.Profiles profiles,com.careos.remote.Workspace.Chat staffChat,com.careos.remote.Workspace.Registration registrations,com.careos.remote.Workspace.Notifications notifications,
                    com.careos.remote.Workspace.Layout hospitalLayout,com.careos.remote.Workspace.Files patientFiles,com.careos.remote.Workspace.Doctors doctors){
        this.stage=stage;this.auth=auth;this.service=service;this.metrics=metrics;this.administration=administration;this.inpatient=inpatient;this.preferences=preferences;this.charts=charts;this.inventory=inventory;this.profiles=profiles;this.staffChat=staffChat;this.registrations=registrations;this.notifications=notifications;
        this.hospitalLayout=hospitalLayout;this.patientFiles=patientFiles;this.doctors=doctors;
        home.setClosable(false);overview.setClosable(false);overview.setGraphic(Glyph.HOME.view());workspace.getTabs().add(overview);
        workspace.getStyleClass().add("workspace-tabs");
        notificationPoll.setCycleCount(Animation.INDEFINITE);
        workspace.getSelectionModel().selectedItemProperty().addListener((o,old,tab)->{
            if(tab==overview)breadcrumb.setText(WorkspaceNav.DASHBOARD);
            else if(tab==home)breadcrumb.setText(moduleBreadcrumb(activeRoute));
            else if(tab!=null&&tab.getUserData() instanceof MedicineRecord record)
                breadcrumb.setText((record.batch()==null?"Pharmacy":"Inventory")+"  /  "+tab.getText());
            else if(tab!=null&&tab.getUserData() instanceof RoomRecord)
                breadcrumb.setText("Hospital building  /  "+tab.getText());
            else if(tab!=null&&tab.getUserData() instanceof DoctorRecord)
                breadcrumb.setText("Doctor directory  /  "+tab.getText());
            else if(tab!=null)breadcrumb.setText("Patient records  /  "+tab.getText());
        });
        breadcrumb.getStyleClass().add("breadcrumb");
        var logo=getClass().getResourceAsStream("/branding/app-icon.png");
        if(logo!=null)stage.getIcons().add(new javafx.scene.image.Image(logo));
        root.setCenter(launch);
        root.getStyleClass().add("app");
        progress.setPrefSize(18,18);progress.setVisible(false);
        HBox footer=new HBox(12,progress,status);footer.setPadding(new Insets(12,24,12,24));root.setBottom(footer);
        Rectangle2D usable=Screen.getPrimary().getVisualBounds();
        double initialWidth=Math.clamp(usable.getWidth()-54,1120,1760),initialHeight=Math.clamp(usable.getHeight()-62,680,970);
        Scene scene=new Scene(desktop,initialWidth,initialHeight);scene.getStylesheets().add(Objects.requireNonNull(getClass().getResource("/styles/careos.css")).toExternalForm());
        scene.addEventFilter(KeyEvent.KEY_PRESSED,e->{
            if(e.getCode()==KeyCode.F1){showHelp();e.consume();return;}
            if(session==null)return;
            idle.playFromStart();
            if(e.isControlDown()&&e.getCode()==KeyCode.K){commands();e.consume();}
            if(e.getCode()==KeyCode.F5&&!busy){refreshTab();e.consume();}
        });
        scene.addEventFilter(MouseEvent.MOUSE_PRESSED,e->{if(session!=null)idle.playFromStart();});
        idle.setOnFinished(e->{if(session!=null){signOut();status.setText("Signed out after 15 minutes of inactivity.");}});
        stage.setScene(scene);stage.setTitle("CareOS · "+HospitalLayout.DEFAULT_NAME);stage.setMinWidth(1120);stage.setMinHeight(680);stage.show();
    }
    public void initialize(Runnable init){
        launch.start(this::login);
        CompletableFuture.runAsync(init,worker).whenComplete((result,error)->Platform.runLater(()->{
            if(error==null){status.setText("Connected to the CareOS service");launch.ready();}
            else{launch.stop();login("The CareOS service is unavailable. Sign in again when it is running.");}
        }));
    }
    public void initialize(LocalWorkspace workspace){
        localWorkspace=workspace;
        reducedMotion=workspace.reducedMotion();
        boolean hasSaved=workspace.hasSavedPassword();
        databasePasswordNeeded.set(!hasSaved);
        if(reducedMotion)login();else{launch.start(this::login);launch.ready();}
        status.setText(hasSaved?"Connecting to Supabase…":"Enter your details to connect to Supabase.");
        if(hasSaved)CompletableFuture.runAsync(()->workspace.connect(null),worker).whenComplete((ignored,error)->
            Platform.runLater(()->{
                if(!stage.isShowing()||session!=null||busy)return;
                databasePasswordNeeded.set(!workspace.ready());
                status.setText(error==null?"Connected to Supabase":"Enter the Supabase database password to reconnect.");
            }));
    }
    private <T> void run(Callable<T> task,Consumer<T> success){
        if(busy)return;
        Session initiatingSession=session;
        busy=true;progress.setVisible(true);root.setDisable(true);status.setText("Working…");
        CompletableFuture.supplyAsync(()->{try{return task.call();}catch(Exception e){throw new CompletionException(e);}},worker).whenComplete((value,error)->Platform.runLater(()->{
            busy=false;progress.setVisible(false);root.setDisable(false);
            if(initiatingSession!=session||!stage.isShowing())return;
            if(localWorkspace!=null&&session==null)databasePasswordNeeded.set(!localWorkspace.ready());
            if(error!=null){Throwable cause=error;while(cause.getCause()!=null&&!(cause instanceof com.careos.exception.CareException))cause=cause.getCause();status.setText(cause.getMessage()==null?"Unable to complete the action.":cause.getMessage());Alert a=new Alert(Alert.AlertType.ERROR,status.getText(),ButtonType.OK);a.initOwner(stage);a.setHeaderText("Please check this action");style(a);a.show();}
            else{status.setText("Connected to the CareOS service");success.accept(value);refreshNotificationBadge();}
        }));
    }
    private Button button(String label,Runnable action){Button b=new Button(label);b.setOnAction(e->action.run());b.setTooltip(new Tooltip(label));return b;}
    private Label label(String text,String style){Label l=new Label(text);l.getStyleClass().add(style);l.setWrapText(true);return l;}
    private TextField field(String prompt){TextField f=new TextField();f.setPromptText(prompt);f.setMaxWidth(650);return f;}
    private VBox group(String title,Node control){Label l=new Label(title);l.setLabelFor(control);return new VBox(6,l,control);}
    private FlowPane actions(Node... nodes){FlowPane h=new FlowPane(8,8,nodes);h.setAlignment(Pos.CENTER_LEFT);return h;}
    private record SignedIn(Session session,Set<Permission> permissions,WorkspacePreferences.Settings preferences,EmployeeProfiles.Profile profile,List<HospitalLayout.Branch> branches){}

    private void login(){login("");}

    private void login(String notice){
        root.setLeft(null);root.setTop(null);idle.stop();selectedVisit=0;selectedRegistration=null;
        workspace.getTabs().setAll(overview);home.setContent(null);overview.setContent(null);
        recordTabs.clear();doctorTabs.clear();medicineTabs.clear();roomTabs.clear();
        permissions=Set.of();activeRoute=WorkspaceNav.DASHBOARD;
        TextField username=field("Username or email");PasswordField password=new PasswordField();password.setPromptText("Password");
        TextField visible=field("Password");visible.textProperty().bindBidirectional(password.textProperty());visible.setVisible(false);visible.setManaged(false);
        CheckBox show=new CheckBox("Show password");show.selectedProperty().addListener((o,a,b)->{visible.setVisible(b);visible.setManaged(b);password.setVisible(!b);password.setManaged(!b);});
        PasswordField databasePassword=new PasswordField();databasePassword.setPromptText("Supabase database password");
        VBox databaseField=group("Database password",databasePassword);
        databaseField.visibleProperty().bind(databasePasswordNeeded);
        databaseField.managedProperty().bind(databasePasswordNeeded);
        Button sign=button("Sign in  →",()->{
            if(busy)return;
            String user=username.getText();char[] pass=password.getText().toCharArray();password.clear();
            char[] database=databasePassword.getText().toCharArray();databasePassword.clear();
            run(()->{
                try{
                    if(localWorkspace!=null)localWorkspace.connect(database);
                    Session account=auth.login(user,pass);
                    return new SignedIn(account,auth.permissions(account),preferences.load(account),profiles.load(account),hospitalLayout.branches(account));
                }finally{Arrays.fill(pass,'\0');Arrays.fill(database,'\0');}
            },entry->{
                session=entry.session();permissions=entry.permissions();profile=entry.profile();
                branches=entry.branches();branch=branches.getFirst();selectedRoom=0;focusedHospitalFloor=0;editingLayout=false;
                var saved=entry.preferences();dark=saved.dark();reducedMotion=saved.reducedMotion();compactNav=saved.compactNav();notificationSound=saved.notificationSound();applyTheme();
                if(localWorkspace!=null)localWorkspace.rememberReducedMotion(reducedMotion);
                favorites.put(session.username(),new LinkedHashSet<>(saved.pinned()));recent.put(session.username(),new ArrayList<>(saved.recent()));
                shell();goHome();idle.playFromStart();
            });
        });
        sign.setDefaultButton(true);sign.getStyleClass().add("primary");sign.setMaxWidth(Double.MAX_VALUE);
        VBox form=new VBox(15,label("EMPLOYEE ACCESS","eyebrow"),label("Sign in to CareOS","title"),label("Use your individual employee account.","muted"),group("Username or email",username),group("Password",new VBox(password,visible)),databaseField,show,sign);
        if(!notice.isBlank())form.getChildren().add(3,label(notice,"status-chip"));
        Button request=button("Request an employee account",()->{
            if(localWorkspace==null||localWorkspace.ready()){requestAccount();return;}
            if(busy)return;
            char[] database=databasePassword.getText().toCharArray();databasePassword.clear();
            run(()->{localWorkspace.connect(database);return true;},done->requestAccount());
        });request.setMaxWidth(Double.MAX_VALUE);
        form.getChildren().add(request);
        form.setPrefWidth(350);form.getStyleClass().add("login-form");
        root.setCenter(signInLayout(form));
        Platform.runLater(username::requestFocus);
    }

    private void requestAccount(){
        AccountRequestView form=new AccountRequestView((name,username,email,password,saved)->
            run(()->registrations.request(name,username,email,password),id->{saved.run();login("Request #"+id+" submitted. You can sign in after approval.");}),this::login);
        root.setCenter(signInLayout(form));
    }

    private Node signInLayout(VBox form){
        VBox brand=new VBox(18,Brand.lockup(42),label(HospitalLayout.DEFAULT_NAME,"login-hero"),
            label("A shared workspace for clinical teams, patient services and hospital operations.","muted"));
        brand.getStyleClass().add("login-brand");brand.setPrefWidth(408);
        GridPane services=new GridPane();services.setHgap(10);services.setVgap(10);
        List<String> names=List.of("Patient services","Clinical care","Diagnostics","Finance");
        for(int i=0;i<names.size();i++){
            Label tile=label(names.get(i),"login-sector");tile.setMaxWidth(Double.MAX_VALUE);services.add(tile,i%2,i/2);
        }
        brand.getChildren().add(services);
        HBox layout=new HBox(24,brand,form);layout.setFillHeight(false);layout.setAlignment(Pos.CENTER);layout.setPadding(new Insets(24));
        ScrollPane scroll=new ScrollPane(layout);scroll.setFitToWidth(true);scroll.setFitToHeight(true);
        SignInBackdrop backdrop=new SignInBackdrop(reducedMotion);
        if(!reducedMotion){
            layout.setOpacity(0);layout.setTranslateY(10);
            var fade=new FadeTransition(Duration.millis(450),layout);fade.setToValue(1);
            var slide=new TranslateTransition(Duration.millis(450),layout);slide.setToY(0);slide.setInterpolator(Interpolator.EASE_OUT);
            new ParallelTransition(fade,slide).play();
        }
        Button help=button("",this::showHelp);
        help.setGraphic(Glyph.HELP.view());help.setAccessibleText("Help");help.setTooltip(new Tooltip("CareOS Help (F1)"));
        help.setId("sign-in-help");help.getStyleClass().add("sign-in-help");
        StackPane.setAlignment(help,Pos.BOTTOM_RIGHT);StackPane.setMargin(help,new Insets(18));
        return new StackPane(backdrop,scroll,help);
    }

    private List<String> pages(){
        List<String> pages=new ArrayList<>(WorkspaceNav.ROUTES.stream().filter(route->permissions.contains(route.permission())).map(WorkspaceNav.Route::title).toList());
        pages.addAll(List.of("Settings","Notifications","Help"));return pages;
    }

    private Button helpButton(){
        Button help=button("Help",this::showHelp);help.setGraphic(Glyph.HELP.view());return help;
    }

    private void showHelp(){
        if(helpDialog!=null&&helpDialog.isShowing())return;
        helpDialog=new Dialog<>();helpDialog.initOwner(stage);helpDialog.setTitle("CareOS Help");
        var pane=helpDialog.getDialogPane();pane.getStyleClass().add("help-dialog");
        pane.setHeaderText("How to use CareOS");pane.getButtonTypes().add(ButtonType.CLOSE);
        pane.setContent(new HelpGuide(session!=null,permissions));style(helpDialog);helpDialog.show();
    }

    private void shell(){
        String user=session.username();
        navigation=new WorkspaceNav(permissions,favorites.computeIfAbsent(user,k->new LinkedHashSet<>()),recent.computeIfAbsent(user,k->new ArrayList<>()),user,this::navigate,this::goHome,this::settings, value->{compactNav=value;savePreferences();},compactNav);
        root.setLeft(navigation);root.setCenter(workspace);
        Button command=button("Search workspace     Ctrl+K",this::commands);command.setGraphic(Glyph.SEARCH.view());command.getStyleClass().add("search-button");
        Button pin=button("",()->{if(!navigation.pinnable())return;navigation.pin();savePreferences();status.setText(navigation.pinned()?"Module pinned":"Module unpinned");});pin.setGraphic(Glyph.STAR.view());pin.getStyleClass().add("quiet-button");pin.setAccessibleText("Pin current page");pin.setTooltip(new Tooltip("Toggle pin for current module"));
        Region spare=new Region();HBox.setHgrow(spare,Priority.ALWAYS);
        MenuButton create=new MenuButton("New",Glyph.ADD.view());create.getStyleClass().add("toolbar-menu");
        addQuick(create,"Register patient");addQuick(create,"Book appointment");addQuick(create,"Receive stock");addQuick(create,"Register employee");
        create.setManaged(!create.getItems().isEmpty());create.setVisible(create.isManaged());
        MenuButton tabs=new MenuButton("Open tabs",Glyph.LIST.view());tabs.getStyleClass().add("toolbar-menu");
        tabs.setOnShowing(e->{tabs.getItems().clear();for(Tab tab:workspace.getTabs()){
            MenuItem item=new MenuItem(tab.getText());item.setOnAction(event->workspace.getSelectionModel().select(tab));tabs.getItems().add(item);
        }});
        Button refresh=button("Refresh",this::refreshTab);refresh.setId("refresh-workspace");
        MenuButton branchPicker=new MenuButton(branch.name(),Glyph.MAP.view());branchPicker.getStyleClass().add("toolbar-menu");
        branchPicker.setAccessibleText("Select hospital branch");branchPicker.setId("hospital-branch");
        ToggleGroup hospitals=new ToggleGroup();
        for(var candidate:branches){
            RadioMenuItem item=new RadioMenuItem(candidate.name());item.setToggleGroup(hospitals);item.setSelected(candidate.equals(branch));
            item.setOnAction(e->{
                branch=candidate;selectedRoom=0;focusedHospitalFloor=0;editingLayout=false;branchPicker.setText(candidate.name());
                if(activeRoute.equals("Hospital building"))floorPlan();else goHome();
            });branchPicker.getItems().add(item);
        }
        profileAvatar=new AvatarView(25);profileButton=new MenuButton();profileButton.setId("account-menu");profileButton.setAccessibleText("Account menu");
        profileButton.getStyleClass().add("toolbar-menu");profileButton.setGraphic(profileAvatar);updateProfileButton();
        MenuItem settings=new MenuItem("Settings",Glyph.SETTINGS.view());settings.setOnAction(e->settings());
        MenuItem exit=new MenuItem("Sign out");exit.setOnAction(e->signOut());
        profileButton.getItems().addAll(settings,new SeparatorMenuItem(),exit);
        notificationButton=button("",this::openNotifications);notificationButton.setId("notification-bell");
        notificationButton.setAccessibleText("Notifications");notificationButton.setGraphic(Glyph.BELL.view());notificationButton.getStyleClass().add("notification-bell");
        CheckMenuItem sound=new CheckMenuItem("Play notification sound");sound.setSelected(notificationSound);
        sound.setOnAction(e->{notificationSound=sound.isSelected();savePreferences();});
        notificationButton.setContextMenu(new ContextMenu(sound));
        HBox top=new HBox(9,breadcrumb,spare,branchPicker,create,tabs,refresh,pin,command,helpButton(),notificationButton,profileButton);
        top.getStyleClass().add("topbar");top.setAlignment(Pos.CENTER_LEFT);root.setTop(top);
        if(permissions.contains(CHAT_USE))attachChat();
        notificationPoll.playFromStart();
    }

    private void addQuick(MenuButton menu,String action){
        Runnable run=switch(action){
            case "Register patient","Book appointment" -> pages().contains(action)?()->navigate(action):null;
            case "Receive stock" -> permissions.contains(INVENTORY_RECEIVE)?()->navigate("Inventory"):null;
            case "Register employee" -> permissions.contains(ACCESS_MANAGE)?()->navigate("Accounts"):null;
            default -> null;
        };
        if(run!=null){MenuItem item=new MenuItem(action);item.setOnAction(e->run.run());menu.getItems().add(item);}
    }

    private void updateProfileButton(){
        String name=profile.name();profileButton.setText(name.length()>23?name.substring(0,22)+"…":name);
        profileAvatar.identity(name,profile.accent());profileAvatar.photo(AvatarView.decode(profile.photo()));
    }

    private void attachChat(){
        if(chat!=null){chat.dispose();desktop.getChildren().remove(chat);}
        Session current=session;
        chat=new ChatDock(staffChat,current,liveWorker,(channel,last)->CompletableFuture.runAsync(()->notifications.readChatThrough(current,channel,last),liveWorker)
            .whenComplete((unused,error)->Platform.runLater(this::refreshNotificationBadge)),permissions.contains(CHAT_MONITOR));
        StackPane.setAlignment(chat,Pos.BOTTOM_RIGHT);StackPane.setMargin(chat,new Insets(0,18,48,0));desktop.getChildren().add(chat);
    }

    private void refreshNotificationBadge(){
        Session current=session;Button bell=notificationButton;
        if(current==null||bell==null||checkingNotifications||worker.isShutdown())return;
        checkingNotifications=true;
        CompletableFuture.supplyAsync(()->notifications.summary(current),liveWorker).whenComplete((summary,error)->Platform.runLater(()->{
            checkingNotifications=false;
            if(current!=session||bell!=notificationButton||error!=null)return;
            long total=summary.total();bell.setText(total==0?"":total>99?"99+":Long.toString(total));
            bell.setTooltip(new Tooltip(total==0?"Notifications · Right-click for sound":"Notifications · "+total+" unread"));
            var baseline=notificationBaseline;
            if(baseline!=null&&(summary.latestNotice()>baseline.latestNotice()||summary.latestChat()>baseline.latestChat())){
                boolean notice=summary.latestNotice()>baseline.latestNotice();
                showNotificationToast(notice? "New workspace notification":"New staff message",notice);
                if(notificationSound)AlertChime.play();
                if(!busy&&workspace.getSelectionModel().getSelectedItem()==home&&activeRoute.equals("Notifications"))openNotifications();
            }
            notificationBaseline=new NotificationInbox.Summary(summary.notices(),summary.chat(),
                Math.max(summary.latestNotice(),baseline==null?0:baseline.latestNotice()),
                Math.max(summary.latestChat(),baseline==null?0:baseline.latestChat()));
        }));
    }

    private void showNotificationToast(String title,boolean notice){
        clearNotificationToast();
        Button open=button(notice?"Open inbox":"Open chat",()->{
            clearNotificationToast();
            if(notice||chat==null)openNotifications();else chat.setOpen(true);
        });
        Button close=button("Dismiss",this::clearNotificationToast);
        HBox heading=new HBox(8,Glyph.BELL.view(),label(title,"panel-title"));
        heading.setAlignment(Pos.CENTER_LEFT);
        notificationToast=new VBox(8,heading,new HBox(8,open,close));
        notificationToast.getStyleClass().add("notification-toast");notificationToast.setMaxSize(Region.USE_PREF_SIZE,Region.USE_PREF_SIZE);
        StackPane.setAlignment(notificationToast,Pos.TOP_RIGHT);StackPane.setMargin(notificationToast,new Insets(62,18,0,0));
        desktop.getChildren().add(searchOverlay==null?desktop.getChildren().size():desktop.getChildren().indexOf(searchOverlay),notificationToast);
        if(!reducedMotion){
            notificationToast.setOpacity(0);var fade=new FadeTransition(Duration.millis(200),notificationToast);fade.setToValue(1);fade.play();
        }
        toastTimeout.setOnFinished(e->clearNotificationToast());toastTimeout.playFromStart();
    }

    private void clearNotificationToast(){
        toastTimeout.stop();
        if(notificationToast!=null){desktop.getChildren().remove(notificationToast);notificationToast=null;}
    }

    private void openNotifications(){
        if(session==null||busy)return;
        prepareModule("Notifications",Glyph.BELL);
        Session current=session;
        run(()->notifications.open(current),inbox->{
            page("Notifications","Review account requests, visit updates, and unread staff chat.");
            content.getChildren().add(new NotificationsView(inbox,()->run(()->{notifications.readAll(current);return true;},saved->openNotifications()),
                chat==null?null:()->chat.setOpen(true),notice->run(()->{notifications.readNotice(current,notice.id());return true;},saved->{
                    switch(notice.kind()){
                        case REGISTRATION -> {selectedRegistration=notice.entity();navigate("Registration requests");}
                        case ACCOUNT -> settings();
                        case VISIT, LAB -> {if(notice.entity()!=null)selectedVisit=notice.entity();navigate("Visits");}
                    }
                })));
        });
    }

    private void settings(){
        prepareModule("Settings",Glyph.SETTINGS);
        page("Settings","Manage your workspace preferences and account.");
        Session current=session;
        content.getChildren().add(new AppSettingsView(current.username(),dark,reducedMotion,compactNav,
            value->{dark=value;applyTheme();savePreferences();},value->{
                reducedMotion=value;
                if(localWorkspace!=null)localWorkspace.rememberReducedMotion(value);
                savePreferences();
            },
            value->{compactNav=value;navigation.setCompact(value);savePreferences();},
            ()->{recent.get(current.username()).clear();navigation.select("Settings");savePreferences();},this::signOut,
            (oldPassword,newPassword,saved)->run(()->{auth.changePassword(current,oldPassword,newPassword);return true;},result->saved.run()),profile,
            (name,headline,accent,saved)->run(()->profiles.save(current,name,headline,accent),updated->{profile=updated;updateProfileButton();saved.accept(updated);}),
            (remove,saved)->{
                Path chosen=remove?null:chooseFile(true,"Choose a profile photo");
                if(!remove&&chosen==null)return;
                run(()->profiles.changePhoto(current,chosen==null?null:LocalFiles.read(chosen,true)),updated->{
                    profile=updated;updateProfileButton();saved.accept(updated);if(chat!=null)chat.refresh();
                });
            }));
    }

    private void goHome(){
        if(busy)return;
        pageHost=overview;workspace.getSelectionModel().select(overview);navigation.select(WorkspaceNav.DASHBOARD);dashboard();
    }

    private void signOut(){
        if(searchOverlay!=null)searchOverlay.close();
        if(publicQueue!=null)publicQueue.close();
        notificationPoll.stop();notificationButton=null;notificationBaseline=null;clearNotificationToast();
        Session previous=session;session=null;
        if(chat!=null){chat.dispose();desktop.getChildren().remove(chat);chat=null;}
        login();
        if(previous!=null)worker.execute(()->auth.logout(previous));
    }

    private void applyTheme(){desktop.getStyleClass().remove("light");if(!dark)desktop.getStyleClass().add("light");}

    private void savePreferences(){
        Session current=session;if(current==null)return;
        var saved=new WorkspacePreferences.Settings(dark,reducedMotion,Set.copyOf(favorites.get(current.username())),List.copyOf(recent.get(current.username())),compactNav,notificationSound);
        CompletableFuture.runAsync(()->preferences.save(current,saved),worker).exceptionally(error->{
            Platform.runLater(()->{if(session==current)status.setText("Workspace preferences could not be saved.");});return null;
        });
    }

    private void navigate(String name){
        if(!pages().contains(name))return;
        if(name.equals(WorkspaceNav.DASHBOARD)){goHome();return;}
        if(name.equals("Settings")){settings();return;}
        if(name.equals("Notifications")){openNotifications();return;}
        if(name.equals("Help")){showHelp();return;}
        WorkspaceNav.Route route=WorkspaceNav.ROUTES.stream().filter(r->r.title().equals(name)).findFirst().orElseThrow();
        prepareModule(name,route.icon());
        savePreferences();
        billingView=name.equals("Patient billing");
        switch(name){
            case "Visits","Patient billing"->{visitDate=null;visitDepartment=null;visits();}
            case "Patient directory"->directory();
            case "Doctor directory"->doctorDirectory();
            case "Register patient"->register();
            case "Book appointment"->book();
            case "Inventory"->inventoryPage();
            case "Pharmacy"->pharmacyPage();
            case "Accounts"->accounts();
            case "Registration requests"->registrationRequests();
            case "Roles and permissions"->accessAdmin();
            case "Admissions"->admissions();
            case "Hospital building"->floorPlan();
            default->run(()->service.worklist(session,route.permission()),r->{page(name,"Select a row to inspect its details.");content.getChildren().add(RecordInspector.split(table(r),"Record details",null,null));});
        }
    }

    private void prepareModule(String name,Glyph icon){
        activeRoute=name;pageHost=home;navigation.select(name);home.setText(name);home.setGraphic(icon.view());
        if(!workspace.getTabs().contains(home))workspace.getTabs().add(1,home);
        workspace.getSelectionModel().select(home);breadcrumb.setText(moduleBreadcrumb(name));
    }

    private static String moduleBreadcrumb(String name){
        return WorkspaceNav.ROUTES.stream().filter(r->r.title().equals(name)).findFirst().map(r->r.group()+"  /  "+name).orElse("Workspace  /  "+name);
    }

    private void refreshTab(){
        Tab selected=workspace.getSelectionModel().getSelectedItem();
        if(selected==overview){goHome();return;}
        if(selected!=null&&selected.getUserData() instanceof MedicineRecord record){openMedicine(record,true);return;}
        if(selected!=null&&selected.getUserData() instanceof RoomRecord record){refreshRoom(record);return;}
        if(selected!=null&&selected.getUserData() instanceof DoctorRecord record){openDoctor(record.id(),true);return;}
        if(selected==home){
            if(activeRoute.equals("Visits")||activeRoute.equals("Patient billing"))visits();else navigate(activeRoute);
            return;
        }
        if(selected!=null&&selected.getContent() instanceof PatientChartView view){
            recordTabs.entrySet().stream().filter(e->e.getValue()==selected).findFirst().ifPresent(entry->{
                String section=view.selectedSection();Session current=session;long patient=entry.getKey();
                run(()->loadChart(current,patient),chart->showChart(chart,section));
            });
        }
    }

    private void page(String title,String subtitle){
        content=new VBox(14,label(title,"title"),label(subtitle,"muted"));content.setPadding(new Insets(17,20,18,20));content.setFillWidth(true);
        ScrollPane scroll=new ScrollPane(content);scroll.setFitToWidth(true);pageHost.setContent(scroll);
        if(!reducedMotion){FadeTransition fade=new FadeTransition(Duration.millis(100),content);fade.setFromValue(.7);fade.setToValue(1);fade.play();}
    }

    private void dashboard(){
        if(!permissions.contains(DASHBOARD_VIEW)){
            page("Workspace","Select a module from the sidebar or contact your administrator for access.");return;
        }
        Session current=session;run(()->metrics.load(current,range),data->{
            pageHost=overview;
            page(WorkspaceNav.DASHBOARD,branch.name());
            Node heading=content.getChildren().removeFirst();Label date=(Label)content.getChildren().removeFirst();
            Region space=new Region();HBox.setHgrow(space,Priority.ALWAYS);
            HBox header=new HBox(14,new VBox(5,heading,date),space,new DashboardClock(date,branch.name()));header.setAlignment(Pos.CENTER_LEFT);
            content.getChildren().addFirst(header);
            if(!permissions.contains(VISIT_VIEW)){
                content.getChildren().add(label("Your current access does not include encounter statistics.","empty-state"));return;
            }
            content.getChildren().add(DashboardView.build(data,range,value->{range=value;dashboard();},()->navigate("Visits"),id->{selectedVisit=id;navigate("Visits");},
                selectedDay->filterVisits(selectedDay,null),department->filterVisits(null,department),reducedMotion));
        });
    }

    private void filterVisits(LocalDate date,String department){
        if(!permissions.contains(VISIT_VIEW))return;
        prepareModule("Visits",Glyph.LIST);billingView=false;visitDate=date;visitDepartment=department;selectedVisit=0;visits();
    }

    private void directory(){
        page("Patient directory","Search by name or medical record number. Double-click a result to open its chart.");
        TextField query=field("Search by patient name or MRN");
        VBox results=new VBox();
        Runnable load=()->{
            String term=query.getText();Session current=session;
            run(()->service.patients(current,term,100),patients->{
                List<Map<String,String>> rows=new ArrayList<>();
                for(Patient p:patients){Map<String,String> row=new LinkedHashMap<>();row.put("MRN",p.mrn());row.put("Patient",p.name());row.put("Date of birth",p.dateOfBirth().toString());rows.add(row);}
                var records=table(rows);
                Consumer<Map<String,String>> openRow=row->{if(row!=null)patients.stream().filter(p->p.mrn().equals(row.get("MRN"))).findFirst().ifPresent(this::openPatient);};
                Runnable open=()->openRow.accept(records.getSelectionModel().getSelectedItem());
                RecordInspector.openOnDoubleClick(records,openRow);
                results.getChildren().setAll(records,actions(button("Open selected record",open),label(patients.size()+" results · up to 100","support")));
            });
        };
        query.setOnAction(e->load.run());content.getChildren().addAll(actions(query,button("Search",load)),results);load.run();
    }

    private void openPatient(Patient patient){
        openPatient(patient.id());
    }

    private void openPatient(long patient){
        Tab existing=recordTabs.get(patient);
        if(existing!=null){workspace.getSelectionModel().select(existing);return;}
        Session current=session;run(()->loadChart(current,patient),chart->showChart(chart,"Overview"));
    }

    private record ChartPanel(PatientRecords.Chart chart,PatientFiles.Listing files){}
    private ChartPanel loadChart(Session session,long patient){return new ChartPanel(charts.open(session,patient),patientFiles.list(session,patient));}

    private void showChart(ChartPanel panel,String section){
        var chart=panel.chart();
        Session current=session;long id=chart.id();
        Tab tab=recordTabs.computeIfAbsent(id,ignored->{
            Tab created=new Tab(chart.name());created.setGraphic(Glyph.PEOPLE.view());created.setOnClosed(e->recordTabs.remove(id));workspace.getTabs().add(created);return created;
        });
        PatientChartView view=new PatientChartView(chart,section,this::table,
            text->run(()->{charts.addMemo(current,id,text);return loadChart(current,id);},saved->showChart(saved,"Memos")),
            ()->{String selected=((PatientChartView)tab.getContent()).selectedSection();run(()->loadChart(current,id),updated->showChart(updated,selected));},
            this::bill,panel.files()==null?null:attachments(current,id,panel.files()));
        tab.setContent(view);workspace.getSelectionModel().select(tab);
    }

    private Node attachments(Session current,long patient,PatientFiles.Listing data){
        var files=table(data.files());files.setPlaceholder(new Label("No files attached to this patient."));
        files.setPrefHeight(220);
        Button export=button("Save selected file as…",()->{
            var file=files.getSelectionModel().getSelectedItem();
            FileChooser chooser=new FileChooser();chooser.setTitle("Save a copy of the patient file");chooser.setInitialFileName(file.get("Name"));
            var destination=chooser.showSaveDialog(stage);
            if(destination!=null)run(()->{com.careos.modules.files.LocalFiles.save(destination.toPath(),patientFiles.download(current,patient,Long.parseLong(file.get("File"))));return true;},done->status.setText("Patient file saved."));
        });
        export.disableProperty().bind(files.getSelectionModel().selectedItemProperty().isNull());
        FlowPane tools=actions(export);
        if(data.canUpload()){
            Button upload=button("Upload patient file",()->{
                Path chosen=chooseFile(false);
                if(chosen!=null)run(()->{patientFiles.uploadContent(current,patient,com.careos.modules.files.LocalFiles.read(chosen,false));return loadChart(current,patient);},updated->showChart(updated,"Files"));
            });upload.getStyleClass().add("primary");tools.getChildren().addFirst(upload);
        }
        VBox body=new VBox(10,label("Patient attachments","panel-title"),
            label("PDF, PNG, JPEG, or UTF-8 text. Up to 10 MB per file. Use fictional documents only.","muted"),tools,
            RecordInspector.split(files,"Attachment details",null,null));
        body.setPadding(new Insets(12,0,0,0));
        return body;
    }

    private Path chooseFile(boolean image){
        return chooseFile(image,image?"Choose a medicine image":"Choose a patient file");
    }

    private Path chooseFile(boolean image,String title){
        FileChooser chooser=new FileChooser();chooser.setTitle(title);
        chooser.getExtensionFilters().add(image
            ?new FileChooser.ExtensionFilter("Images","*.png","*.jpg","*.jpeg")
            :new FileChooser.ExtensionFilter("Patient files","*.pdf","*.png","*.jpg","*.jpeg","*.txt"));
        var file=chooser.showOpenDialog(stage);
        return file==null?null:file.toPath();
    }

    private void doctorDirectory(){
        Session current=session;
        run(()->doctors.list(current),rows->{
            page("Doctor directory","Select a physician to preview their details. Double-click to open their profile.");
            var records=table(rows);
            Consumer<Map<String,String>> open=row->openDoctor(Long.parseLong(row.get("Doctor")),false);
            RecordInspector.openOnDoubleClick(records,open);
            content.getChildren().add(RecordInspector.split(records,"Physician details","Open doctor profile",open));
        });
    }

    private void openDoctor(long id,boolean refresh){
        Tab existing=doctorTabs.get(id);
        if(existing!=null&&!refresh){workspace.getSelectionModel().select(existing);return;}
        Session current=session;run(()->doctors.profile(current,id),this::showDoctor);
    }

    private void showDoctor(DoctorDirectory.Profile doctor){
        var identity=doctor.identity();String name=identity.get("Name");
        Tab tab=doctorTabs.computeIfAbsent(doctor.id(),id->{
            Tab created=new Tab(name,Glyph.PEOPLE.view());created.setUserData(new DoctorRecord(id));
            created.setOnClosed(e->doctorTabs.remove(id));workspace.getTabs().add(created);return created;
        });
        tab.setText(name);
        AvatarView avatar=new AvatarView(48);avatar.identity(name,"Mint");
        VBox title=new VBox(4,label(name,"title"),label(identity.get("Title")+"  ·  "+identity.get("Department"),"muted"));
        Region spare=new Region();HBox.setHgrow(spare,Priority.ALWAYS);
        HBox header=new HBox(13,avatar,title,spare);header.setAlignment(Pos.CENTER_LEFT);header.getStyleClass().add("chart-header");
        Button edit=button("Edit professional profile",()->editDoctor(doctor,tab));
        if(doctor.canEdit())header.getChildren().add(edit);
        VBox details=new VBox(14,header);details.setPadding(new Insets(18,20,16,20));details.getStyleClass().add("doctor-profile");
        FlowPane facts=new FlowPane(24,12);facts.getStyleClass().add("doctor-facts");
        for(String field:List.of("Display name","Department","Work email","Specialty","Credentials","Clinic hours"))
            facts.getChildren().add(RecordInspector.fact(field,doctorValue(identity.get(field))));
        VBox professional=new VBox(12,label("Professional information","panel-title"),facts,
            RecordInspector.fact("Professional bio",doctorValue(identity.get("Professional bio"))));
        professional.getStyleClass().add("panel");details.getChildren().add(professional);
        if(doctor.canSeeSchedule()){
            var appointments=table(doctor.schedule());appointments.setPlaceholder(new Label("No appointments in your access scope."));
            appointments.setPrefHeight(220);
            VBox schedule=new VBox(10,label("Appointments","panel-title"),appointments);
            schedule.getStyleClass().add("panel");details.getChildren().add(schedule);
        }
        ScrollPane scroll=new ScrollPane(details);scroll.setFitToWidth(true);tab.setContent(scroll);
        workspace.getSelectionModel().select(tab);breadcrumb.setText("Doctor directory  /  "+name);
    }

    private static String doctorValue(String value){return value==null||value.isBlank()?"Unlisted":value;}

    private void editDoctor(DoctorDirectory.Profile doctor,Tab tab){
        var identity=doctor.identity();
        TextField specialty=field("Specialty"),credentials=field("Credentials"),hours=field("Clinic hours");
        specialty.setText(identity.get("Specialty"));credentials.setText(identity.get("Credentials"));hours.setText(identity.get("Clinic hours"));
        TextArea bio=new TextArea(identity.get("Professional bio"));bio.setWrapText(true);bio.setPrefRowCount(5);bio.setMaxWidth(650);
        Button save=button("Save professional profile",()->{
            Session current=session;var details=new DoctorDirectory.Details(specialty.getText(),credentials.getText(),hours.getText(),bio.getText());
            run(()->{doctors.update(current,doctor.id(),details);return doctors.profile(current,doctor.id());},this::showDoctor);
        });save.getStyleClass().add("primary");
        VBox form=new VBox(12,label("Edit professional profile","title"),label(identity.get("Name"),"muted"),
            group("Specialty",specialty),group("Credentials",credentials),group("Clinic hours",hours),group("Professional bio",bio),
            actions(save,button("Cancel",()->showDoctor(doctor))));
        form.setPadding(new Insets(18,20,16,20));form.getStyleClass().add("doctor-profile");
        ScrollPane scroll=new ScrollPane(form);scroll.setFitToWidth(true);tab.setContent(scroll);
    }

    private TableView<Map<String,String>> table(List<Map<String,String>> rows){
        TableView<Map<String,String>> t=new TableView<>(FXCollections.observableArrayList(rows));t.setPlaceholder(new Label("No records yet. Complete the preceding journey step, then refresh."));t.setPrefHeight(290);t.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        if(!rows.isEmpty())for(String key:rows.getFirst().keySet()){TableColumn<Map<String,String>,String> col=new TableColumn<>(key);col.setCellValueFactory(v->new SimpleStringProperty(v.getValue().get(key)));col.setPrefWidth(key.equals("Detail")?600:150);t.getColumns().add(col);}return t;
    }
    private void visitAction(LongConsumer action){if(selectedVisit==0){status.setText("Select a visit from the table first.");return;}action.accept(selectedVisit);}
    private void visits(){
        if(!permissions.contains(VISIT_VIEW)&&!billingView)return;
        LocalDate date=visitDate;String department=visitDepartment;
        run(()->service.visits(session,billingView?BILL_VIEW:VISIT_VIEW,date,department),rows->{
            page(billingView?"Patient billing":"Patient visits","Select an encounter to see available actions.");
            if(date!=null||department!=null){
                String filter=date!=null?date.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy",Locale.ENGLISH)):department;
                content.getChildren().add(actions(label("Filtered to "+filter,"status-chip"),button("Clear filter",()->{visitDate=null;visitDepartment=null;visits();})));
            }
            TableView<Map<String,String>> t=table(rows);Label selection=label("No visit selected","help");
            t.getSelectionModel().selectedItemProperty().addListener((o,a,b)->{selectedVisit=b==null?0:Long.parseLong(b.get("Visit"));selection.setText(b==null?"No visit selected":"Selected visit "+selectedVisit+" · "+b.get("Patient"));});
            long preferredVisit=selectedVisit;
            selectedVisit=0;
            for(var row:rows)if(Long.parseLong(row.get("Visit"))==preferredVisit)t.getSelectionModel().select(row);
            Consumer<Map<String,String>> openChart=permissions.contains(PATIENT_VIEW)&&permissions.contains(VISIT_VIEW)
                ?row->run(()->charts.patientForEncounter(session,Long.parseLong(row.get("Visit"))),this::openPatient):null;
            content.getChildren().addAll(RecordInspector.split(t,"Visit details","Open patient record",openChart),selection,button("Refresh visits",this::visits));
            if(billingView){
                content.getChildren().add(actions(button("Itemized bill and receipts",()->visitAction(this::bill))));
                if(permissions.contains(PAYMENT_RECORD))content.getChildren().add(button("Record simulated payment",()->visitAction(this::payment)));
                if(permissions.contains(VISIT_CLOSE))content.getChildren().add(button("Complete visit",()->visitAction(id->run(()->{service.completeVisit(session,id);return true;},r->visits()))));
                return;
            }
            if(permissions.contains(QUEUE_CHECK_IN)){
                ComboBox<Integer> priority=new ComboBox<>(FXCollections.observableArrayList(0,1,2,3));priority.setValue(0);
                content.getChildren().addAll(group("Staff-assigned priority (0 routine, 3 urgent)",priority),button("Check in",()->{int level=priority.getValue();visitAction(id->run(()->service.checkIn(session,id,level),q->{visits();status.setText("Queue number Q-"+q);}));}));
                content.getChildren().add(button("Open public queue display",this::openPublicQueue));
            }
            FlowPane tools=actions();
            if(permissions.contains(APPOINTMENT_CHANGE))tools.getChildren().addAll(button("Reschedule",()->visitAction(this::reschedule)),button("Cancel appointment",()->visitAction(this::cancel)));
            if(permissions.contains(VITALS_RECORD))tools.getChildren().add(button("Record vital signs",()->visitAction(this::vitals)));
            if(permissions.contains(QUEUE_CALL))tools.getChildren().add(button("Call next patient",()->run(()->service.callNext(session),id->{selectedVisit=id;visits();})));
            if(permissions.contains(CLINICAL_VIEW))tools.getChildren().add(button("Medical timeline",()->visitAction(this::timeline)));
            if(permissions.contains(CONSULTATION_SIGN))tools.getChildren().add(button("Consultation",()->visitAction(this::consultation)));
            if(permissions.contains(LAB_RELEASE))tools.getChildren().add(button("Record and release result",()->visitAction(this::laboratory)));
            if(permissions.contains(PHARMACY_DISPENSE))tools.getChildren().add(button("Dispense prescription",()->visitAction(id->{if(confirm("Dispense the selected prescription and update stock and billing?"))run(()->{service.dispense(session,id);return true;},r->visits());})));
            if(permissions.contains(BILL_VIEW))tools.getChildren().add(button("Itemized bill and receipts",()->visitAction(this::bill)));
            if(permissions.contains(PAYMENT_RECORD))tools.getChildren().add(button("Record simulated payment",()->visitAction(this::payment)));
            if(permissions.contains(VISIT_CLOSE))tools.getChildren().add(button("Complete visit",()->visitAction(id->run(()->{service.completeVisit(session,id);return true;},r->visits()))));
            if(permissions.contains(ADMISSION_CREATE)&&permissions.contains(BED_VIEW))tools.getChildren().add(button("Admit patient",()->visitAction(id->selectBed("Admit from encounter "+id,bed->run(()->inpatient.admit(session,id,bed),r->navigate("Admissions"))))));
            content.getChildren().add(tools);
        });
    }

    private void openPublicQueue(){
        if(publicQueue!=null){publicQueue.toFront();return;}
        Session current=session;
        Stage monitor=new Stage();publicQueue=monitor;monitor.initOwner(stage);monitor.setTitle("CareOS · Public queue");
        VBox entries=new VBox(12);entries.setPadding(new Insets(25));
        Button close=button("Close display",monitor::close);
        HBox header=new HBox(24,Brand.lockup(44),label("Public queue","title"),close);header.setAlignment(Pos.CENTER_LEFT);
        VBox board=new VBox(18,header,entries);board.setPadding(new Insets(24));
        Scene scene=new Scene(board,1050,680);scene.getStylesheets().add(getClass().getResource("/styles/careos.css").toExternalForm());board.getStyleClass().add("app");
        monitor.setScene(scene);monitor.setFullScreenExitHint("Press Esc to leave full screen");monitor.setFullScreen(true);
        boolean[] loading={false};
        Runnable refresh=()->{
            if(loading[0])return;loading[0]=true;
            CompletableFuture.supplyAsync(()->service.publicQueue(current),worker).whenComplete((rows,error)->Platform.runLater(()->{
                loading[0]=false;
                if(!monitor.isShowing())return;
                if(error!=null){entries.getChildren().setAll(label("Queue unavailable. Please ask reception.","panel-title"));return;}
                entries.getChildren().setAll(rows.stream().limit(10).map(row->{
                    HBox item=new HBox(28,label(row.get("Queue"),"metric"),label(row.get("Department"),"panel-title"),label(row.get("Status"),"status-chip"));
                    item.setAlignment(Pos.CENTER_LEFT);item.getStyleClass().add("panel");return item;
                }).toList());
                if(rows.isEmpty())entries.getChildren().add(label("No queue numbers are waiting.","panel-title"));
            }));
        };
        Timeline refreshTimer=new Timeline(new KeyFrame(Duration.seconds(15),event->refresh.run()));refreshTimer.setCycleCount(Animation.INDEFINITE);
        monitor.setOnHidden(event->{refreshTimer.stop();publicQueue=null;});
        monitor.show();refresh.run();refreshTimer.play();
    }

    private void reschedule(long id){
        page("Reschedule appointment","Visit "+id+" · Choose a future half-hour slot");
        DatePicker date=new DatePicker(LocalDate.now().plusDays(1));ComboBox<String> time=times();
        content.getChildren().addAll(group("Date",date),group("Time",time),button("Save new appointment time",()->{
            LocalDate day=date.getValue();String selected=time.getValue();
            run(()->{service.reschedule(session,id,day==null?null:LocalDateTime.of(day,LocalTime.parse(selected)));return true;},r->visits());
        }));
    }

    private ComboBox<String> times(){
        ComboBox<String> times=new ComboBox<>();
        for(int h=8;h<18;h++){times.getItems().add("%02d:00".formatted(h));times.getItems().add("%02d:30".formatted(h));}
        times.setValue("09:00");return times;
    }

    private void selectBed(String title,LongConsumer save){
        run(()->inpatient.beds(session),beds->{
            var available=beds.stream().filter(InpatientService.Bed::assignable).toList();
            if(available.isEmpty()){status.setText("No available beds. Review the floor plan.");return;}
            ChoiceDialog<InpatientService.Bed> choice=new ChoiceDialog<>(available.getFirst(),available);
            choice.initOwner(stage);choice.setTitle(title);choice.setHeaderText(title);choice.setContentText("Available bed");style(choice);
            choice.showAndWait().ifPresent(bed->save.accept(bed.id()));
        });
    }

    private void floorPlan(){
        Session current=session;var selectedBranch=branch;
        run(()->hospitalLayout.load(current,selectedBranch.id()),plan->{
            page(selectedBranch.name()+" · Building","Main tower cutaway · Room and bed status");
            var actions=new HospitalLayoutView.Actions(){
                public void save(long room,HospitalLayout.Draft draft){
                    run(()->hospitalLayout.save(current,selectedBranch.id(),room,draft),saved->{selectedRoom=saved;floorPlan();});
                }
                public void remove(long room){
                    run(()->{hospitalLayout.remove(current,selectedBranch.id(),room);return true;},done->{
                        Tab removed=roomTabs.remove(new RoomRecord(selectedBranch.id(),room));
                        if(removed!=null)workspace.getTabs().remove(removed);
                        selectedRoom=0;floorPlan();
                    });
                }
                public void saveBed(long room,long bed,String label,long cents,HospitalLayout.BedStatus state){
                    run(()->{hospitalLayout.saveBed(current,selectedBranch.id(),room,bed,label,cents,state);return true;},done->floorPlan());
                }
                public void removeBed(long room,long bed){
                    run(()->{hospitalLayout.removeBed(current,selectedBranch.id(),room,bed);return true;},done->floorPlan());
                }
                public void cleanBed(long bed){run(()->{inpatient.clean(current,bed);return true;},done->floorPlan());}
            };
            content.getChildren().add(new HospitalLayoutView(plan,selectedRoom,focusedHospitalFloor,editingLayout,permissions.contains(HOSPITAL_LAYOUT_EDIT),
                permissions.contains(BED_CLEAN),actions,room->selectedRoom=room==null?0:room.id(),
                room->showRoom(new RoomRecord(selectedBranch.id(),room.id()),plan,room),enabled->editingLayout=enabled,
                floor->focusedHospitalFloor=floor,this::floorPlan));
        });
    }

    private void showRoom(RoomRecord record,HospitalLayout.Plan plan,HospitalLayout.Room room){
        Tab tab=roomTabs.computeIfAbsent(record,key->{
            Tab created=new Tab(room.draft().name(),Glyph.BED.view());
            created.setUserData(key);created.setOnClosed(e->roomTabs.remove(key));
            workspace.getTabs().add(created);return created;
        });
        tab.setText(room.draft().name());tab.setContent(HospitalLayoutView.roomDetails(plan,room));
        workspace.getSelectionModel().select(tab);breadcrumb.setText("Hospital building  /  "+tab.getText());
    }

    private void refreshRoom(RoomRecord record){
        Session current=session;
        run(()->hospitalLayout.load(current,record.branch()),plan->{
            var room=plan.rooms().stream().filter(candidate->candidate.id()==record.room()).findFirst();
            if(room.isPresent())showRoom(record,plan,room.orElseThrow());
            else{
                workspace.getTabs().remove(roomTabs.remove(record));
                status.setText("This room is no longer available.");
            }
        });
    }

    private void admissions(){
        run(()->inpatient.admissions(session),rows->{
            page("Admissions","Inpatient encounters, room transfers and discharge clearance");
            var records=table(rows);FlowPane tools=actions();content.getChildren().addAll(RecordInspector.split(records,"Admission details",null,null),tools);
            Consumer<LongConsumer> selection=action->{var row=records.getSelectionModel().getSelectedItem();if(row==null)status.setText("Select an admission first.");else action.accept(Long.parseLong(row.get("Admission")));};
            if(permissions.contains(ADMISSION_TRANSFER)&&permissions.contains(BED_VIEW))tools.getChildren().add(button("Transfer bed",()->selection.accept(id->selectBed("Transfer admission "+id,bed->run(()->{inpatient.transfer(session,id,bed);return true;},r->admissions())))));
            if(permissions.contains(ADMISSION_PREPARE))tools.getChildren().add(button("Prepare discharge",()->selection.accept(this::prepareDischarge)));
            if(permissions.contains(ADMISSION_BILL))tools.getChildren().add(button("View room statement",()->selection.accept(this::roomStatement)));
            if(permissions.contains(ADMISSION_PAYMENT))tools.getChildren().add(button("Settle room charges",()->selection.accept(this::roomPayment)));
            if(permissions.contains(ADMISSION_DISCHARGE))tools.getChildren().add(button("Discharge patient",()->selection.accept(id->{if(confirm("Release the patient and send the bed to cleaning?"))run(()->{inpatient.discharge(session,id);return true;},r->admissions());})));
        });
    }

    private void prepareDischarge(long admission){
        page("Prepare discharge","Admission "+admission+" · Sign the summary and finalize room charges");
        TextArea summary=new TextArea();summary.setPrefRowCount(7);
        content.getChildren().addAll(group("Discharge summary",summary),button("Sign and request clearance",()->{
            String notes=summary.getText();if(confirm("Sign the discharge summary and finalize room charges?"))run(()->{inpatient.prepareDischarge(session,admission,notes);return true;},r->admissions());
        }));
    }

    private void roomStatement(long admission){
        run(()->inpatient.bill(session,admission),statement->{
            StringBuilder text=new StringBuilder("CareOS · Room statement\nAdmission "+admission+"\n\n");
            for(var item:statement.items())text.append(item.get("Room")).append(" / ").append(item.get("Bed")).append(" · ").append(item.get("Days")).append(" days · PHP ").append(pesos(item.get("Centavos"))).append('\n');
            text.append("\nTotal PHP ").append(statement.total()).append("\nPaid PHP ").append(statement.paid()).append("\nOutstanding PHP ").append(statement.outstanding()).append("\n\nSimulated receipts\n");
            for(var p:statement.payments())text.append(p.get("Receipt")).append(" · PHP ").append(pesos(p.get("Centavos"))).append('\n');
            textDialog("Inpatient room statement",text.toString());
        });
    }

    private static BigDecimal pesos(String centavos){return BigDecimal.valueOf(Long.parseLong(centavos),2);}

    private void roomPayment(long admission){
        page("Settle room charges","Admission "+admission+" · Simulated payment");
        TextField amount=field("Amount in Philippine pesos");
        content.getChildren().addAll(button("Review room statement",()->roomStatement(admission)),group("PHP amount",amount),button("Record simulated payment",()->{
            String value=amount.getText();if(confirm("Record the simulated room payment?"))run(()->{
                try{return inpatient.pay(session,admission,new BigDecimal(value));}
                catch(NumberFormatException error){throw new com.careos.exception.CareException("Enter a valid peso amount.");}
            },reference->{textDialog("Simulated room payment receipt",reference);admissions();});
        }));
    }

    private boolean confirm(String text){Alert a=new Alert(Alert.AlertType.CONFIRMATION,text,ButtonType.CANCEL,ButtonType.OK);a.initOwner(stage);a.setHeaderText("Confirm action");style(a);return a.showAndWait().orElse(ButtonType.CANCEL)==ButtonType.OK;}
    private void cancel(long id){if(confirm("Cancel scheduled visit "+id+"?"))run(()->{service.cancel(session,id);return true;},r->visits());}
    private void register(){
        page("Register a patient","Use fictional identities only. Matching name and date of birth trigger a duplicate warning.");
        TextField name=field("Full fictional name"),contact=field("Fictional emergency contact"),allergies=field("Allergy notes or none known");DatePicker dob=new DatePicker(LocalDate.of(2000,1,1));
        content.getChildren().addAll(group("Patient name",name),group("Date of birth",dob),group("Contact",contact),group("Allergies",allergies),button("Register patient",()->{String n=name.getText(),c=contact.getText(),a=allergies.getText();LocalDate d=dob.getValue();run(()->service.register(session,n,d,c,a),id->{book();status.setText("Registered patient MRN-%06d".formatted(id));});}));
    }

    private void inventoryPage(){
        Session current=session;
        run(()->service.inventory(current),records->{
            page("Medicine inventory","Select a batch to preview it. Double-click to open its medicine and stock details.");
            var batches=table(records);
            Consumer<Map<String,String>> open=row->openMedicine(new MedicineRecord(row.get("Batch"),0),false);
            RecordInspector.openOnDoubleClick(batches,open);
            FlowPane tools=actions();
            if(permissions.contains(INVENTORY_RECEIVE)){
                Button add=button("Add medicine or receive stock",()->receiveStock(null));add.getStyleClass().add("primary");
                tools.getChildren().add(add);
            }
            if(!tools.getChildren().isEmpty())content.getChildren().add(tools);
            content.getChildren().add(RecordInspector.split(batches,"Batch preview","Open medicine details",open));
        });
    }

    private void pharmacyPage(){
        Session current=session;
        run(()->service.worklist(current,PHARMACY_VIEW),records->{
            page("Pharmacy","Select a prescription to preview it. Double-click to open its medicine and dispensing details.");
            var orders=table(records);
            Consumer<Map<String,String>> open=row->openMedicine(new MedicineRecord(null,Long.parseLong(row.get("Prescription"))),false);
            RecordInspector.openOnDoubleClick(orders,open);
            content.getChildren().add(RecordInspector.split(orders,"Prescription preview","Open medicine details",open));
        });
    }

    private InventoryService.Details loadMedicine(Session current,MedicineRecord record){
        return record.batch()==null?inventory.prescriptionDetails(current,record.prescription()):inventory.batchDetails(current,record.batch());
    }

    private void openMedicine(MedicineRecord record,boolean reload){
        if(!reload&&medicineTabs.containsKey(record)){workspace.getSelectionModel().select(medicineTabs.get(record));return;}
        Session current=session;
        run(()->loadMedicine(current,record),details->showMedicine(current,record,details));
    }

    private void showMedicine(Session current,MedicineRecord record,InventoryService.Details details){
        String name=details.medicine().name();
        Tab tab=medicineTabs.computeIfAbsent(record,key->{
            String context=key.batch()==null?"Rx #"+key.prescription():key.batch();
            String shortName=name.length()>30?name.substring(0,29)+"…":name;
            Tab created=new Tab(shortName+" · "+context,Glyph.MEDICINE.view());created.setUserData(record);
            created.setTooltip(new Tooltip(name+" · "+context));created.setOnClosed(e->medicineTabs.remove(key));
            workspace.getTabs().add(created);return created;
        });
        VBox body=new VBox(14);body.setPadding(new Insets(17,20,20,20));body.getStyleClass().add("medicine-detail");
        body.getChildren().addAll(label(name,"title"),
            label(record.batch()==null?"Prescription #"+record.prescription():"Inventory batch "+record.batch(),"muted"));
        StackPane picture=new StackPane();picture.getStyleClass().add("medicine-preview");
        picture.setMinSize(230,164);picture.setPrefSize(230,164);
        if(details.image()==null){
            VBox empty=new VBox(8,Glyph.MEDICINE.view(),label("No medicine image available","support"));
            empty.setAlignment(Pos.CENTER);picture.getChildren().add(empty);
        }else{
            var bitmap=new javafx.scene.image.Image(new ByteArrayInputStream(details.image().bytes()),214,150,true,true);
            var image=new javafx.scene.image.ImageView(bitmap);image.getStyleClass().add("medicine-image");
            image.setAccessibleText("Image of "+name);picture.getChildren().add(image);
        }
        Map<String,String> batch=details.selectedBatch()==null?Map.of():details.batches().getFirst();
        VBox facts=new VBox(9);facts.setMaxWidth(Double.MAX_VALUE);HBox.setHgrow(facts,Priority.ALWAYS);
        facts.getChildren().add(label(record.batch()==null?"Prescription details":"Selected batch","panel-title"));
        Map<String,String> values=batch.isEmpty()?details.prescription():batch;
        FlowPane fields=actions();fields.setHgap(20);fields.setVgap(10);
        values.forEach((key,value)->{if(!key.equals("Instructions")&&value!=null)fields.getChildren().add(RecordInspector.fact(key,value));});
        facts.getChildren().add(fields);
        String instructions=values.get("Instructions");
        if(instructions!=null&&!instructions.isBlank())facts.getChildren().add(RecordInspector.fact("Instructions",instructions));
        if(!batch.isEmpty()){
            FlowPane controls=actions();
            if(permissions.contains(INVENTORY_RECEIVE)){
                Button receive=button("Receive stock",()->{
                    var entry=new LinkedHashMap<>(batch);entry.put("Medicine",name);
                    prepareModule("Inventory",Glyph.BOX);receiveStock(entry);
                });controls.getChildren().add(receive);
            }
            if(permissions.contains(MEDICINE_IMAGE_EDIT)){
                Button upload=button(details.image()==null?"Upload image":"Replace image",()->{
                    Path chosen=chooseFile(true);
                    if(chosen!=null)changeMedicinePicture(current,record,chosen);
                });
                controls.getChildren().add(upload);
                if(details.image()!=null)controls.getChildren().add(button("Remove image",()->{
                    if(confirm("Remove the image for "+name+"?"))changeMedicinePicture(current,record,null);
                }));
            }
            if(!controls.getChildren().isEmpty())facts.getChildren().add(controls);
        }
        HBox summary=new HBox(18,picture,facts);summary.getStyleClass().addAll("panel","medicine-overview");
        body.getChildren().add(summary);
        if(record.batch()==null)addMedicineTable(body,"Dispensing history",details.dispensing(),"This prescription has no dispensing record yet.");
        else addMedicineTable(body,"Stock receipt history",details.receipts(),"No manual stock receipts recorded for this batch.");
        if(permissions.contains(INVENTORY_VIEW))addMedicineTable(body,"Inventory batches",details.batches(),"No inventory batches recorded for this medicine.");
        ScrollPane scroll=new ScrollPane(body);scroll.setFitToWidth(true);tab.setContent(scroll);
        workspace.getSelectionModel().select(tab);
    }

    private void addMedicineTable(VBox content,String title,List<Map<String,String>> rows,String empty){
        VBox section=new VBox(9,label(title,"panel-title"));section.getStyleClass().add("panel");
        if(rows.isEmpty())section.getChildren().add(label(empty,"muted"));
        else{
            var table=table(rows);table.setPrefHeight(Math.clamp(40+rows.size()*33,92,230));
            section.getChildren().add(table);
        }
        content.getChildren().add(section);
    }

    private void changeMedicinePicture(Session current,MedicineRecord record,Path chosen){
        run(()->{
            inventory.changeImageContent(current,record.batch(),chosen==null?null:LocalFiles.read(chosen,true));
            return loadMedicine(current,record);
        },details->showMedicine(current,record,details));
    }

    private void receiveStock(Map<String,String> existing){
        Session current=session;
        run(()->inventory.catalog(current),catalog->{
            page(existing==null?"Add medicine or receive stock":"Receive stock · "+existing.get("Batch"),"Save a batch receipt with its quantity, expiration date and price per unit.");
            ComboBox<String> medicine=new ComboBox<>(FXCollections.observableArrayList(catalog.stream().map(InventoryService.Medicine::name).toList()));
            medicine.setEditable(true);medicine.setPromptText("Select a medicine or type a new name");medicine.setPrefWidth(440);
            TextField batch=field("e.g. DEMO-B002"),quantity=field("e.g. 30"),price=field("e.g. 25.00");
            DatePicker expiration=new DatePicker();expiration.setPromptText("Choose a date");
            var image=new javafx.beans.property.SimpleObjectProperty<Path>();
            Label imageName=label("No image selected","muted");
            image.addListener((o,a,b)->imageName.setText(b==null?"No image selected":b.getFileName().toString()));
            if(existing!=null){
                medicine.setValue(existing.get("Medicine"));batch.setText(existing.get("Batch"));
                expiration.setValue(LocalDate.parse(existing.get("Expires")));price.setText(existing.get("Price").replace("PHP ",""));
                medicine.setDisable(true);batch.setDisable(true);expiration.setDisable(true);price.setDisable(true);
            }
            Button save=button("Save stock receipt",()->{
                String name=medicine.getEditor().getText(),number=batch.getText(),count=quantity.getText().strip(),cost=price.getText().strip();LocalDate end=expiration.getValue();
                Path picture=image.get();
                run(()->{
                    try{inventory.receiveWithImage(current,name,number,end,Integer.parseInt(count),new BigDecimal(cost),picture==null?null:com.careos.modules.files.LocalFiles.read(picture,true));}
                    catch(NumberFormatException error){throw new com.careos.exception.CareException("Enter a whole-number quantity and a valid peso price.");}
                    return true;
                },result->inventoryPage());
            });
            save.getStyleClass().add("primary");
            content.getChildren().addAll(group("Medicine",medicine),group("Batch number",batch),group("Expiration date",expiration),group("Units received",quantity),group("Price per unit (PHP)",price));
            if(existing==null&&permissions.contains(MEDICINE_IMAGE_EDIT))
                content.getChildren().add(group("Medicine image (optional, PNG or JPEG up to 5 MB)",
                    actions(button("Choose image…",()->{Path chosen=chooseFile(true);if(chosen!=null)image.set(chosen);}),button("Clear image",()->image.set(null)),imageName)));
            content.getChildren().add(actions(save,button("Back to inventory",this::inventoryPage)));
        });
    }

    private void accounts(){
        Session current=session;
        run(()->administration.accounts(current),directory->{
            page("Employee accounts","Register staff and inspect existing accounts.");
            Button create=button("Register employee account",()->accountForm(directory));create.getStyleClass().add("primary");
            Button department=button("Add department",()->{
                TextInputDialog dialog=new TextInputDialog();dialog.initOwner(stage);dialog.setTitle("Add department");dialog.setHeaderText("New department name");style(dialog);
                dialog.showAndWait().ifPresent(name->run(()->administration.createDepartment(current,name),id->accounts()));
            });
            content.getChildren().addAll(actions(create,button("Registration requests",()->navigate("Registration requests")),department),RecordInspector.split(table(directory.accounts()),"Employee account",null,null));
        });
    }

    private void registrationRequests(){
        record ReviewData(List<Map<String,String>> requests,AccessAdministration.AccountDirectory accounts){}
        Session current=session;
        run(()->new ReviewData(registrations.requests(current),administration.accounts(current)),data->{
            page("Registration requests","Review employee requests and assign a department and role before granting access.");
            var records=table(data.requests());
            records.setPlaceholder(label("No registration requests have been submitted.","muted"));
            if(selectedRegistration!=null)data.requests().stream().filter(request->Long.parseLong(request.get("Request"))==selectedRegistration)
                .findFirst().ifPresent(records.getSelectionModel()::select);
            ComboBox<AccessAdministration.Department> departments=new ComboBox<>(FXCollections.observableArrayList(data.accounts().departments()));
            departments.setPromptText("Choose a department");
            ComboBox<Role> roles=rolePicker(data.accounts().registrableRoles());
            Button approve=button("Approve selected request",()->{
                var request=records.getSelectionModel().getSelectedItem();
                AccessAdministration.Department department=departments.getValue();Role role=roles.getValue();
                if(request==null||department==null||role==null)return;
                long id=Long.parseLong(request.get("Request"));
                if(confirm("Approve "+request.get("Name")+" as "+role.label()+" in "+department.name()+"?"))
                    run(()->registrations.approve(current,id,department.id(),role),employee->registrationRequests());
            });
            approve.getStyleClass().add("primary");
            Button decline=button("Decline selected request",()->{
                var request=records.getSelectionModel().getSelectedItem();if(request==null)return;
                long id=Long.parseLong(request.get("Request"));if(confirm("Decline the registration request for "+request.get("Name")+"?"))
                    run(()->{registrations.decline(current,id);return true;},saved->registrationRequests());
            });
            var pending=javafx.beans.binding.Bindings.createBooleanBinding(()->{
                var row=records.getSelectionModel().getSelectedItem();return row!=null&&"PENDING".equals(row.get("Status"));
            },records.getSelectionModel().selectedItemProperty());
            approve.disableProperty().bind(pending.not().or(departments.valueProperty().isNull()).or(roles.valueProperty().isNull()));
            decline.disableProperty().bind(pending.not());
            content.getChildren().addAll(RecordInspector.split(records,"Request details",null,null),
                actions(group("Department",departments),group("Role to grant",roles)),actions(approve,decline));
        });
    }

    private void accountForm(AccessAdministration.AccountDirectory directory){
        page("Register employee account","Create a login and assign a primary role and department.");
        TextField name=field("Full employee name"),username=field("Username"),email=field("Employee email address");
        ComboBox<AccessAdministration.Department> departments=new ComboBox<>(FXCollections.observableArrayList(directory.departments()));
        ComboBox<Role> roles=rolePicker(directory.registrableRoles());
        departments.setPromptText("Choose a department");
        PasswordField password=new PasswordField();password.setPromptText("At least 12 characters");
        PasswordField confirmation=new PasswordField();confirmation.setPromptText("Repeat the password");
        Label notice=label("","support");
        Button save=button("Create account",()->{
            if(departments.getValue()==null||roles.getValue()==null){notice.setText("Choose a department and role.");return;}
            if(!password.getText().equals(confirmation.getText())){notice.setText("The passwords do not match.");return;}
            String employee=name.getText(),login=username.getText(),address=email.getText();Role role=roles.getValue();long department=departments.getValue().id();
            char[] secret=password.getText().toCharArray();Session current=session;
            run(()->administration.createAccount(current,employee,login,address,department,role,secret),id->{password.clear();confirmation.clear();accounts();});
        });
        save.getStyleClass().add("primary");
        content.getChildren().addAll(group("Employee name",name),group("Username",username),group("Email",email),actions(group("Department",departments),group("Primary role",roles)),
            group("Password",password),group("Confirm password",confirmation),notice,actions(save,button("Back to accounts",this::accounts)));
    }

    private ComboBox<Role> rolePicker(List<Role> options){
        ComboBox<Role> roles=new ComboBox<>(FXCollections.observableArrayList(options));
        roles.setConverter(new javafx.util.StringConverter<>(){
            public String toString(Role role){return role==null?"":role.label();}
            public Role fromString(String text){return null;}
        });
        roles.setPromptText("Choose a role");return roles;
    }
    private void book(){
        record BookingData(List<Patient> patients,List<Doctor> doctors){}
        run(()->new BookingData(service.patients(session,""),service.doctors(session)),data->{
            page("Book an appointment","30-minute appointments · Doctor and patient conflicts are checked before saving.");
            ComboBox<Patient> patients=new ComboBox<>(FXCollections.observableArrayList(data.patients()));patients.setPrefWidth(550);patients.getSelectionModel().selectFirst();
            TextField search=field("Search patient name");Button find=button("Search",()->{String q=search.getText();run(()->service.patients(session,q),p->{patients.setItems(FXCollections.observableArrayList(p));patients.getSelectionModel().selectFirst();});});
            ComboBox<Doctor> doctors=new ComboBox<>(FXCollections.observableArrayList(data.doctors()));doctors.getSelectionModel().selectFirst();
            DatePicker date=new DatePicker(LocalDate.now().plusDays(1));ComboBox<String> time=new ComboBox<>();for(int h=8;h<18;h++){time.getItems().add("%02d:00".formatted(h));time.getItems().add("%02d:30".formatted(h));}time.setValue("09:00");
            content.getChildren().addAll(actions(search,find),group("Patient",patients),group("Doctor · General Medicine",doctors),group("Date",date),group("Time · local workstation time",time),button("Save appointment",()->{Patient p=patients.getValue();Doctor d=doctors.getValue();LocalDate day=date.getValue();String tm=time.getValue();run(()->{if(p==null||d==null||day==null)throw new com.careos.exception.CareException("Select a patient, doctor, and date.");return service.book(session,p.id(),d.id(),LocalDateTime.of(day,LocalTime.parse(tm)));},id->{selectedVisit=id;visits();});}));
        });
    }
    private void vitals(long id){
        page("Nurse assessment · visit "+id,"These fields record observations only. CareOS does not interpret medical urgency.");
        String[] titles={"Heart rate · bpm","Systolic · mmHg","Diastolic · mmHg","Temperature · °C","Respiratory rate · /min","Oxygen saturation · %","Weight · kg","Height · cm"};List<TextField> fields=new ArrayList<>();
        for(String title:titles){TextField f=field("Enter observation");fields.add(f);content.getChildren().add(group(title,f));}
        content.getChildren().add(button("Save assessment",()->{List<String> values=fields.stream().map(TextField::getText).toList();run(()->{try{service.recordVitals(session,id,new CareService.Vitals(Integer.parseInt(values.get(0)),Integer.parseInt(values.get(1)),Integer.parseInt(values.get(2)),new BigDecimal(values.get(3)),Integer.parseInt(values.get(4)),Integer.parseInt(values.get(5)),new BigDecimal(values.get(6)),new BigDecimal(values.get(7))));}catch(NumberFormatException e){throw new com.careos.exception.CareException("Enter numeric values in all eight vital sign fields.");}return true;},r->visits());}));
    }
    private void consultation(long id){
        Session current=session;
        run(()->inventory.catalog(current),catalog->{
            page("Consultation · visit "+id,"Review the medical timeline before entering fictional findings.");
            TextField symptoms=field("Fictional symptoms"),diagnosis=field("Doctor-entered fictional diagnosis");
            TextArea notes=new TextArea();notes.setPrefRowCount(4);
            CheckBox prescribe=new CheckBox("Add a simulated prescription");
            ComboBox<InventoryService.Medicine> medicine=new ComboBox<>(FXCollections.observableArrayList(catalog));
            catalog.stream().filter(item->item.id()==1L).findFirst().ifPresent(medicine::setValue);
            medicine.setPromptText("Choose a catalog medicine");medicine.disableProperty().bind(prescribe.selectedProperty().not());
            TextField quantity=field("Units");quantity.setText("2");quantity.disableProperty().bind(prescribe.selectedProperty().not());
            CheckBox lab=new CheckBox("Request demo laboratory panel · PHP 350.00");
            Button save=button("Complete consultation",()->{
                String symptomsText=symptoms.getText(),diagnosisText=diagnosis.getText(),noteText=notes.getText(),units=quantity.getText().strip();
                InventoryService.Medicine choice=medicine.getValue();boolean addMedicine=prescribe.isSelected(),addLab=lab.isSelected();
                if(confirm("Save this consultation and its selected orders?"))run(()->{
                    if(addMedicine&&choice==null)throw new com.careos.exception.CareException("Select a medicine for the prescription.");
                    try{service.consult(current,id,symptomsText,diagnosisText,noteText,addMedicine?choice.id():null,addMedicine?Integer.parseInt(units):0,addLab);}
                    catch(NumberFormatException error){throw new com.careos.exception.CareException("Enter a whole-number prescription quantity.");}
                    return true;
                },r->visits());
            });
            content.getChildren().addAll(button("Review timeline",()->timeline(id)),group("Symptoms",symptoms),group("Diagnosis",diagnosis),group("Treatment notes",notes),prescribe,
                actions(group("Medicine",medicine),group("Units",quantity)),lab,label("Consultation charge: PHP 500.00. Medicine is charged when dispensed.","help"),save);
        });
    }
    private void laboratory(long id){page("Release laboratory result · visit "+id,"Enter a fictional result. Released results appear in the authorized clinical record.");TextArea result=new TextArea();result.setPrefRowCount(6);content.getChildren().addAll(group("Result",result),button("Release result",()->{String text=result.getText();if(confirm("Release this fictional laboratory result?"))run(()->{service.releaseLab(session,id,text);return true;},r->visits());}));}
    private void timeline(long id){run(()->service.timeline(session,id),rows->{Dialog<Void> dialog=new Dialog<>();dialog.initOwner(stage);dialog.setTitle("Patient medical timeline · visit "+id);dialog.getDialogPane().setContent(table(rows));dialog.getDialogPane().setPrefSize(1000,520);dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);style(dialog);dialog.show();});}
    private void bill(long id){run(()->service.bill(session,id),text->textDialog("Itemized bill and simulated receipts",text));}
    private void textDialog(String title,String text){Dialog<Void> d=new Dialog<>();d.initOwner(stage);d.setTitle(title);TextArea area=new TextArea(text);area.setEditable(false);area.setWrapText(true);d.getDialogPane().setContent(area);d.getDialogPane().setPrefSize(700,550);d.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);style(d);d.show();}
    private void payment(long id){page("Simulated payment · visit "+id,"No funds move. Partial payments are supported. Review the bill before entering the amount.");TextField amount=field("PHP amount, e.g. 900.00");content.getChildren().addAll(button("Review bill",()->bill(id)),group("Amount in Philippine pesos",amount),button("Record payment and generate receipt",()->{String value=amount.getText();if(confirm("Record a simulated payment of PHP "+value+"?"))run(()->{try{return service.pay(session,id,new BigDecimal(value));}catch(NumberFormatException e){throw new com.careos.exception.CareException("Enter a valid peso amount.");}},receipt->{textDialog("Simulated receipt",receipt);visits();});}));}
    private void style(Dialog<?> dialog){
        var pane=dialog.getDialogPane();
        String stylesheet=getClass().getResource("/styles/careos.css").toExternalForm();
        if(!pane.getStylesheets().contains(stylesheet))pane.getStylesheets().add(stylesheet);
        pane.getStyleClass().remove("light");if(!dark)pane.getStyleClass().add("light");
    }

    private void commands(){
        if(session==null||busy)return;
        if(searchOverlay!=null){searchOverlay.focus();return;}
        Session current=session;
        boolean findPatients=permissions.contains(PATIENT_VIEW),findDoctors=permissions.contains(DOCTOR_DIRECTORY);
        var priorFocus=stage.getScene().getFocusOwner();
        searchOverlay=new WorkspaceSearch(query->pages().stream()
            .filter(page->page.toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT)))
            .sorted(Comparator.comparing((String page)->!page.toLowerCase(Locale.ROOT).startsWith(query.toLowerCase(Locale.ROOT))))
            .map(page->new WorkspaceSearch.Result(page,"Workspace page",Glyph.LIST,()->navigate(page))).toList(),
            query->CompletableFuture.supplyAsync(()->{
                var found=new ArrayList<WorkspaceSearch.Result>();
                if(findPatients)for(var patient:service.patients(current,query,8)){
                    found.add(new WorkspaceSearch.Result(patient.name(),"Patient · "+patient.mrn(),Glyph.PEOPLE,()->openPatient(patient)));
                }
                if(findDoctors)doctors.list(current).stream()
                    .filter(row->(row.get("Name")+" "+row.get("Specialty")).toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT)))
                    .limit(6).forEach(row->found.add(new WorkspaceSearch.Result(row.get("Name"),"Clinician · "+row.get("Specialty"),Glyph.PEOPLE,
                        ()->openDoctor(Long.parseLong(row.get("Doctor")),false))));
                return found;
            },worker),()->{
                desktop.getChildren().remove(searchOverlay);searchOverlay=null;
                root.setDisable(false);if(priorFocus!=null)priorFocus.requestFocus();
            },reducedMotion);
        root.setDisable(true);desktop.getChildren().add(searchOverlay);searchOverlay.focus();
    }

    private void accessAdmin(){
        Session current=session;
        run(()->administration.catalog(current),catalog->{
            page("Roles and permissions","Choose a person or custom role, then check the allowed actions and scopes.");
            ComboBox<AccessAdministration.EmployeeAccount> employee=new ComboBox<>(FXCollections.observableArrayList(catalog.employees()));
            ComboBox<AccessAdministration.RoleEntry> role=new ComboBox<>(FXCollections.observableArrayList(catalog.roles()));
            catalog.employees().stream().filter(account->!account.username().equalsIgnoreCase("administrator")).findFirst()
                .ifPresentOrElse(employee::setValue,employee.getSelectionModel()::selectFirst);
            role.getSelectionModel().selectFirst();
            TextField duplicate=field("Name for duplicated role");
            VBox editor=new VBox(8);
            Consumer<Boolean> checklist=individual->{
                var account=employee.getValue();var selected=role.getValue();
                if(individual&&account==null||!individual&&selected==null)return;
                long id=individual?account.id():selected.id();
                String title=individual?account.username():selected.name();
                showChecklist(current,editor,id,individual,title);
            };
            Consumer<Boolean> membership=add->{var account=employee.getValue();var selected=role.getValue();if(account==null||selected==null)return;
                if(confirm((add?"Assign ":"Revoke ")+selected.name()+ (add?" to ":" from ")+account.username()+"?"))run(()->{administration.assign(current,account.id(),selected.id(),add);return true;},r->checklist.accept(true));};
            content.getChildren().addAll(actions(group("Employee",employee),group("Role",role)),
                actions(button("Employee checklist",()->checklist.accept(true)),button("Role checklist",()->checklist.accept(false)),
                    button("Assign role",()->membership.accept(true)),button("Revoke role",()->membership.accept(false))),
                actions(duplicate,button("Duplicate selected role",()->{var base=role.getValue();String name=duplicate.getText();if(base!=null)run(()->{administration.duplicate(current,base.id(),name);return true;},r->accessAdmin());})),editor);
            checklist.accept(true);
        });
    }

    private void showChecklist(Session current,VBox editor,long id,boolean individual,String title){
        run(()->administration.checklist(current,id,individual),data->{
            Runnable refresh=()->showChecklist(current,editor,id,individual,title);
            Runnable reset=individual?()->{
                if(confirm("Reset "+title+" to their assigned role permissions?"))
                    run(()->{administration.resetEmployeeChecklist(current,id);return true;},done->refresh.run());
            }:null;
            editor.getChildren().setAll(new PermissionChecklistView(title,data,checked->
                run(()->{administration.saveChecklist(current,id,individual,data.selected(),checked);return true;},done->refresh.run()),reset));
        });
    }

    @Override public void close(){idle.stop();launch.stop();notificationPoll.stop();clearNotificationToast();liveWorker.shutdownNow();if(chat!=null)chat.dispose();if(publicQueue!=null)publicQueue.close();Session current=session;session=null;if(current!=null)worker.execute(()->auth.logout(current));worker.shutdown();}
}

