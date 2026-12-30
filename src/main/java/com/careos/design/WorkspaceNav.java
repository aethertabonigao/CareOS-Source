package com.careos.design;

import com.careos.security.Permission;
import javafx.geometry.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.util.*;
import java.util.function.Consumer;
import static com.careos.security.Permission.*;

public final class WorkspaceNav extends VBox {
    public static final String DASHBOARD="Main Dashboard";
    public record Route(String group,String title,Glyph icon,Permission permission) {}
    public static final List<Route> ROUTES=List.of(
        new Route("Workspace",DASHBOARD,Glyph.HOME,DASHBOARD_VIEW),
        new Route("Patient care","Patient directory",Glyph.PEOPLE,PATIENT_VIEW),
        new Route("Patient care","Doctor directory",Glyph.PEOPLE,DOCTOR_DIRECTORY),
        new Route("Patient care","Register patient",Glyph.ADD,PATIENT_CREATE),
        new Route("Patient care","Book appointment",Glyph.CALENDAR,APPOINTMENT_BOOK),
        new Route("Patient care","Visits",Glyph.LIST,VISIT_VIEW),
        new Route("Patient care","Admissions",Glyph.BED,ADMISSION_VIEW),
        new Route("Hospital operations","Laboratory",Glyph.LAB,LAB_VIEW),
        new Route("Hospital operations","Pharmacy",Glyph.MEDICINE,PHARMACY_VIEW),
        new Route("Hospital operations","Inventory",Glyph.BOX,INVENTORY_VIEW),
        new Route("Hospital operations","Hospital building",Glyph.MAP,BED_VIEW),
        new Route("Hospital operations","Patient billing",Glyph.BILL,BILL_VIEW),
        new Route("Administration","Employee directory",Glyph.PEOPLE,WORKFORCE_VIEW),
        new Route("Administration","Accounts",Glyph.ADD,ACCESS_MANAGE),
        new Route("Administration","Registration requests",Glyph.PEOPLE,ACCESS_MANAGE),
        new Route("Administration","Roles and permissions",Glyph.SHIELD,ACCESS_MANAGE),
        new Route("Administration","Audit log",Glyph.LOG,AUDIT_VIEW)
    );
    private final Set<String> pins;
    private final List<String> recent;
    private final Set<String> collapsed=new HashSet<>();
    private final List<Route> allowed;
    private final Consumer<String> navigate;
    private final Runnable goHome;
    private final Runnable settings;
    private final Consumer<Boolean> compactChanged;
    private final VBox sections=new VBox(9);
    private final ScrollPane scroll=new ScrollPane(sections);
    private final HBox header=new HBox(4);
    private final VBox footer=new VBox(5);
    private final Button toggle=new Button();
    private final Button identity=new Button();
    private final String username;
    private String active=DASHBOARD;
    private boolean compact;
// test
// version 3
    public WorkspaceNav(Set<Permission> grants,Set<String> pins,List<String> recent,String username,
            Consumer<String> navigate,Runnable goHome,Runnable settings,Consumer<Boolean> compactChanged,boolean compact){
        this.pins=pins;this.recent=recent;this.username=username;this.navigate=navigate;this.goHome=goHome;
        this.settings=settings;this.compactChanged=compactChanged;
        allowed=ROUTES.stream().filter(route->grants.contains(route.permission())).toList();
        getStyleClass().add("sidebar");setSpacing(12);setPadding(new Insets(14,10,12,10));
        header.setAlignment(Pos.CENTER_LEFT);
        header.setMinHeight(42);
        toggle.getStyleClass().addAll("quiet-button","rail-toggle");toggle.setAccessibleText("Toggle sidebar");
        toggle.setTooltip(new Tooltip("Toggle sidebar"));toggle.setOnAction(e->{setCompact(!this.compact);this.compactChanged.accept(this.compact);});
        scroll.getStyleClass().add("rail-scroll");scroll.setFitToWidth(true);scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        VBox.setVgrow(scroll,Priority.ALWAYS);footer.getStyleClass().add("rail-footer");
        identity.getStyleClass().add("rail-brand");identity.setAccessibleText("CareOS home");identity.setTooltip(new Tooltip("Open Main Dashboard"));
        identity.setOnAction(e->goHome.run());identity.setMaxWidth(Double.MAX_VALUE);HBox.setHgrow(identity,Priority.ALWAYS);
        header.getChildren().addAll(identity,toggle);
        getChildren().addAll(header,scroll,footer);setCompact(compact);
    }

