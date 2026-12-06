/**
 * Tests unitarios para auth.ts — validación de seguridad compartida.
 * Sigue el patrón de penalty.test.ts (jest puro, sin emulador).
 *
 * loadActiveMember / loadHouseholdTimezone / isTrustedMember / requireTrusted
 * reciben `tx: Transaction` como parámetro, así que se mockea el `db` importado
 * (solo se usa para construir paths) y el `tx` se pasa como mock manual.
 *
 * NOTA: firebase-admin y firebase-functions son ESM puros que ts-jest no puede
 * cargar con require(). Los mockeamos con jest.unstable_mockModule (ESM nativo)
 * para que los módulos reales nunca se lleguen a cargar.
 */
import { jest } from "@jest/globals";

// HttpsError mock mínimo — la clase real viene de firebase-functions/v2/https
// que a su vez tira de firebase-admin (jose/jwks-rsa ESM). Para no cargar esos
// paquetes, mockeamos el módulo completo.
class HttpsError extends Error {
  constructor(public code: string, message: string) {
    super(message);
    this.name = "HttpsError";
  }
}

await jest.unstable_mockModule("firebase-functions/v2/https", () => ({
  HttpsError
}));

const mockDoc = jest.fn((path: string) => ({ path }));

await jest.unstable_mockModule("./admin.js", () => ({
  db: { doc: mockDoc }
}));

const { requireAuth, loadActiveMember, loadHouseholdTimezone, isTrustedMember, requireTrusted } = await import("./auth.js");

function mockTx(getResult: Record<string, unknown>) {
  const get = jest.fn(async (ref: { path: string }) => {
    const data = getResult[ref.path];
    return {
      exists: data !== undefined,
      data: () => data ?? null
    };
  });
  return { get };
}

describe("requireAuth", () => {
  test("throwsOnUndefined", () => {
    expect(() => requireAuth(undefined)).toThrow(HttpsError);
    expect(() => requireAuth(undefined)).toThrow("auth-required");
  });

  test("throwsOnNull", () => {
    expect(() => requireAuth(null as unknown as undefined)).toThrow(HttpsError);
  });

  test("returnsUidOnValidInput", () => {
    expect(requireAuth("user-123")).toBe("user-123");
  });
});

describe("loadActiveMember", () => {
  test("throwsOnMissingDoc", async () => {
    const tx = mockTx({});
    await expect(loadActiveMember(tx, "hid-1", "mid-1")).rejects.toThrow(HttpsError);
    await expect(loadActiveMember(tx, "hid-1", "mid-1")).rejects.toThrow("member-not-found");
  });

  test("throwsWhenLeftAtIsNonZero", async () => {
    const tx = mockTx({
      "households/hid-1/members/mid-1": { role: "child", totalPoints: 0, leftAt: Date.now() }
    });
    await expect(loadActiveMember(tx, "hid-1", "mid-1")).rejects.toThrow(HttpsError);
    await expect(loadActiveMember(tx, "hid-1", "mid-1")).rejects.toThrow("member-not-active");
  });

  test("throwsWhenLeftAtIsNonNullButNonZero", async () => {
    const tx = mockTx({
      "households/hid-1/members/mid-1": { role: "child", totalPoints: 0, leftAt: 100 }
    });
    await expect(loadActiveMember(tx, "hid-1", "mid-1")).rejects.toThrow("member-not-active");
  });

  test("returnsMemberDocForActiveMember", async () => {
    const memberData = { role: "admin", totalPoints: 150, leftAt: 0 };
    const tx = mockTx({
      "households/hid-1/members/mid-1": memberData
    });
    const result = await loadActiveMember(tx, "hid-1", "mid-1");
    expect(result).toEqual(memberData);
  });

  test("leftAtDefaultsToZeroWhenMissing", async () => {
    const memberData = { role: "child", totalPoints: 50 };
    const tx = mockTx({
      "households/hid-1/members/mid-1": memberData
    });
    const result = await loadActiveMember(tx, "hid-1", "mid-1");
    expect(result).toEqual(memberData);
  });
});

