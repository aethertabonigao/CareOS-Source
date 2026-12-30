package com.careos.model;
import java.time.LocalDate;

public final class Patient extends Person {
    private final LocalDate dateOfBirth;
    public Patient(long id, String name, LocalDate dateOfBirth) {
        super(id, name); this.dateOfBirth = dateOfBirth;
    }
    public LocalDate dateOfBirth() { return dateOfBirth; }
    public String mrn() { return "MRN-%06d".formatted(id()); }
    @Override public String displayIdentity() { return mrn() + " · " + name(); }
    @Override public String toString() { return displayIdentity(); }
}
