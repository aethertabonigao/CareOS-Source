package com.careos.model;
import com.careos.model.Contracts.Schedulable;
import com.careos.model.Contracts.Prescribable;
import java.time.LocalDateTime;

public final class Doctor extends Employee implements Schedulable, Prescribable {
    public Doctor(long id, String name) { super(id, name); }
    @Override public Role role() { return Role.DOCTOR; }
    @Override public boolean acceptsSlot(LocalDateTime slot) { return slot.getMinute() % 30 == 0 && slot.getSecond() == 0; }
    @Override public String prescriptionAuthor() { return displayIdentity(); }
    @Override public String toString() { return displayIdentity(); }
}
