package com.careos.model;

public abstract class Employee extends Person {
    protected Employee(long id, String name) { super(id, name); }
    public abstract Role role();
    @Override public String displayIdentity() { return name() + " · " + role().label(); }
}
