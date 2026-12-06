/**
 * Tests unitarios para dates.ts — aritmética de fechas de calendario.
 * Sigue el patrón de penalty.test.ts / rules.test.ts: funciones puras, sin mocks.
 */
import {
  epochToLocalDate,
  localMidnightToEpoch,
  addDays,
  addMonthsYM,
  compareLocalDate,
  LocalDate
} from "./dates.js";

const TZ = "Europe/Madrid";
const UTC_TZ = "UTC";

describe("epochToLocalDate", () => {
  test("epochZeroIs19700101InUtc", () => {
    const d = epochToLocalDate(0, UTC_TZ);
    expect(d).toEqual({ year: 1970, month: 1, day: 1 });
  });

  test("knownDateInMadridWinter", () => {
    // 2024-01-15T00:00:00+01:00 (CET) = 1705273200000 ms UTC
    const d = epochToLocalDate(1705273200000, TZ);
    expect(d).toEqual({ year: 2024, month: 1, day: 15 });
  });

  test("knownDateInMadridSummer", () => {
    // 2024-06-15T00:00:00+02:00 (CEST) = 1718402400000 ms UTC
    const d = epochToLocalDate(1718402400000, TZ);
    expect(d).toEqual({ year: 2024, month: 6, day: 15 });
  });

  test("lastDayOfYear", () => {
    // 2024-12-31T00:00:00+01:00 = 1735605900000
    const d = epochToLocalDate(1735605900000, TZ);
    expect(d).toEqual({ year: 2024, month: 12, day: 31 });
  });

  test("negativeEpoch", () => {
    // -86400000 ms = 1969-12-31 UTC
    const d = epochToLocalDate(-86400000, UTC_TZ);
    expect(d).toEqual({ year: 1969, month: 12, day: 31 });
  });
});

describe("localMidnightToEpoch", () => {
  test("roundTripMatchesInputDateInMadrid", () => {
    const date: LocalDate = { year: 2024, month: 3, day: 15 };
    const epochMs = localMidnightToEpoch(date, TZ);
    const roundTrip = epochToLocalDate(epochMs, TZ);
    expect(roundTrip).toEqual(date);
  });

  test("roundTripMatchesInputDateInUtc", () => {
    const date: LocalDate = { year: 2024, month: 12, day: 25 };
    const epochMs = localMidnightToEpoch(date, UTC_TZ);
    const roundTrip = epochToLocalDate(epochMs, UTC_TZ);
    expect(roundTrip).toEqual(date);
  });

  test("leapYearRoundTrip", () => {
    const date: LocalDate = { year: 2024, month: 2, day: 29 };
    const epochMs = localMidnightToEpoch(date, TZ);
    const roundTrip = epochToLocalDate(epochMs, TZ);
    expect(roundTrip).toEqual(date);
  });

  test("nonLeapYearFeb28RoundTrip", () => {
    const date: LocalDate = { year: 2023, month: 2, day: 28 };
    const epochMs = localMidnightToEpoch(date, TZ);
    const roundTrip = epochToLocalDate(epochMs, TZ);
    expect(roundTrip).toEqual(date);
  });

  test("yearBoundaryRoundTrip", () => {
    const date: LocalDate = { year: 2024, month: 12, day: 31 };
    const epochMs = localMidnightToEpoch(date, TZ);
    const roundTrip = epochToLocalDate(epochMs, TZ);
    expect(roundTrip).toEqual(date);
  });

  test("januaryFirstRoundTrip", () => {
    const date: LocalDate = { year: 2025, month: 1, day: 1 };
    const epochMs = localMidnightToEpoch(date, TZ);
    const roundTrip = epochToLocalDate(epochMs, TZ);
    expect(roundTrip).toEqual(date);
  });
});