    public void select(String title){
        active=title;
        if(!title.equals("Settings")&&!title.equals(DASHBOARD)){
            recent.remove(title);recent.addFirst(title);
            if(recent.size()>5)recent.removeLast();
        }
        render();
    }

    public boolean pinnable(){return allowed.stream().anyMatch(route->route.title().equals(active)&&!active.equals(DASHBOARD));}
    public boolean pinned(){return pins.contains(active);}
    public void pin(){if(!pinnable())return;if(!pins.remove(active))pins.add(active);render();}

    public void setCompact(boolean compact){
        this.compact=compact;
        setPrefWidth(compact?88:218);setMaxWidth(compact?88:218);
        identity.setGraphic(compact?Brand.symbol(25):Brand.lockup(31));
        toggle.setGraphic((compact?Glyph.RIGHT:Glyph.LEFT).view());
        render();
    }

    private void render(){
        double position=scroll.getVvalue();sections.getChildren().clear();
        allowed.stream().filter(r->r.title().equals(DASHBOARD)).findFirst().ifPresent(route->sections.getChildren().add(item(route)));
        if(!compact){
            List<Route> pinned=allowed.stream().filter(route->!route.title().equals(DASHBOARD)&&pins.contains(route.title())).toList();
            if(!pinned.isEmpty())group("Pinned",pinned);
        }
        Map<String,List<Route>> groups=new LinkedHashMap<>();
        allowed.stream().filter(route->!route.title().equals(DASHBOARD)).forEach(route->groups.computeIfAbsent(route.group(),key->new ArrayList<>()).add(route));
        groups.forEach(this::group);scroll.setVvalue(position);
        Button openSettings=new Button(compact?"":"Settings",Glyph.SETTINGS.view());
        configure(openSettings,"Settings",settings);
        if(compact)footer.getChildren().setAll(openSettings);
        else {
            MenuButton history=new MenuButton("Recent pages",Glyph.HISTORY.view());history.getStyleClass().add("recent-menu");history.setMaxWidth(Double.MAX_VALUE);
            for(String title:recent)if(allowed.stream().anyMatch(route->route.title().equals(title))){
                MenuItem entry=new MenuItem(title);entry.setOnAction(e->navigate.accept(title));history.getItems().add(entry);
            }
            history.setVisible(!history.getItems().isEmpty());history.setManaged(history.isVisible());
            Label account=new Label(username);account.getStyleClass().add("rail-account");
            footer.getChildren().setAll(history,openSettings,account);
        }
    }

    private void group(String name,List<Route> entries){
        VBox block=new VBox(2);block.getStyleClass().add("rail-group");
        if(!compact){
            Button heading=new Button(name,(collapsed.contains(name)?Glyph.RIGHT:Glyph.DOWN).view());
            heading.getStyleClass().add("nav-heading");heading.setMaxWidth(Double.MAX_VALUE);heading.setContentDisplay(ContentDisplay.RIGHT);
            heading.setOnAction(event->{if(!collapsed.add(name))collapsed.remove(name);render();});block.getChildren().add(heading);
        }
        if(compact||!collapsed.contains(name))entries.forEach(route->block.getChildren().add(item(route)));
        sections.getChildren().add(block);
    }

    private Button item(Route route){
        Button item=new Button(compact?"":route.title(),route.icon().view());
        configure(item,route.title(),()->navigate.accept(route.title()));
        return item;
    }

    private void configure(Button button,String title,Runnable action){
        button.setAccessibleText(title);button.setTooltip(new Tooltip(title));button.setMaxWidth(Double.MAX_VALUE);
        button.getStyleClass().add("nav-item");
        if(compact)button.getStyleClass().add("nav-compact");
        if(title.equals(active))button.getStyleClass().add("nav-active");
        button.setOnAction(event->action.run());
    }
}
