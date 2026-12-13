package com.wellnr.home.services;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Month;
import java.time.MonthDay;
import java.time.temporal.TemporalAdjusters;
import java.util.Set;

/**
 * Decides on which days all lights stay on around the clock.
 * <p>
 * Festive days are:
 * <ul>
 *     <li>Dec 24, 25, 26 and 31, and Jan 1;</li>
 *     <li>every Saturday and Sunday from the Saturday before the first Advent Sunday up to and including Jan 6.</li>
 * </ul>
 */
public final class FestiveDays {

    private static final Set<MonthDay> HOLIDAYS = Set.of(
        MonthDay.of(Month.DECEMBER, 24),
        MonthDay.of(Month.DECEMBER, 25),
        MonthDay.of(Month.DECEMBER, 26),
        MonthDay.of(Month.DECEMBER, 31),
        MonthDay.of(Month.JANUARY, 1)
    );

    private static final MonthDay EPIPHANY = MonthDay.of(Month.JANUARY, 6);

    private FestiveDays() {
    }

    public static boolean isFestiveDay(LocalDate date) {
        return HOLIDAYS.contains(MonthDay.from(date)) || (isWeekend(date) && isInChristmasSeason(date));
    }

    /**
     * Returns the first Advent Sunday of the given year: the fourth Sunday before Christmas Day.
     */
    static LocalDate firstAdventSunday(int year) {
        var fourthAdventSunday = LocalDate.of(year, Month.DECEMBER, 24)
            .with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY));

        return fourthAdventSunday.minusWeeks(3);
    }

    /**
     * Returns whether the date lies between the Saturday before the first Advent Sunday and Jan 6, both included.
     */
    public static boolean isInChristmasSeason(LocalDate date) {
        if (date.getMonth() == Month.JANUARY) {
            return !MonthDay.from(date).isAfter(EPIPHANY);
        }

        var seasonStart = firstAdventSunday(date.getYear()).minusDays(1);
        return !date.isBefore(seasonStart);
    }

    private static boolean isWeekend(LocalDate date) {
        var day = date.getDayOfWeek();
        return day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY;
    }

}
