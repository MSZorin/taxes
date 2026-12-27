package com.taxes.tax;

// math helpers.
public final class TaxMath {
	public static final long TICKS_PER_DAY = 24000L;

	private TaxMath() {
	}

	public static long percentFloor(long amount, int percent) {
		if (amount <= 0L || percent <= 0) {
			return 0L;
		}
		return Math.floorDiv(amount * (long) percent, 100L);
	}

	public static long percentCeil(long amount, int percent) {
		if (amount <= 0L || percent <= 0) {
			return 0L;
		}
		return (amount * (long) percent + 99L) / 100L;
	}

	public static long baseTax(long eligibleTotal, int ratePercent) {
		return percentFloor(eligibleTotal, ratePercent);
	}

	public static long debtInterest(long debt, int percent) {
		return percentFloor(debt, percent);
	}

	public static long planInterest(long balance, int percent) {
		return percentCeil(balance, percent);
	}

	public static long dueTime(long now, int delayDays) {
		return now + (long) delayDays * TICKS_PER_DAY;
	}

	public static long currentDay(long worldTime) {
		return Math.floorDiv(worldTime, TICKS_PER_DAY);
	}
}
