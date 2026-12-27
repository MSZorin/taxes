package com.taxes.tax;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

// math checks.
class TaxMathTest {
	@Test
	void baseTaxRoundsDown() {
		assertEquals(24L, TaxMath.baseTax(99L, 25));
		assertEquals(25L, TaxMath.baseTax(100L, 25));
		assertEquals(0L, TaxMath.baseTax(3L, 25));
		assertEquals(0L, TaxMath.baseTax(0L, 25));
		assertEquals(0L, TaxMath.baseTax(100L, 0));
	}

	@Test
	void planInterestRoundsUp() {
		assertEquals(1L, TaxMath.planInterest(1L, 10));
		assertEquals(10L, TaxMath.planInterest(100L, 10));
		assertEquals(11L, TaxMath.planInterest(101L, 10));
		assertEquals(0L, TaxMath.planInterest(100L, 0));
		assertEquals(0L, TaxMath.planInterest(0L, 10));
	}

	@Test
	void debtInterestRoundsDown() {
		assertEquals(4L, TaxMath.debtInterest(99L, 5));
		assertEquals(5L, TaxMath.debtInterest(100L, 5));
		assertEquals(0L, TaxMath.debtInterest(19L, 5));
	}

	@Test
	void dayAndDueTimeUseWorldClockTicks() {
		assertEquals(0L, TaxMath.currentDay(0L));
		assertEquals(0L, TaxMath.currentDay(23999L));
		assertEquals(1L, TaxMath.currentDay(24000L));
		assertEquals(-1L, TaxMath.currentDay(-1L));
		assertEquals(72000L, TaxMath.dueTime(24000L, 2));
	}
}
