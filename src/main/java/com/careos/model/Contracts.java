package com.careos.model;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class Contracts {
    private Contracts() { }
    public interface Billable { BigDecimal charge(); String description(); }
    public interface Schedulable { boolean acceptsSlot(LocalDateTime slot); }
    public interface Prescribable { String prescriptionAuthor(); }
    public interface Searchable<T> { List<T> search(String query); }
    public interface Auditable { void audit(long actor, String action, long entity); }
}
