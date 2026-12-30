package com.careos.view;

import com.careos.design.*;
import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.util.*;
import java.util.function.*;
import com.careos.modules.dashboard.EmployeeProfiles;
import static com.careos.design.RecordInspector.*;

public final class AppSettingsView extends HBox {
    @FunctionalInterface public interface PasswordChange {void change(char[] current,char[] replacement,Runnable saved);}
    @FunctionalInterface public interface ProfileChange {void save(String name,String headline,String accent,Consumer<EmployeeProfiles.Profile> saved);}
    @FunctionalInterface public interface PhotoChange {void save(boolean remove,Consumer<EmployeeProfiles.Profile> saved);}

    public AppSettingsView(String username,boolean dark,boolean reducedMotion,boolean compact,
            Consumer<Boolean> theme,Consumer<Boolean> motion,Consumer<Boolean> sidebar,Runnable clearRecents,
            Runnable signOut,PasswordChange passwordChange,EmployeeProfiles.Profile profile,ProfileChange profileChange,PhotoChange photoChange){
        setSpacing(20);setAlignment(Pos.TOP_LEFT);
        VBox navigation=new VBox(5);navigation.getStyleClass().add("settings-menu");navigation.setMinWidth(170);
        VBox body=new VBox(14);body.getStyleClass().add("panel");body.setMaxWidth(Double.MAX_VALUE);body.setPrefWidth(730);
        HBox.setHgrow(body,Priority.ALWAYS);
        Map<String,Supplier<List<Node>>> panels=new LinkedHashMap<>();
        panels.put("General",()->{
            CheckBox compactMode=new CheckBox("Use compact sidebar");compactMode.setSelected(compact);
            compactMode.setOnAction(e->sidebar.accept(compactMode.isSelected()));
            Button clear=new Button("Clear recent pages");clear.setOnAction(e->{clearRecents.run();clear.setDisable(true);});
            return List.of(label("General","panel-title"),label("Navigation and workspace activity","muted"),compactMode,clear);
        });
        panels.put("Appearance",()->{
            ComboBox<String> themes=new ComboBox<>();themes.getItems().addAll("Dark","Light");themes.setValue(dark?"Dark":"Light");themes.setId("settings-theme");
            themes.setAccessibleText("Theme");themes.valueProperty().addListener((o,a,b)->theme.accept("Dark".equals(b)));
            CheckBox animations=new CheckBox("Enable animations");animations.setId("settings-animations");
            animations.setSelected(!reducedMotion);animations.setOnAction(e->motion.accept(!animations.isSelected()));
            return List.of(label("Appearance","panel-title"),label("Theme","eyebrow"),themes,animations);
        });
        panels.put("Profile",()->profile(profile,profileChange,photoChange));
        panels.put("Account",()->account(username,signOut,passwordChange));
        panels.put("About",()->List.of(Brand.lockup(34),label("CareOS Hospital Information System","panel-title"),
                fact("Version","0.6.1"),fact("Database","Supabase PostgreSQL")));
        List<Button> entries=new ArrayList<>();
        panels.forEach((title,panel)->{
            Button button=new Button(title);button.getStyleClass().add("nav-item");button.setMaxWidth(Double.MAX_VALUE);
            List<Node> controls=panel.get();
            button.setOnAction(e->{entries.forEach(item->item.getStyleClass().remove("nav-active"));button.getStyleClass().add("nav-active");body.getChildren().setAll(controls);});
            entries.add(button);navigation.getChildren().add(button);
        });
        getChildren().addAll(navigation,body);entries.getFirst().fire();
    }

    private static List<Node> profile(EmployeeProfiles.Profile profile,ProfileChange change,PhotoChange photoChange){
        TextField name=new TextField(profile.name()),headline=new TextField(profile.headline());
        name.setAccessibleText("Display name");headline.setAccessibleText("Headline");
        name.setPromptText("Display name");headline.setPromptText("Department or headline");
        ComboBox<String> accent=new ComboBox<>();accent.getItems().setAll(EmployeeProfiles.ACCENTS);accent.setValue(profile.accent());accent.setAccessibleText("Avatar color");
        AvatarView avatar=new AvatarView(68);avatar.getStyleClass().add("profile-photo");avatar.photo(AvatarView.decode(profile.photo()));
        Label previewName=label(profile.name(),"panel-title"),previewHeadline=label(profile.headline(),"muted");
        Runnable preview=()->{
            String text=name.getText().strip();
            String shown=text.isBlank()?"CareOS":text;
            avatar.identity(shown,accent.getValue());
            previewName.setText(shown);previewHeadline.setText(headline.getText());
        };
        name.textProperty().addListener((o,a,b)->preview.run());headline.textProperty().addListener((o,a,b)->preview.run());accent.valueProperty().addListener((o,a,b)->preview.run());preview.run();
        HBox card=new HBox(12,avatar,new VBox(4,previewName,previewHeadline));card.getStyleClass().add("profile-preview");card.setAlignment(Pos.CENTER_LEFT);
        Button choosePhoto=new Button(profile.photo()==null?"Choose profile photo":"Replace profile photo"),removePhoto=new Button("Remove photo");
        removePhoto.setDisable(profile.photo()==null);
        Button save=new Button("Save profile");save.getStyleClass().add("primary");
        Label outcome=label("","support");
        Consumer<EmployeeProfiles.Profile> showPhoto=saved->{
            avatar.photo(AvatarView.decode(saved.photo()));
            removePhoto.setDisable(saved.photo()==null);
            choosePhoto.setText(saved.photo()==null?"Choose profile photo":"Replace profile photo");
            outcome.setText(saved.photo()==null?"Profile photo removed.":"Profile photo saved.");
        };
        choosePhoto.setOnAction(e->photoChange.save(false,showPhoto));
        removePhoto.setOnAction(e->photoChange.save(true,showPhoto));
        save.setOnAction(e->change.save(name.getText(),headline.getText(),accent.getValue(),saved->{name.setText(saved.name());headline.setText(saved.headline());outcome.setText("Profile saved.");}));
        return List.of(label("Your profile","panel-title"),card,new HBox(8,choosePhoto,removePhoto),
            label("PNG or JPEG, up to 5 MB. Your photo appears beside your staff messages.","support"),
            field("Display name",name),field("Headline",headline),field("Avatar color",accent),new HBox(10,save,outcome));
    }

    private static Node field(String title,Node control){Label text=label(title,"eyebrow");text.setLabelFor(control);return new VBox(5,text,control);}

    private static List<Node> account(String username,Runnable signOut,PasswordChange change){
        PasswordField current=password("Current password"),next=password("New password"),repeated=password("Confirm new password");
        Label hint=label("Use at least 12 characters.","support");
        Button save=new Button("Change password");
        save.setOnAction(e->{
            if(!next.getText().equals(repeated.getText())){hint.setText("The two new passwords do not match.");return;}
            change.change(current.getText().toCharArray(),next.getText().toCharArray(),()->{
                current.clear();next.clear();repeated.clear();hint.setText("Password changed.");
            });
        });
        Button logOut=new Button("Sign out");logOut.setOnAction(e->signOut.run());
        return List.of(label("Account","panel-title"),fact("Signed in as",username),label("Change password","eyebrow"),current,next,repeated,hint,new HBox(10,save,logOut));
    }

    private static PasswordField password(String text){PasswordField field=new PasswordField();field.setPromptText(text);field.setAccessibleText(text);field.setMaxWidth(330);return field;}
}
