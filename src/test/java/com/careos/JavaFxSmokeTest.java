package com.careos;

import com.careos.database.Database;
import com.careos.security.AuthenticationService;
import com.careos.service.CareService;
import com.careos.view.CareView;
import com.careos.modules.dashboard.DashboardService;
import com.careos.modules.administration.AccessAdministration;
import com.careos.modules.administration.EmployeeRegistration;
import com.careos.modules.notifications.NotificationInbox;
import com.careos.modules.patients.PatientRecords;
import com.careos.modules.pharmacy.InventoryService;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.image.WritableImage;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import java.awt.image.BufferedImage;
import java.time.LocalDate;
import javax.imageio.ImageIO;

@EnabledOnOs(OS.WINDOWS)
class JavaFxSmokeTest {
    @TempDir Path folder;
    Stage stage;CareView view;
    <T> T fx(Callable<T> task)throws Exception {FutureTask<T> f=new FutureTask<>(task);Platform.runLater(f);return f.get(20,TimeUnit.SECONDS);}
    void await(BooleanSupplier condition)throws Exception {long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(25);while(System.nanoTime()<until){if(fx(condition::getAsBoolean))return;Thread.sleep(50);}fail("Timed out waiting for JavaFX UI");}
    boolean text(String text){return stage.getScene().getRoot().lookupAll(".label").stream().anyMatch(n->n instanceof Label l&&l.getText().equals(text));}
    Button button(String text){return stage.getScene().getRoot().lookupAll(".button").stream().filter(n->n instanceof Button b&&b.getText().equals(text)).map(n->(Button)n).findFirst().orElseThrow();}
    Button nav(String title){return stage.getScene().getRoot().lookupAll(".nav-item").stream().filter(n->title.equals(n.getAccessibleText())).map(n->(Button)n).findFirst().orElseThrow();}
    TextField field(String prompt){return stage.getScene().getRoot().lookupAll(".text-field").stream().filter(n->n instanceof TextField f&&prompt.equals(f.getPromptText())).map(n->(TextField)n).findFirst().orElseThrow();}
    ComboBox<?> choice(String prompt){return stage.getScene().getRoot().lookupAll(".combo-box").stream().filter(n->n instanceof ComboBox<?> c&&prompt.equals(c.getPromptText())).map(n->(ComboBox<?>)n).findFirst().orElseThrow();}
    void accountAction(String action){
        MenuButton account=(MenuButton)stage.getScene().getRoot().lookup("#account-menu");
        account.show();MenuItem choice=account.getItems().stream().filter(item->action.equals(item.getText())).findFirst().orElseThrow();
        account.hide();choice.fire();
    }
    void key(Node target,KeyCode code,boolean ctrl){
        target.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED,"","",code,false,ctrl,false,false));
    }
    void closeHelp(){
        var pane=javafx.stage.Window.getWindows().stream().filter(w->w.isShowing()&&w!=stage)
            .map(w->w.getScene().getRoot()).filter(n->n.getStyleClass().contains("help-dialog"))
            .map(DialogPane.class::cast).findFirst().orElseThrow();
        assertEquals("How to use CareOS",pane.getHeaderText());
        ((Button)pane.lookupButton(ButtonType.CLOSE)).fire();
    }
    TabPane workspaceTabs(){return (TabPane)stage.getScene().lookup(".workspace-tabs");}
    boolean activeTabHasRows(){
        return workspaceTabs().getSelectionModel().getSelectedItem().getContent().lookupAll(".table-row-cell").stream()
            .anyMatch(n->n instanceof TableRow<?> row&&!row.isEmpty());
    }
    void click(Node node,int count){
        node.fireEvent(new javafx.scene.input.MouseEvent(javafx.scene.input.MouseEvent.MOUSE_CLICKED,2,2,2,2,
            javafx.scene.input.MouseButton.PRIMARY,count,false,false,false,false,true,false,false,false,false,true,null));
    }
    void selectThenOpenFirstRow(){
        var tabs=workspaceTabs();
        var module=tabs.getSelectionModel().getSelectedItem();int count=tabs.getTabs().size();
        TableRow<?> row=module.getContent().lookupAll(".table-row-cell").stream()
            .filter(n->n instanceof TableRow<?> candidate&&!candidate.isEmpty()).map(TableRow.class::cast).findFirst().orElseThrow();
        row.getTableView().getSelectionModel().select(row.getIndex());click(row,1);
        assertTrue(row.isSelected());assertSame(module,tabs.getSelectionModel().getSelectedItem());assertEquals(count,tabs.getTabs().size());
        assertFalse(stage.getScene().getRoot().lookup(".app").isDisabled());
        click(row,2);
    }
    void snapshot(String file)throws Exception {
        // Let the 140 ms page transition settle before capturing visual evidence.
        Thread.sleep(200);
        fx(()->{stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();WritableImage image=stage.getScene().snapshot(null);BufferedImage out=new BufferedImage((int)image.getWidth(),(int)image.getHeight(),BufferedImage.TYPE_INT_ARGB);for(int y=0;y<out.getHeight();y++)for(int x=0;x<out.getWidth();x++)out.setRGB(x,y,image.getPixelReader().getArgb(x,y));Files.createDirectories(Path.of("target","ui-smoke"));ImageIO.write(out,"png",Path.of("target","ui-smoke",file).toFile());return null;});
    }
    @Test void loginNavigationAndThemesRenderForEmployeeRoles()throws Exception {
        CountDownLatch started=new CountDownLatch(1);Platform.startup(()->{Platform.setImplicitExit(false);started.countDown();});assertTrue(started.await(10,TimeUnit.SECONDS));
        Database db=new TestDatabase(folder.resolve("ui.db"));db.initialize(true);AuthenticationService auth=new AuthenticationService(db);
        var demoAdmin=auth.login("administrator","CareOS-Demo!2026".toCharArray());
        var demoPharmacist=auth.login("pharmacist","CareOS-Demo!2026".toCharArray());
        var demoPhoto=ProfileChatTest.fixturePhoto();
        new com.careos.modules.dashboard.EmployeeProfiles(db,auth).changePhoto(demoAdmin,demoPhoto);
        var demoInventory=new InventoryService(db,auth);
        for(var batch:new CareService(db,auth).inventory(demoPharmacist))
            demoInventory.changeImageContent(demoPharmacist,batch.get("Batch"),demoPhoto);
        db.transaction(c->{
            com.careos.repository.Store.execute(c,"""
                INSERT INTO prescriptions(appointment_id,author_id,medicine_id,quantity,instructions)
                SELECT id,doctor_id,1,2,'Fictional instructions for the CareOS demo' FROM appointments WHERE id=1
                """);
            return null;
        });
        try {
            long opening=fx(()->{stage=new Stage();view=new CareView(stage,auth,new CareService(db,auth),new DashboardService(db,auth),new AccessAdministration(db,auth),new com.careos.modules.inpatient.InpatientService(db,auth),new com.careos.modules.dashboard.WorkspacePreferences(db,auth),new PatientRecords(db,auth),new InventoryService(db,auth),new com.careos.modules.dashboard.EmployeeProfiles(db,auth),new com.careos.modules.chat.StaffChat(db,auth),new EmployeeRegistration(db,auth),new NotificationInbox(db,auth),
                new com.careos.modules.inpatient.HospitalLayout(db,auth),new com.careos.modules.patients.PatientFiles(db,auth),new com.careos.modules.administration.DoctorDirectory(db,auth));view.initialize(()->{});return System.nanoTime();});
            fx(()->{
                Node tile=stage.getScene().getRoot().lookup(".launch-screen .brand-tile"),mark=tile.lookup(".brand-mark");
                var tileBounds=tile.localToScene(tile.getBoundsInLocal());var markBounds=mark.localToScene(mark.getBoundsInLocal());
                assertEquals(tileBounds.getCenterX(),markBounds.getCenterX(),1.0);assertEquals(tileBounds.getCenterY(),markBounds.getCenterY(),1.0);return null;
            });
            await(()->stage.getScene().lookup(".launch-track")!=null&&stage.getScene().lookup(".launch-track").getOpacity()>.85);
            snapshot("careos-polish-launch.png");await(()->text("Sign in to CareOS"));
            assertTrue(System.nanoTime()-opening>=TimeUnit.MILLISECONDS.toNanos(4750));
            fx(()->{
                assertTrue(stage.getScene().getRoot().lookupAll(".button").stream()
                    .noneMatch(n->n instanceof Button b&&"Pause motion".equals(b.getText())));
                Button help=(Button)stage.getScene().lookup("#sign-in-help");
                assertEquals("",help.getText());assertEquals("Help",help.getAccessibleText());
                assertTrue(help.localToScene(help.getBoundsInLocal()).getMinX()>stage.getScene().getWidth()-85);
                assertTrue(help.localToScene(help.getBoundsInLocal()).getMinY()>stage.getScene().getHeight()-110);
                help.fire();return null;
            });
            fx(()->{closeHelp();return null;});
            snapshot("careos-profile-sign-in.png");
            fx(()->{
                assertInstanceOf(javafx.scene.effect.DropShadow.class,stage.getScene().lookup(".login-brand").getEffect());
                assertInstanceOf(javafx.scene.effect.DropShadow.class,stage.getScene().lookup(".login-form").getEffect());
                return null;
            });
            fx(()->{button("Request an employee account").fire();return null;});await(()->text("Request a CareOS account"));
            snapshot("careos-05-registration.png");
            fx(()->{
                field("Full name").setText("Fictional Signup Nurse");field("Choose a username").setText("signup.nurse");field("Work email").setText("signup.nurse@careos.example");
                field("Choose a password").setText("Signup-Test!2026");field("Repeat the password").setText("Signup-Test!2026");
                button("Send registration request").fire();return null;
            });await(()->text("Sign in to CareOS"));
            assertThrows(com.careos.exception.CareException.class,()->auth.login("signup.nurse","Signup-Test!2026".toCharArray()));
            for(String name:new String[]{"receptionist","nurse","doctor","lab","pharmacist","cashier","administrator"}){
                fx(()->{for(Node n:stage.getScene().getRoot().lookupAll(".text-field")){if(n instanceof PasswordField p)p.setText("CareOS-Demo!2026");else if(n instanceof TextField t&&t.getPromptText().equals("Username or email"))t.setText(name);}button("Sign in  →").fire();return null;});
                await(()->text("Main Dashboard")&&stage.getScene().lookup("#dashboard-clock")!=null);
                if(name.equals("administrator")){
                    String now=fx(()->((Label)stage.getScene().lookup("#dashboard-clock")).getText());
                    await(()->!now.equals(((Label)stage.getScene().lookup("#dashboard-clock")).getText()));
                    fx(()->{key(stage.getScene().getRoot(),KeyCode.F1,false);return null;});
                    fx(()->{closeHelp();return null;});
                    Thread.sleep(500);
                    snapshot("careos-dashboard-home.png");
                    fx(()->{key(stage.getScene().getRoot(),KeyCode.K,true);return null;});
                    await(()->stage.getScene().lookup(".search-surface")!=null);
                    fx(()->{field("Search patients, staff, or workspace pages").setText("Maya Demo Santos");return null;});
                    await(()->stage.getScene().getRoot().lookupAll(".search-result-title").stream()
                        .anyMatch(node->node instanceof Label label&&label.getText().equals("Maya Demo Santos")));
                    snapshot("careos-workspace-search.png");
                    fx(()->{key(field("Search patients, staff, or workspace pages"),KeyCode.ENTER,false);return null;});
                    await(()->stage.getScene().lookup(".search-surface")==null&&text("Patient information"));
                    fx(()->{nav("Main Dashboard").fire();return null;});
                    await(()->text("Main Dashboard")&&!stage.getScene().getRoot().lookup(".app").isDisabled());
                    fx(()->{
                        var toggle=(Button)stage.getScene().getRoot().lookup(".rail-toggle");
                        var parent=toggle.getParent();double y=toggle.localToScene(toggle.getBoundsInLocal()).getMinY();
                        toggle.fire();stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();
                        assertSame(parent,toggle.getParent());assertEquals(y,toggle.localToScene(toggle.getBoundsInLocal()).getMinY(),1.0);return null;
                    });snapshot("careos-05-compact.png");
                    fx(()->{((Button)stage.getScene().getRoot().lookup(".rail-toggle")).fire();return null;});
                    fx(()->{((Button)stage.getScene().getRoot().lookup("#notification-bell")).fire();return null;});await(()->text("New staff registration"));
                    snapshot("careos-05-notifications.png");
                    fx(()->{button("Open").fire();return null;});await(()->text("Review employee requests and assign a department and role before granting access."));
                    fx(()->{
                        var requests=(TableView<?>)stage.getScene().getRoot().lookup(".table-view");requests.getSelectionModel().selectFirst();
                        choice("Choose a department").getSelectionModel().selectFirst();choice("Choose a role").getSelectionModel().select(1);return null;
                    });snapshot("careos-05-approval.png");
                    fx(()->{Platform.runLater(()->button("Approve selected request").fire());return null;});
                    await(()->javafx.stage.Window.getWindows().stream().anyMatch(w->w.isShowing()&&w!=stage));
                    fx(()->{
                        var dialog=javafx.stage.Window.getWindows().stream().filter(w->w.isShowing()&&w!=stage).findFirst().orElseThrow();
                        Button ok=dialog.getScene().getRoot().lookupAll(".button").stream().filter(n->n instanceof Button b&&b.getText().equals("OK")).map(n->(Button)n).findFirst().orElseThrow();
                        ok.fire();return null;
                    });
                    await(()->!stage.getScene().getRoot().lookup(".app").isDisabled()&&text("Registration requests"));
                    assertEquals(com.careos.model.Role.NURSE,auth.login("signup.nurse","Signup-Test!2026".toCharArray()).role());
                    fx(()->{nav("Main Dashboard").fire();return null;});await(()->text("Main Dashboard")&&!stage.getScene().getRoot().lookup(".app").isDisabled());
                    fx(()->{button("View visits for day").fire();return null;});await(()->text("Patient visits"));
                    assertTrue(fx(()->stage.getScene().getRoot().lookupAll(".status-chip").stream().anyMatch(n->n instanceof Label l&&l.getText().startsWith("Filtered to"))));
                    fx(()->{nav("Main Dashboard").fire();return null;});await(()->text("Main Dashboard")&&!stage.getScene().getRoot().lookup(".app").isDisabled());
                    fx(()->{
                        Button department=stage.getScene().getRoot().lookupAll(".department-bar-row").stream()
                            .filter(n->n.getAccessibleText().startsWith("General Medicine")).map(Button.class::cast).findFirst().orElseThrow();
                        department.fire();return null;
                    });await(()->text("Filtered to General Medicine"));
                    db.transaction(c->{NotificationInbox.add(c,1,NotificationInbox.Kind.VISIT,1,"Fictional new workflow alert","Live UI fixture");return null;});
                    await(()->stage.getScene().lookup(".notification-toast")!=null&&text("New workspace notification"));
                    fx(()->{button("Dismiss").fire();return null;});
                    fx(()->{((Button)stage.getScene().lookup("#chat-launcher")).fire();return null;});await(()->text("Staff conversations"));
                    fx(()->{
                        var area=(TextArea)stage.getScene().getRoot().lookup(".chat-panel .text-area");area.setText("Synthetic staff room note.");return null;
                    });
                    await(()->!button("Send").isDisabled());fx(()->{button("Send").fire();return null;});
                    await(()->text("Synthetic staff room note.")&&stage.getScene().lookup(".chat-avatar .avatar-photo")!=null);
                    snapshot("careos-dashboard-chat.png");
                    fx(()->{
                        ListView<?> rooms=(ListView<?>)stage.getScene().lookup(".chat-channel-list");
                        for(int i=0;i<rooms.getItems().size();i++)if(rooms.getItems().get(i).toString().startsWith("Shift handoff"))rooms.getSelectionModel().select(i);
                        return null;
                    });
                    await(()->text("No messages yet."));
                    fx(()->{((Button)stage.getScene().lookup("#chat-launcher")).fire();return null;});
                    fx(()->{nav("Hospital building").fire();return null;});
                    await(()->text("STI Global Hospital · Building")&&text("B1"));
                    fx(()->{
                        MenuButton branches=(MenuButton)stage.getScene().lookup("#hospital-branch");
                        assertEquals(1,branches.getItems().size());assertEquals("STI Global Hospital",branches.getText());
                        ToggleButton room=stage.getScene().getRoot().lookupAll(".tower-room").stream()
                            .filter(n->n.getAccessibleText().startsWith("G-103")).map(ToggleButton.class::cast).findFirst().orElseThrow();
                        var tabs=workspaceTabs();var building=tabs.getSelectionModel().getSelectedItem();
                        int count=tabs.getTabs().size();
                        room.fire();click(room,1);
                        assertTrue(room.isSelected());assertSame(building,tabs.getSelectionModel().getSelectedItem());
                        assertEquals(count,tabs.getTabs().size());
                        assertFalse(javafx.stage.Window.getWindows().stream().anyMatch(w->w.isShowing()&&w!=stage));
                        return null;
                    });
                    await(()->text("1 occupied of 2 beds"));snapshot("careos-06-building.png");
                    fx(()->{
                        Node room=stage.getScene().getRoot().lookupAll(".tower-room").stream()
                            .filter(n->n.getAccessibleText().startsWith("G-103")).findFirst().orElseThrow();
                        click(room,2);return null;
                    });
                    await(()->text("Bed roster")&&stage.getScene().lookup(".room-detail-page")!=null);
                    snapshot("careos-polish-room-tab.png");
                    fx(()->{key(stage.getScene().getRoot(),KeyCode.F5,false);return null;});
                    await(()->text("Bed roster")&&!stage.getScene().getRoot().lookup(".app").isDisabled());
                    fx(()->{
                        var tabs=workspaceTabs();
                        assertEquals("G-103",tabs.getSelectionModel().getSelectedItem().getText());
                        assertFalse(javafx.stage.Window.getWindows().stream().anyMatch(w->w.isShowing()&&w!=stage));
                        tabs.getSelectionModel().select(tabs.getTabs().stream().filter(t->t.getText().equals("Hospital building")).findFirst().orElseThrow());
                        stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();
                        stage.getScene().getRoot().lookupAll(".toggle-button").stream().filter(n->n instanceof ToggleButton t&&t.getText().equals("Edit layout"))
                            .map(ToggleButton.class::cast).findFirst().orElseThrow().fire();return null;
                    });
                    await(()->!button("Add room").isDisabled()&&!button("Edit room").isDisabled());
                    fx(()->{nav("Roles and permissions").fire();return null;});
                    await(()->text("Patient records and reception"));snapshot("careos-06-permissions.png");
                    fx(()->{
                        CheckBox grant=stage.getScene().getRoot().lookupAll(".check-box").stream()
                            .filter(n->"View doctor directory · HOSPITAL".equals(n.getAccessibleText())).map(CheckBox.class::cast).findFirst().orElseThrow();
                        assertTrue(grant.isSelected());assertFalse(grant.isDisabled());grant.fire();button("Save checklist").fire();return null;
                    });
                    await(()->!stage.getScene().getRoot().lookup(".app").isDisabled()&&button("Save checklist").isDisabled());
                    assertFalse(auth.access(auth.login("cashier","CareOS-Demo!2026".toCharArray()))
                        .allows(com.careos.security.Permission.DOCTOR_DIRECTORY));
                    fx(()->{nav("Doctor directory").fire();return null;});
                    await(()->activeTabHasRows()&&!stage.getScene().getRoot().lookup(".app").isDisabled());
                    fx(()->{selectThenOpenFirstRow();return null;});
                    await(()->stage.getScene().lookup(".doctor-profile")!=null&&text("Professional information")&&text("Appointments"));
                    Tab physician=fx(()->{
                        assertFalse(javafx.stage.Window.getWindows().stream().anyMatch(w->w.isShowing()&&w!=stage));
                        return workspaceTabs().getSelectionModel().getSelectedItem();
                    });
                    snapshot("careos-profile-doctor-tab.png");
                    fx(()->{button("Edit professional profile").fire();return null;});
                    await(()->text("Edit professional profile"));
                    fx(()->{field("Specialty").setText("Fictional clinic specialty");
                        button("Save professional profile").fire();return null;});
                    await(()->text("Professional information")&&text("Fictional clinic specialty"));
                    fx(()->{
                        assertSame(physician,workspaceTabs().getSelectionModel().getSelectedItem());
                        key(stage.getScene().getRoot(),KeyCode.F5,false);return null;
                    });
                    await(()->text("Fictional clinic specialty")&&!stage.getScene().getRoot().lookup(".app").isDisabled());
                    fx(()->{
                        assertSame(physician,workspaceTabs().getSelectionModel().getSelectedItem());
                        workspaceTabs().getSelectionModel().select(workspaceTabs().getTabs().stream()
                            .filter(t->t.getText().equals("Doctor directory")).findFirst().orElseThrow());
                        key(stage.getScene().getRoot(),KeyCode.K,true);return null;
                    });
                    await(()->stage.getScene().lookup(".search-prompt .text-field")!=null);
                    fx(()->{field("Search patients, staff, or workspace pages").setText(physician.getText());return null;});
                    await(()->stage.getScene().getRoot().lookupAll(".search-result-title").stream()
                        .anyMatch(node->node instanceof Label result&&result.getText().equals(physician.getText())));
                    fx(()->{
                        key(field("Search patients, staff, or workspace pages"),KeyCode.ENTER,false);
                        assertSame(physician,workspaceTabs().getSelectionModel().getSelectedItem());
                        assertEquals(1,workspaceTabs().getTabs().stream().filter(t->t.getText().equals(physician.getText())).count());
                        return null;
                    });
                    fx(()->{nav("Accounts").fire();return null;});await(()->text("Employee accounts"));
                    fx(()->{button("Register employee account").fire();return null;});await(()->text("Register employee account"));snapshot("careos-03-accounts.png");
                    fx(()->{
                        field("Full employee name").setText("Fictional Smoke Employee");field("Username").setText("fictional.smoke");field("Employee email address").setText("fictional.smoke@careos.example");
                        choice("Choose a department").getSelectionModel().selectFirst();choice("Choose a role").getSelectionModel().selectFirst();
                        field("At least 12 characters").setText("Synthetic-Test!34");field("Repeat the password").setText("Synthetic-Test!34");
                        button("Create account").fire();return null;
                    });await(()->text("Employee accounts"));
                    assertEquals(com.careos.model.Role.DOCTOR,auth.login("fictional.smoke","Synthetic-Test!34".toCharArray()).role());
                    fx(()->{nav("Inventory").fire();return null;});
                    await(()->text("Medicine inventory")&&activeTabHasRows()&&!stage.getScene().getRoot().lookup(".app").isDisabled());
                    fx(()->{selectThenOpenFirstRow();return null;});
                    await(()->text("Selected batch"));
                    fx(()->{
                        TabPane tabs=(TabPane)stage.getScene().lookup(".workspace-tabs");
                        tabs.getSelectionModel().select(tabs.getTabs().stream().filter(t->t.getText().equals("Inventory")).findFirst().orElseThrow());
                        return null;
                    });
                    await(()->text("Medicine inventory"));
                    fx(()->{button("Add medicine or receive stock").fire();return null;});await(()->text("Add medicine or receive stock"));snapshot("careos-03-stock.png");
                    fx(()->{
                        choice("Select a medicine or type a new name").getEditor().setText("UI Fixture Medicine");
                        field("e.g. DEMO-B002").setText("UI-FIXTURE-42");
                        ((DatePicker)stage.getScene().getRoot().lookup(".date-picker")).setValue(LocalDate.now().plusMonths(3));
                        field("e.g. 30").setText("19");field("e.g. 25.00").setText("10.25");button("Save stock receipt").fire();return null;
                    });await(()->text("Medicine inventory"));
                    assertEquals(1,new InventoryService(db,auth).receipts(auth.login("pharmacist","CareOS-Demo!2026".toCharArray()),"UI-FIXTURE-42").size());
                    fx(()->{stage.getScene().getRoot().lookupAll(".rail-brand").stream().map(n->(Button)n).findFirst().orElseThrow().fire();return null;});
                    await(()->text("Main Dashboard")&&!stage.getScene().getRoot().lookup(".app").isDisabled());
                }
                if(name.equals("pharmacist")){
                    fx(()->{nav("Pharmacy").fire();return null;});
                    await(()->text("Pharmacy")&&activeTabHasRows()&&!stage.getScene().getRoot().lookup(".app").isDisabled());
                    fx(()->{selectThenOpenFirstRow();return null;});
                    await(()->text("Prescription details")&&text("Dispensing history")&&stage.getScene().lookup(".medicine-image")!=null);
                    snapshot("careos-dashboard-medicine.png");
                }
                if(name.equals("doctor")){
                    fx(()->{nav("Patient directory").fire();return null;});
                    await(()->activeTabHasRows()&&!stage.getScene().getRoot().lookup(".app").isDisabled());
                    fx(()->{selectThenOpenFirstRow();return null;});
                    await(()->text("Patient information"));snapshot("careos-03-patient.png");
                    fx(()->{
                        TabPane chart=(TabPane)stage.getScene().getRoot().lookup(".chart-tabs");
                        chart.getSelectionModel().select(chart.getTabs().stream().filter(t->t.getText().equals("Files")).findFirst().orElseThrow());
                        return null;
                    });
                    await(()->text("Patient attachments"));snapshot("careos-06-patient-files.png");
                    fx(()->{
                        TabPane chart=(TabPane)stage.getScene().getRoot().lookup(".chart-tabs");
                        chart.getSelectionModel().select(chart.getTabs().stream().filter(t->t.getText().equals("Memos")).findFirst().orElseThrow());
                        TextArea memo=(TextArea)chart.lookup(".text-area");memo.setText("Synthetic coordination memo from JavaFX smoke test.");
                        button("Add memo").fire();return null;
                    });
                    await(()->text("Synthetic coordination memo from JavaFX smoke test."));snapshot("careos-03-memos.png");
                }
                fx(()->{nav("Visits").fire();return null;});await(()->text("Patient visits"));
                assertTrue(fx(()->stage.getScene().getRoot().lookup(".table-view")!=null));
                fx(()->{accountAction("Settings");return null;});
                await(()->text("Manage your workspace preferences and account."));
                fx(()->{
                    if(name.equals("receptionist")){
                        button("Appearance").fire();
                        ComboBox<?> theme=(ComboBox<?>)stage.getScene().getRoot().lookup("#settings-theme");
                        theme.getSelectionModel().select(1);assertTrue(stage.getScene().getRoot().getStyleClass().contains("light"));theme.getSelectionModel().select(0);
                        CheckBox motion=(CheckBox)stage.getScene().lookup("#settings-animations");
                        assertTrue(motion.isSelected());motion.fire();assertFalse(motion.isSelected());
                    }
                    return null;
                });
                if(name.equals("receptionist")){
                    fx(()->{button("Profile").fire();field("Display name").setText("Reception Demo");field("Department or headline").setText("Patient services desk");button("Save profile").fire();return null;});
                    await(()->text("Profile saved."));snapshot("careos-05-profile.png");
                }else if(name.equals("administrator")){
                    fx(()->{button("Profile").fire();assertNotNull(stage.getScene().lookup(".profile-photo .avatar-photo"));button("Remove photo").fire();return null;});
                    await(()->text("Profile photo removed.")&&stage.getScene().lookup(".profile-photo .avatar-photo")==null);
                }
                fx(()->{accountAction("Sign out");return null;});await(()->text("Sign in to CareOS"));
            }
            fx(()->{field("Username or email").setText("signup.nurse");
                stage.getScene().getRoot().lookupAll(".text-field").stream().filter(PasswordField.class::isInstance).map(PasswordField.class::cast).findFirst().orElseThrow().setText("Signup-Test!2026");
                button("Sign in  →").fire();return null;});
            await(()->text("Main Dashboard")&&!stage.getScene().getRoot().lookup(".app").isDisabled());
            fx(()->{((Button)stage.getScene().getRoot().lookup("#notification-bell")).fire();return null;});await(()->text("Your account was approved"));
        }finally{fx(()->{if(view!=null)view.close();if(stage!=null)stage.close();return null;});Platform.exit();}
    }
}
