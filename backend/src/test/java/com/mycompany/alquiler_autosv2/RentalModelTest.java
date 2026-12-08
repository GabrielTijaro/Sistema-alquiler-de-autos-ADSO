package com.mycompany.alquiler_autosv2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

public final class RentalModelTest {

    @Test
    void polymorphicDailyRateIncludesLuxurySurcharge() {
        Vehicle regular = new Vehicle("ABC123", "Chevrolet", "Spark GT", 110_000.0);
        Vehicle luxury = new LuxuryVehicle("GHI789", "BMW", "Serie 4", 350_000.0, 100_000.0);

        assertEquals(110_000.0, regular.calculateDailyRate(), 0.001, "Regular daily rate");
        assertEquals(450_000.0, luxury.calculateDailyRate(), 0.001, "Polymorphic luxury daily rate");
        assertEquals("Gama alta / Lujo", luxury.getType(), "Luxury type label");
    }

    @Test
    void onTimeReturnHasZeroPenalty() {
        Vehicle car = new Vehicle("JKL012", "Renault", "Logan", 85_000.0);
        Customer customer = new Customer("1075111222", "Juan Pérez", "3100000000", "Neiva");
        LocalDate start = LocalDate.of(2026, 11, 10);
        LocalDate due = LocalDate.of(2026, 11, 13);

        Rental rental = new Rental(1, car, customer, start, due, "Laura Méndez");

        assertEquals(3L, rental.calculateContractedDays(), "Contracted days");
        assertEquals(255_000.0, rental.calculateSubtotal(), 0.001, "Base subtotal");
        assertEquals(0L, rental.calculateOverdueDays(due), "Overdue days on timely return");
        assertEquals(0.0, rental.calculatePenalty(due, 50_000.0), 0.001, "Penalty on timely return");
        assertEquals(255_000.0, rental.calculateGrandTotal(due, 50_000.0), 0.001, "Grand total without penalty");
    }

    @Test
    void lateReturnCalculatesPenaltyAndTotal() {
        Vehicle luxury = new LuxuryVehicle("GHI789", "BMW", "Serie 4", 350_000.0, 100_000.0);
        Customer customer = new Customer("1075333444", "Ana Gómez", "3110000000", "Neiva");
        LocalDate start = LocalDate.of(2026, 11, 10);
        LocalDate due = LocalDate.of(2026, 11, 13);
        LocalDate lateReturn = LocalDate.of(2026, 11, 15);

        Rental rental = new Rental(2, luxury, customer, start, due, "Carlos Rojas");

        assertEquals(2L, rental.calculateOverdueDays(lateReturn), "Overdue days");
        assertEquals(100_000.0, rental.calculatePenalty(lateReturn, 50_000.0), 0.001, "Penalty for 2 overdue days");
        assertEquals(100_000.0, rental.getLuxurySurcharge(), 0.001, "Luxury surcharge");
        assertEquals(1_250_000.0, rental.calculateGrandTotal(lateReturn, 50_000.0), 0.001, "Grand total with luxury and penalty");
    }

    @Test
    void registerReturnRestoresVehicleAvailability() {
        Vehicle car = new Vehicle("DEF456", "Mazda", "CX-30", 180_000.0);
        Customer customer = new Customer("1075555666", "Luis Díaz", "3120000000", "Neiva");
        Rental rental = new Rental(3, car, customer, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 4), "Diana Torres");

        assertEquals("RENTED", car.getStatus(), "Status upon rental creation");
        rental.registerReturn(LocalDate.of(2026, 11, 4));
        assertEquals("AVAILABLE", car.getStatus(), "Status after vehicle return");
        assertTrue(rental.isReturned(), "Returned flag should be true");
    }
}
