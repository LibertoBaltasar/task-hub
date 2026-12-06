/**
 * Rate limiting in-memory para Cloud Functions callables.
 *
 * ⚠️ Limitación conocida: Cloud Functions puede escalar a múltiples
 * instancias, y cada instancia tiene su propio Map en memoria. Un atacante
 * que distribuya peticiones entre N instancias podría eludir este límite
 * por un factor de N. Para un control exacto, migrar a Firestore-based
 * rate limiting (doc `rateLimits/{uid}/{functionName}` con contador + TTL).
 *
 * Con la app sin usuarios reales en producción hoy, este límite en memoria
 * cubre el caso de abuso básico (repetidor rápido desde un mismo contenedor).
 */
import { HttpsError } from "firebase-functions/v2/https";

const counters = new Map<string, { count: number; resetAt: number }>();

const DEFAULT_MAX_REQUESTS = 60; // por minuto
const WINDOW_MS = 60_000;

// Limpieza periódica de entradas expiradas (cada 5 min, solo en instancias
// que tienen actividad — si la instancia está idle no hay entries que limpiar).
const CLEANUP_INTERVAL_MS = 5 * 60_000;
let lastCleanup = 0;

function cleanup(): void {
  const now = Date.now();
  if (now - lastCleanup < CLEANUP_INTERVAL_MS) return;
  lastCleanup = now;
  for (const [key, entry] of counters) {
    if (now > entry.resetAt) counters.delete(key);
  }
}

/**
 * Lanza HttpsError("resource-exhausted") si el UID ha excedido el límite
 * de peticiones en la ventana actual. Llámalo al inicio de cada callable.
 */
export function checkRateLimit(
  uid: string,
  maxRequests: number = DEFAULT_MAX_REQUESTS
): void {
  cleanup();
  const now = Date.now();
  const key = uid;

  const entry = counters.get(key);
  if (!entry || now > entry.resetAt) {
    // Ventana nueva
    counters.set(key, { count: 1, resetAt: now + WINDOW_MS });
    return;
  }

  entry.count++;
  if (entry.count > maxRequests) {
    throw new HttpsError(
      "resource-exhausted",
      `Demasiadas peticiones. Límite: ${maxRequests}/min`
    );
  }
}