describe("loadHouseholdTimezone", () => {
  test("returnsDefaultTzWhenHouseholdDocMissing", async () => {
    const tx = mockTx({});
    const tz = await loadHouseholdTimezone(tx, "hid-missing");
    expect(tz).toBe("Europe/Madrid");
  });

  test("returnsDefaultTzWhenTimezoneFieldIsNull", async () => {
    const tx = mockTx({
      "households/hid-1": { ownerId: "uid-1", timezone: null }
    });
    const tz = await loadHouseholdTimezone(tx, "hid-1");
    expect(tz).toBe("Europe/Madrid");
  });

  test("returnsDefaultTzWhenTimezoneFieldIsUndefined", async () => {
    const tx = mockTx({
      "households/hid-1": { ownerId: "uid-1" }
    });
    const tz = await loadHouseholdTimezone(tx, "hid-1");
    expect(tz).toBe("Europe/Madrid");
  });

  test("returnsDefaultTzForInvalidIanaValue", async () => {
    const tx = mockTx({
      "households/hid-1": { ownerId: "uid-1", timezone: "NotATimezone" }
    });
    const tz = await loadHouseholdTimezone(tx, "hid-1");
    expect(tz).toBe("Europe/Madrid");
  });

  test("returnsTimezoneFromHouseholdDoc", async () => {
    const tx = mockTx({
      "households/hid-1": { ownerId: "uid-1", timezone: "America/New_York" }
    });
    const tz = await loadHouseholdTimezone(tx, "hid-1");
    expect(tz).toBe("America/New_York");
  });
});

describe("isTrustedMember", () => {
  test("throwsWhenHouseholdNotFound", async () => {
    const tx = mockTx({});
    await expect(isTrustedMember(tx, "hid-missing", "uid-1")).rejects.toThrow(HttpsError);
    await expect(isTrustedMember(tx, "hid-missing", "uid-1")).rejects.toThrow("household-not-found");
  });

  test("returnsTrueForOwner", async () => {
    const tx = mockTx({
      "households/hid-1": { ownerId: "uid-1" }
    });
    const result = await isTrustedMember(tx, "hid-1", "uid-1");
    expect(result).toBe(true);
  });

  test("returnsFalseForNonOwnerWhenMemberDocMissing", async () => {
    const tx = mockTx({
      "households/hid-1": { ownerId: "owner-1" }
    });
    const result = await isTrustedMember(tx, "hid-1", "uid-1");
    expect(result).toBe(false);
  });

  test("returnsFalseForNonOwnerWhenMemberIsChild", async () => {
    const tx = mockTx({
      "households/hid-1": { ownerId: "owner-1" },
      "households/hid-1/members/uid-1": { role: "child", totalPoints: 0, leftAt: 0 }
    });
    const result = await isTrustedMember(tx, "hid-1", "uid-1");
    expect(result).toBe(false);
  });

  test("returnsFalseForInactiveAdminMember", async () => {
    const tx = mockTx({
      "households/hid-1": { ownerId: "owner-1" },
      "households/hid-1/members/uid-1": { role: "admin", totalPoints: 0, leftAt: 100 }
    });
    const result = await isTrustedMember(tx, "hid-1", "uid-1");
    expect(result).toBe(false);
  });

  test("returnsTrueForActiveAdminMember", async () => {
    const tx = mockTx({
      "households/hid-1": { ownerId: "owner-1" },
      "households/hid-1/members/uid-1": { role: "admin", totalPoints: 0, leftAt: 0 }
    });
    const result = await isTrustedMember(tx, "hid-1", "uid-1");
    expect(result).toBe(true);
  });
});

describe("requireTrusted", () => {
  test("throwsWhenNotTrusted", async () => {
    const tx = mockTx({
      "households/hid-1": { ownerId: "owner-1" }
    });
    await expect(requireTrusted(tx, "hid-1", "uid-1")).rejects.toThrow(HttpsError);
    await expect(requireTrusted(tx, "hid-1", "uid-1")).rejects.toThrow("not-trusted");
  });

  test("doesNotThrowForOwner", async () => {
    const tx = mockTx({
      "households/hid-1": { ownerId: "uid-1" }
    });
    await expect(requireTrusted(tx, "hid-1", "uid-1")).resolves.toBeUndefined();
  });

  test("doesNotThrowForActiveAdmin", async () => {
    const tx = mockTx({
      "households/hid-1": { ownerId: "owner-1" },
      "households/hid-1/members/uid-1": { role: "admin", totalPoints: 0, leftAt: 0 }
    });
    await expect(requireTrusted(tx, "hid-1", "uid-1")).resolves.toBeUndefined();
  });
});