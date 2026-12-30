package com.careos.remote;

import com.careos.service.CareService;
import com.careos.modules.dashboard.DashboardService;
import com.careos.modules.administration.AccessAdministration;
import com.careos.modules.inpatient.InpatientService;
import com.careos.modules.dashboard.WorkspacePreferences;
import com.careos.modules.patients.PatientRecords;
import com.careos.modules.pharmacy.InventoryService;
import com.careos.modules.dashboard.EmployeeProfiles;
import com.careos.modules.chat.StaffChat;
import com.careos.modules.administration.EmployeeRegistration;
import com.careos.modules.notifications.NotificationInbox;
import com.careos.modules.inpatient.HospitalLayout;
import com.careos.modules.patients.PatientFiles;
import com.careos.modules.administration.DoctorDirectory;
import com.careos.model.*;
import com.careos.modules.files.LocalFiles;
import com.careos.security.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

/** The operations shared by the JavaFX client and the trusted Java service. */
public final class Workspace {
    private Workspace() {}

    public interface Accounts {
        Session login(String username,char[] password);
        void logout(Session s);
        void changePassword(Session session,char[] current,char[] replacement);
        Set<Permission> permissions(Session session);
    }

    public interface Care {
        long register(Session s,String name,LocalDate dob,String contact,String allergies);
        List<Patient> patients(Session s,String query);
        List<Patient> patients(Session s,String query,int limit);
        List<Doctor> doctors(Session s);
        long book(Session s,long patient,long doctor,LocalDateTime slot);
        List<Map<String,String>> visits(Session s);
        List<Map<String,String>> visits(Session s,Permission permission);
        List<Map<String,String>> visits(Session s,Permission permission,LocalDate date,String department);
        List<Map<String,String>> publicQueue(Session session);
        long checkIn(Session s,long id,int priority);
        void cancel(Session s,long id);
        void recordVitals(Session s,long id,CareService.Vitals v);
        long callNext(Session s);
        void consult(Session s,long id,String symptoms,String diagnosis,String notes,boolean medicine,boolean laboratory);
        void consult(Session s,long id,String symptoms,String diagnosis,String notes,Long medicineId,int units,boolean laboratory);
        void releaseLab(Session s,long id,String result);
        void dispense(Session s,long id);
        String pay(Session s,long id,BigDecimal amount);
        void completeVisit(Session s,long id);
        String bill(Session s,long id);
        List<Map<String,String>> timeline(Session s,long id);
        List<Map<String,String>> worklist(Session s,Permission permission);
        List<Map<String,String>> inventory(Session s);
        List<Map<String,String>> patientEncounters(Session s,long patient);
        void reschedule(Session session,long id,LocalDateTime slot);
    }

    public interface Dashboard {
        DashboardService.Snapshot load(Session session,int window);
    }

    public interface Administration {
        AccessAdministration.Catalog catalog(Session session);
        AccessAdministration.Membership membership(Session session,long employee);
        AccessAdministration.AccountDirectory accounts(Session session);
        long createDepartment(Session session,String name);
        long createAccount(Session session,String name,String username,String email,long department,Role role,char[] password);
        void assign(Session session,long employee,long role,boolean add);
        void duplicate(Session session,long base,String name);
        List<AccessAdministration.Grant> grants(Session session,long role);
        void grant(Session session,long role,Permission permission,Access.Scope scope,boolean add);
        AccessAdministration.Checklist checklist(Session session,long id,boolean employee);
        void saveChecklist(Session session,long id,boolean employee,Set<AccessAdministration.Grant> before,Set<AccessAdministration.Grant> after);
        void resetEmployeeChecklist(Session session,long id);
    }

