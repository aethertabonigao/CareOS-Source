package com.careos.view;

import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import static com.careos.design.RecordInspector.label;

final class AccountRequestView extends VBox {
    @FunctionalInterface interface Submit {void request(String name,String username,String email,char[] secret,Runnable saved);}

    AccountRequestView(Submit submit,Runnable back){
        setSpacing(10);setPrefWidth(410);getStyleClass().add("login-form");
        TextField name=text("Full name"),username=text("Choose a username"),email=text("Work email");
        PasswordField password=password("Choose a password"),repeat=password("Repeat the password");
        Label notice=label("Minimum password length is 12 characters.","support");
        Button request=new Button("Send registration request");request.getStyleClass().add("primary");request.setDefaultButton(true);
        Button cancel=new Button("Back to sign in");cancel.setCancelButton(true);cancel.setOnAction(e->{password.clear();repeat.clear();back.run();});
        request.setOnAction(e->{
            if(!password.getText().equals(repeat.getText())){notice.setText("The passwords do not match.");return;}
            char[] secret=password.getText().toCharArray();if(secret.length<12){java.util.Arrays.fill(secret,'\0');notice.setText("Use at least 12 characters for the password.");return;}
            submit.request(name.getText(),username.getText(),email.getText(),secret,()->{password.clear();repeat.clear();});
        });
        HBox actions=new HBox(8,request,cancel);actions.setAlignment(Pos.CENTER_LEFT);
        getChildren().addAll(label("EMPLOYEE ACCESS","eyebrow"),label("Request a CareOS account","title"),
            label("An administrator will review your request and assign your role and department.","muted"),
            group("Full name",name),group("Username",username),group("Work email",email),group("Password",password),group("Confirm password",repeat),notice,actions);
    }

    private static VBox group(String title,Control input){Label label=new Label(title);label.setLabelFor(input);return new VBox(4,label,input);}
    private static TextField text(String hint){TextField field=new TextField();field.setPromptText(hint);return field;}
    private static PasswordField password(String hint){PasswordField field=new PasswordField();field.setPromptText(hint);return field;}
}
