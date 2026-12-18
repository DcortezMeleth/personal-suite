/**
 * Polish counts three ways: "1 lekcja", "2–4 lekcje" (and 22–24, 32–34 …),
 * "5 lekcji" (and 12–14, which look like the second case and are not).
 * The word only; the caller places the number. Mirrors the backend's
 * bel.domain.Polish.
 */
export function plural(n: number, one: string, few: string, many: string): string {
  if (n === 1) return one;
  const tens = n % 100;
  const units = n % 10;
  return units >= 2 && units <= 4 && !(tens >= 12 && tens <= 14) ? few : many;
}
