package com.careos.app;

import com.careos.remote.Workspace;
import com.careos.remote.WorkspaceClient;
import com.careos.view.CareView;
import javafx.application.Application;
import javafx.stage.Stage;

public final class CareOsApp extends Application {
    private CareView view;
    private LocalWorkspace bundledWorkspace;

    @Override public void start(Stage stage) {
        var client=WorkspaceClient.configured();
        view=new CareView(stage,client.service(Workspace.Accounts.class),client.service(Workspace.Care.class),
            client.service(Workspace.Dashboard.class),client.service(Workspace.Administration.class),
            client.service(Workspace.Inpatient.class),client.service(Workspace.Preferences.class),
            client.service(Workspace.Charts.class),client.service(Workspace.Inventory.class),
            client.service(Workspace.Profiles.class),client.service(Workspace.Chat.class),
            client.service(Workspace.Registration.class),client.service(Workspace.Notifications.class),
            client.service(Workspace.Layout.class),client.service(Workspace.Files.class),client.service(Workspace.Doctors.class));
        String serviceHome=System.getProperty("careos.serviceHome");
        if(serviceHome==null) view.initialize(client::checkReady);
        else{
            bundledWorkspace=new LocalWorkspace(java.nio.file.Path.of(serviceHome),client);
            view.initialize(bundledWorkspace);
        }
    }

    @Override public void stop(){
        if(view!=null)view.close();
        if(bundledWorkspace!=null)bundledWorkspace.close();
    }
    public static void main(String[] args){launch(args);}
}
