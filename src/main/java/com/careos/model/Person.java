package com.careos.model;

public abstract class Person {
    private final long id;
    private final String name;
    protected Person(long id, String name) {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Name is required.");
        this.id = id; this.name = name.strip();
    }
    public final long id() { return id; }
    public final String name() { return name; }
    public abstract String displayIdentity();
}
