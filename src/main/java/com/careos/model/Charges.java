package com.careos.model;
import java.math.BigDecimal;
import com.careos.model.Contracts.Billable;

public final class Charges {
    private Charges() { }
    public record Consultation() implements Billable {
        public BigDecimal charge() { return new BigDecimal("500.00"); }
        public String description() { return "Consultation"; }
    }
    public record Laboratory(BigDecimal price) implements Billable {
        public Laboratory { if (price.signum() < 0) throw new IllegalArgumentException("Invalid price"); }
        public BigDecimal charge() { return price.setScale(2); }
        public String description() { return "Laboratory test"; }
    }
    public record Medicine(BigDecimal unitPrice, int quantity) implements Billable {
        public Medicine { if (quantity <= 0 || unitPrice.signum() < 0) throw new IllegalArgumentException("Invalid quantity or price"); }
        public BigDecimal charge() { return unitPrice.multiply(BigDecimal.valueOf(quantity)).setScale(2); }
        public String description() { return "Dispensed medicine"; }
    }
    public record Room(BigDecimal dailyRate, int days) implements Billable {
        public Room { if (days < 1 || dailyRate.signum() < 0) throw new IllegalArgumentException("Invalid room charge"); }
        public BigDecimal charge() { return dailyRate.multiply(BigDecimal.valueOf(days)).setScale(2); }
        public String description() { return "Room accommodation"; }
    }
}
