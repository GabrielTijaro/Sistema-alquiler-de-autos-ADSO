package com.mycompany.alquiler_autosv2;

import java.time.LocalDate;

public final class RentalModelTest {

    private static int passed = 0;

    public static void main(String[] args) {
        testPolymorphicDailyRate();
        testOnTimeReturnHasZeroPenalty();
        testLateReturnCalculatesPenaltyAndTotal();
        testRegisterReturnRestoresVehicleAvailability();
        System.out.println("[OK] Todas las pruebas pasaron (" + passed + " verificaciones).");
    }

    private static void testPolymorphicDailyRate() {
        Vehicle regular = new Vehicle("ABC123", "Chevrolet", "Spark GT", 110_000.0);
        Vehicle luxury = new LuxuryVehicle("GHI789", "BMW", "Serie 4", 350_000.0, 100_000.0);

        assertEquals(110_000.0, regular.calculateDailyRate(), "Tarifa diaria regular");
        assertEquals(450_000.0, luxury.calculateDailyRate(), "Tarifa diaria polimórfica de lujo");
        assertEquals("Gama alta / Lujo", luxury.getType(), "Tipo polimórfico de lujo");
    }

    private static void testOnTimeReturnHasZeroPenalty() {
        Vehicle car = new Vehicle("JKL012", "Renault", "Logan", 85_000.0);
        Customer customer = new Customer("1075111222", "Juan Pérez", "3100000000", "Neiva");
        LocalDate start = LocalDate.of(2026, 11, 10);
        LocalDate due = LocalDate.of(2026, 11, 13);

        Rental rental = new Rental(1, car, customer, start, due, "Laura Méndez");

        assertEquals(3L, rental.calculateContractedDays(), "Días contratados");
        assertEquals(255_000.0, rental.calculateSubtotal(), "Subtotal base");
        assertEquals(0L, rental.calculateOverdueDays(due), "Mora en entrega puntual");
        assertEquals(0.0, rental.calculatePenalty(due, 50_000.0), "Penalización en entrega puntual");
        assertEquals(255_000.0, rental.calculateGrandTotal(due, 50_000.0), "Total sin mora ni recargo");
    }

    private static void testLateReturnCalculatesPenaltyAndTotal() {
        Vehicle luxury = new LuxuryVehicle("GHI789", "BMW", "Serie 4", 350_000.0, 100_000.0);
        Customer customer = new Customer("1075333444", "Ana Gómez", "3110000000", "Neiva");
        LocalDate start = LocalDate.of(2026, 11, 10);
        LocalDate due = LocalDate.of(2026, 11, 13);
        LocalDate lateReturn = LocalDate.of(2026, 11, 15);

        Rental rental = new Rental(2, luxury, customer, start, due, "Carlos Rojas");

        assertEquals(2L, rental.calculateOverdueDays(lateReturn), "Días de mora");
        assertEquals(100_000.0, rental.calculatePenalty(lateReturn, 50_000.0), "Multa por 2 días de mora");
        assertEquals(100_000.0, rental.getLuxurySurcharge(), "Recargo gama alta");
        assertEquals(1_250_000.0, rental.calculateGrandTotal(lateReturn, 50_000.0), "Total con lujo y mora");
    }

    private static void testRegisterReturnRestoresVehicleAvailability() {
        Vehicle car = new Vehicle("DEF456", "Mazda", "CX-30", 180_000.0);
        Customer customer = new Customer("1075555666", "Luis Díaz", "3120000000", "Neiva");
        Rental rental = new Rental(3, car, customer, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 4), "Diana Torres");

        assertEquals("RENTED", car.getStatus(), "Estado al crear alquiler");
        rental.registerReturn(LocalDate.of(2026, 11, 4));
        assertEquals("AVAILABLE", car.getStatus(), "Estado al devolver vehículo");
        assertTrue(rental.isReturned(), "Bandera returned en true");
    }

    private static void assertEquals(double expected, double actual, String label) {
        if (Math.abs(expected - actual) > 0.001) {
            throw new AssertionError(label + ": esperado " + expected + ", obtenido " + actual);
        }
        passed++;
    }

    private static void assertEquals(long expected, long actual, String label) {
        if (expected != actual) {
            throw new AssertionError(label + ": esperado " + expected + ", obtenido " + actual);
        }
        passed++;
    }

    private static void assertEquals(String expected, String actual, String label) {
        if (!expected.equals(actual)) {
            throw new AssertionError(label + ": esperado '" + expected + "', obtenido '" + actual + "'");
        }
        passed++;
    }

    private static void assertTrue(boolean condition, String label) {
        if (!condition) {
            throw new AssertionError(label + ": se esperaba true");
        }
        passed++;
    }
}