    public interface Inpatient {
        List<InpatientService.Bed> beds(Session session);
        List<Map<String,String>> admissions(Session session);
        long admit(Session session,long visit,long bed);
        void transfer(Session session,long id,long destination);
        void prepareDischarge(Session session,long id,String summary);
        InpatientService.Statement bill(Session session,long id);
        String pay(Session session,long id,BigDecimal amount);
        void discharge(Session session,long id);
        void clean(Session session,long bed);
    }

    public interface Preferences {
        WorkspacePreferences.Settings load(Session session);
        void save(Session session,WorkspacePreferences.Settings settings);
    }

    public interface Charts {
        long patientForEncounter(Session session,long encounter);
        PatientRecords.Chart open(Session session,long patient);
        long addMemo(Session session,long patient,String text);
    }

    public interface Inventory {
        List<InventoryService.Medicine> catalog(Session session);
        List<Map<String,String>> receipts(Session session,String batch);
        void receive(Session session,String medicine,String batch,LocalDate expiration,int units,BigDecimal unitPrice);
        LocalFiles.Payload image(Session session,String batch);
        void receiveWithImage(Session session,String medicine,String batch,LocalDate expiration,int units,BigDecimal unitPrice,LocalFiles.Payload picture);
        void changeImageContent(Session session,String batch,LocalFiles.Payload picture);
        InventoryService.Details batchDetails(Session session,String batch);
        InventoryService.Details prescriptionDetails(Session session,long prescription);
    }

    public interface Profiles {
        EmployeeProfiles.Profile load(Session session);
        EmployeeProfiles.Profile save(Session session,String name,String headline,String accent);
        EmployeeProfiles.Profile changePhoto(Session session,LocalFiles.Payload source);
    }

    public interface Chat {
        List<StaffChat.Message> history(Session session,boolean monitor);
        StaffChat.Feed feed(Session session,long channel,boolean monitor);
        void send(Session session,String body);
        void send(Session session,long channel,String body);
        void post(Session session,long channel,String body,Long replyTo,LocalFiles.Payload attachment);
        List<StaffChat.Message> findMessages(Session session,long channel,String query,long before,boolean monitor);
        List<StaffChat.Avatar> avatars(Session session,long channel,boolean monitor,Set<Long> authors);
        void edit(Session session,long channel,long id,String body);
        void react(Session session,long channel,long id,String reaction,boolean enabled);
        void setConversationFlag(Session session,long channel,boolean pin,boolean enabled);
        List<String> members(Session session,long channel);
        LocalFiles.Payload attachment(Session session,long channel,long message);
        List<StaffChat.Contact> contacts(Session session);
        long create(Session session,String title,Set<Long> others,boolean direct);
        void hide(Session session,String id);
    }

    public interface Registration {
        long request(String name,String username,String email,char[] password);
        List<Map<String,String>> requests(Session session);
        long approve(Session session,long id,long department,Role role);
        void decline(Session session,long id);
    }

    public interface Notifications {
        NotificationInbox.Summary summary(Session session);
        NotificationInbox.Inbox open(Session session);
        void readNotice(Session session,long id);
        void readAll(Session session);
        void readChatThrough(Session session,long lastShown);
        void readChatThrough(Session session,long channel,long lastShown);
    }

    public interface Layout {
        List<HospitalLayout.Branch> branches(Session session);
        HospitalLayout.Plan load(Session session,long branch);
        long save(Session session,long branch,long room,HospitalLayout.Draft draft);
        void remove(Session session,long branch,long room);
        void saveBed(Session session,long branch,long room,long bed,String value,long cents,HospitalLayout.BedStatus status);
        void removeBed(Session session,long branch,long room,long bed);
    }

    public interface Files {
        PatientFiles.Listing list(Session session,long patient);
        long uploadContent(Session session,long patient,LocalFiles.Payload payload);
        byte[] download(Session session,long patient,long file);
    }

    public interface Doctors {
        List<Map<String,String>> list(Session session);
        DoctorDirectory.Profile profile(Session session,long doctor);
        void update(Session session,long doctor,DoctorDirectory.Details data);
    }
}