describe("addDays", () => {
  test("addOneDay", () => {
    expect(addDays({ year: 2024, month: 1, day: 1 }, 1)).toEqual({ year: 2024, month: 1, day: 2 });
  });

  test("subtractOneDay", () => {
    expect(addDays({ year: 2024, month: 1, day: 1 }, -1)).toEqual({ year: 2023, month: 12, day: 31 });
  });

  test("monthBoundaryForward", () => {
    expect(addDays({ year: 2024, month: 1, day: 31 }, 1)).toEqual({ year: 2024, month: 2, day: 1 });
  });

  test("monthBoundaryBackward", () => {
    expect(addDays({ year: 2024, month: 3, day: 1 }, -1)).toEqual({ year: 2024, month: 2, day: 29 });
  });

  test("yearBoundaryForward", () => {
    expect(addDays({ year: 2024, month: 12, day: 31 }, 1)).toEqual({ year: 2025, month: 1, day: 1 });
  });

  test("yearBoundaryBackward", () => {
    expect(addDays({ year: 2025, month: 1, day: 1 }, -1)).toEqual({ year: 2024, month: 12, day: 31 });
  });

  test("zeroDelta", () => {
    expect(addDays({ year: 2024, month: 6, day: 15 }, 0)).toEqual({ year: 2024, month: 6, day: 15 });
  });

  test("leapYearFeb28PlusOne", () => {
    expect(addDays({ year: 2024, month: 2, day: 28 }, 1)).toEqual({ year: 2024, month: 2, day: 29 });
  });

  test("leapYearFeb29PlusOne", () => {
    expect(addDays({ year: 2024, month: 2, day: 29 }, 1)).toEqual({ year: 2024, month: 3, day: 1 });
  });

  test("nonLeapYearFeb28PlusOne", () => {
    expect(addDays({ year: 2023, month: 2, day: 28 }, 1)).toEqual({ year: 2023, month: 3, day: 1 });
  });

  test("largeDelta", () => {
    expect(addDays({ year: 2024, month: 1, day: 1 }, 365)).toEqual({ year: 2024, month: 12, day: 31 });
  });

  test("negativeLargeDelta", () => {
    expect(addDays({ year: 2024, month: 12, day: 31 }, -365)).toEqual({ year: 2024, month: 1, day: 1 });
  });
});

describe("addMonthsYM", () => {
  test("addOneMonth", () => {
    expect(addMonthsYM(2024, 1, 1)).toEqual({ year: 2024, month: 2 });
  });

  test("subtractOneMonth", () => {
    expect(addMonthsYM(2024, 3, -1)).toEqual({ year: 2024, month: 2 });
  });

  test("yearRolloverForward", () => {
    expect(addMonthsYM(2024, 12, 1)).toEqual({ year: 2025, month: 1 });
  });

  test("yearRolloverBackward", () => {
    expect(addMonthsYM(2024, 1, -1)).toEqual({ year: 2023, month: 12 });
  });

  test("multipleYearsForward", () => {
    expect(addMonthsYM(2024, 1, 24)).toEqual({ year: 2026, month: 1 });
  });

  test("multipleYearsBackward", () => {
    expect(addMonthsYM(2024, 1, -24)).toEqual({ year: 2022, month: 1 });
  });

  test("zeroDelta", () => {
    expect(addMonthsYM(2024, 6, 0)).toEqual({ year: 2024, month: 6 });
  });

  test("crossingMultipleYears", () => {
    expect(addMonthsYM(2023, 6, 18)).toEqual({ year: 2024, month: 12 });
  });

  test("negativeCrossingMultipleYears", () => {
    expect(addMonthsYM(2024, 6, -18)).toEqual({ year: 2022, month: 12 });
  });

  test("add12MonthsStaysInSameMonth", () => {
    expect(addMonthsYM(2024, 3, 12)).toEqual({ year: 2025, month: 3 });
  });
});

describe("compareLocalDate", () => {
  test("equalDates", () => {
    expect(compareLocalDate({ year: 2024, month: 3, day: 15 }, { year: 2024, month: 3, day: 15 })).toBe(0);
  });

  test("aLessThanB_byYear", () => {
    expect(compareLocalDate({ year: 2023, month: 12, day: 31 }, { year: 2024, month: 1, day: 1 })).toBe(-1);
  });

  test("aGreaterThanB_byYear", () => {
    expect(compareLocalDate({ year: 2025, month: 1, day: 1 }, { year: 2024, month: 12, day: 31 })).toBe(1);
  });

  test("aLessThanB_byMonth", () => {
    expect(compareLocalDate({ year: 2024, month: 1, day: 31 }, { year: 2024, month: 2, day: 1 })).toBe(-1);
  });

  test("aGreaterThanB_byMonth", () => {
    expect(compareLocalDate({ year: 2024, month: 3, day: 1 }, { year: 2024, month: 2, day: 28 })).toBe(1);
  });

  test("aLessThanB_byDay", () => {
    expect(compareLocalDate({ year: 2024, month: 6, day: 14 }, { year: 2024, month: 6, day: 15 })).toBe(-1);
  });

  test("aGreaterThanB_byDay", () => {
    expect(compareLocalDate({ year: 2024, month: 6, day: 16 }, { year: 2024, month: 6, day: 15 })).toBe(1);
  });
});