/**
 * Random id generated once per browser and sent as `X-Install-Id`, so abuse limits apply per
 * device instead of per network. The server only stores a keyed hash of it.
 */
const KEY = 'taxistes.installId';

let cached: string | undefined;

export function installId(): string {
  if (cached) return cached;
  try {
    cached = localStorage.getItem(KEY) ?? undefined;
    if (!cached) {
      cached = crypto.randomUUID();
      localStorage.setItem(KEY, cached);
    }
  } catch {
    cached ??= crypto.randomUUID(); // storage blocked: one id per page load
  }
  return cached;
}
