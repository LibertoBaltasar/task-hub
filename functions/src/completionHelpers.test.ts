/**
 * Tests unitarios para completionHelpers.ts — calculateNextDueDate,
 * effectiveDueDateForTask, effectiveDueDateForAssignment.
 *
 * calculateNextDueDate delega en nextOccurrence de rules.ts (testeado en
 * rules.test.ts); aquí se verifica el enrutamiento y los casos borde.
 */
import { jest } from "@jest/globals";
import {
  calculateNextDueDate,
  effectiveDueDateForTask,
  effectiveDueDateForAssignment
} from "./completionHelpers.js";
import { localDateTimeToEpoch } from "./dates.js";
import { nextOccurrence, endOfDueDay, DEFAULT_TZ } from "./rules.js";

const TZ = DEFAULT_TZ;

function epochOf(year: number, month: number, day: number, hour = 12): number {
  return localDateTimeToEpoch(year, month, day, hour, 0, 0, TZ);
}

// ── calculateNextDueDate ────────────────────────────────────────────

describe("calculateNextDueDate", () => {
  test("returnsNullForOnceFrequency", () => {
    const task = { frequency: "once", recurrenceDay: null, recurrenceDays: [] };
    expect(calculateNextDueDate(task, 1000, TZ)).toBeNull();
  });

  test("returnsNullForUnknownFrequency", () => {
    const task = { frequency: "fortnightly", recurrenceDay: null, recurrenceDays: [] };
    expect(calculateNextDueDate(task, 1000, TZ)).toBeNull();
  });

  test("daily_delegatesToNextOccurrence", () => {
    const task = { frequency: "daily", recurrenceDay: null, recurrenceDays: [] };
    const now = epochOf(2024, 3, 15);
    const result = calculateNextDueDate(task, now, TZ);
    const expected = nextOccurrence(now, "daily", null, [], TZ);
    expect(result).toBe(expected);
  });

  test("weekly_withDay_delegatesToNextOccurrence", () => {
    const task = { frequency: "weekly", recurrenceDay: 1, recurrenceDays: [] };
    const now = epochOf(2024, 3, 15);
    const result = calculateNextDueDate(task, now, TZ);
    const expected = nextOccurrence(now, "weekly", 1, [], TZ);
    expect(result).toBe(expected);
  });

  test("weekly_withDays_delegatesToNextOccurrence", () => {
    const task = { frequency: "weekly", recurrenceDay: null, recurrenceDays: [1, 3] };
    const now = epochOf(2024, 3, 15);
    const result = calculateNextDueDate(task, now, TZ);
    const expected = nextOccurrence(now, "weekly", null, [1, 3], TZ);
    expect(result).toBe(expected);
  });

  test("monthly_delegatesToNextOccurrence", () => {
    const task = { frequency: "monthly", recurrenceDay: 15, recurrenceDays: [] };
    const now = epochOf(2024, 3, 10);
    const result = calculateNextDueDate(task, now, TZ);
    const expected = nextOccurrence(now, "monthly", 15, [], TZ);
    expect(result).toBe(expected);
  });

  test("usesDefaultTzWhenOmitted", () => {
    const task = { frequency: "daily", recurrenceDay: null, recurrenceDays: [] };
    const now = epochOf(2024, 3, 15);
    const result = calculateNextDueDate(task, now);
    const expected = nextOccurrence(now, "daily", null, [], DEFAULT_TZ);
    expect(result).toBe(expected);
  });
});

// ── effectiveDueDateForTask ──────────────────────────────────────────

describe("effectiveDueDateForTask", () => {
  test("onceFrequency_returnsDueDate", () => {
    const task = { frequency: "once", dueDate: 1000, nextDueAt: null };
    expect(effectiveDueDateForTask(task, TZ)).toBe(1000);
  });

  test("onceFrequency_returnsDueDateEvenWhenNextDueAtPresent", () => {
    const task = { frequency: "once", dueDate: 1000, nextDueAt: 2000 };
    expect(effectiveDueDateForTask(task, TZ)).toBe(1000);
  });

  test("recurringWithNextDueAt_returnsEndOfDueDay", () => {
    const task = { frequency: "daily", dueDate: 0, nextDueAt: 1000 };
    const expected = endOfDueDay(1000, TZ);
    expect(effectiveDueDateForTask(task, TZ)).toBe(expected);
  });

  test("recurringWithoutNextDueAt_fallsBackToDueDate", () => {
    const task = { frequency: "daily", dueDate: 5000, nextDueAt: null };
    expect(effectiveDueDateForTask(task, TZ)).toBe(5000);
  });

  test("recurringWithZeroNextDueAt_returnsEndOfDueDay", () => {
    const task = { frequency: "weekly", dueDate: 5000, nextDueAt: 0 };
    const expected = endOfDueDay(0, TZ);
    expect(effectiveDueDateForTask(task, TZ)).toBe(expected);
  });

  test("usesDefaultTzWhenOmitted", () => {
    const task = { frequency: "daily", dueDate: 0, nextDueAt: 1000 };
    const result = effectiveDueDateForTask(task);
    const expected = endOfDueDay(1000, DEFAULT_TZ);
    expect(result).toBe(expected);
  });
});

// ── effectiveDueDateForAssignment ────────────────────────────────────

describe("effectiveDueDateForAssignment", () => {
  test("onceFrequency_returnsAssignmentDueDate", () => {
    const task = { frequency: "once" };
    expect(effectiveDueDateForAssignment(task, 1000, TZ)).toBe(1000);
  });

  test("recurringWithNonZeroDueDate_returnsEndOfDueDay", () => {
    const task = { frequency: "daily" };
    const expected = endOfDueDay(1000, TZ);
    expect(effectiveDueDateForAssignment(task, 1000, TZ)).toBe(expected);
  });

  test("recurringWithZeroDueDate_returnsZero", () => {
    const task = { frequency: "daily" };
    expect(effectiveDueDateForAssignment(task, 0, TZ)).toBe(0);
  });

  test("weeklyWithNonZeroDueDate_returnsEndOfDueDay", () => {
    const task = { frequency: "weekly" };
    const expected = endOfDueDay(5000, TZ);
    expect(effectiveDueDateForAssignment(task, 5000, TZ)).toBe(expected);
  });

  test("monthlyWithNonZeroDueDate_returnsEndOfDueDay", () => {
    const task = { frequency: "monthly" };
    const expected = endOfDueDay(2000, TZ);
    expect(effectiveDueDateForAssignment(task, 2000, TZ)).toBe(expected);
  });

  test("usesDefaultTzWhenOmitted", () => {
    const task = { frequency: "daily" };
    const result = effectiveDueDateForAssignment(task, 1000);
    const expected = endOfDueDay(1000, DEFAULT_TZ);
    expect(result).toBe(expected);
  });
});