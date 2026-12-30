package com.careos.model;

public enum Role {
    ADMINISTRATOR, DOCTOR, NURSE, RECEPTIONIST, PHARMACIST, CASHIER, PATIENT, LABORATORY_TECHNICIAN;
    public String label() { return name().replace('_', ' ').toLowerCase(); }
}
