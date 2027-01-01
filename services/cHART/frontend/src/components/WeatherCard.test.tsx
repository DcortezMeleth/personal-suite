// @vitest-environment jsdom
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { act, cleanup, render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import type { WeatherHour } from "../api/client";
import { WeatherCard } from "./WeatherCard";

/** The card with `fetch` and the clock replaced. The town is invented and keeps UTC. */

const HOUR = 60 * 60 * 1000;

let answer: () => Response | Promise<Response>;
let asked: number;

/** Two days from midnight; each day's temperature is its number in the month. */
function forecast(today: string, change: (hour: WeatherHour, index: number) => Partial<WeatherHour> = () => ({})) {
  const hours = Array.from({ length: 48 }, (_, i) => {
    const time = new Date(Date.parse(`${today}T00:00:00Z`) + i * HOUR).toISOString().replace(".000Z", "Z");
    const hour = { time, temperature: Number(time.slice(8, 10)), feelsLike: 0, wind: 10, precipitation: 0 };
    return { ...hour, ...change(hour, i) };
  });
  return () =>
    new Response(
      JSON.stringify({ state: "known", town: "Wymyślin", fetchedAt: `${today}T00:00:00Z`, stale: false, hours }),
    );
}

beforeEach(() => {
  asked = 0;
  vi.useFakeTimers();
  vi.stubGlobal(
    "fetch",
    vi.fn(async () => {
      asked++;
      return answer();
    }),
  );
});

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  vi.useRealTimers();
});

const pass = (ms: number) => act(() => vi.advanceTimersByTimeAsync(ms));

async function openCard(at: string) {
  vi.setSystemTime(at);
  render(
    <MemoryRouter>
      <WeatherCard />
    </MemoryRouter>,
  );
  await pass(0);
}

const tomorrow = () => screen.getByText("Jutro:").parentElement!.textContent;

it("asks again when a new hour starts, and not before", async () => {
  answer = forecast("2026-01-02");
  await openCard("2026-01-02T12:30:00Z");
  await pass(29 * 60 * 1000);
  expect(asked).toBe(1);
  await pass(60 * 1000);
  expect(asked).toBe(2);
});

it("left open past midnight, shows the new today and tomorrow", async () => {
  answer = forecast("2026-01-02");
  await openCard("2026-01-02T23:30:00Z");
  expect(screen.getByText("2 °C", { selector: "strong" })).toBeTruthy();
  expect(tomorrow()).toContain("od 3 do 3 °C");

  answer = forecast("2026-01-03");
  await pass(30 * 60 * 1000);
  expect(screen.getByText("3 °C", { selector: "strong" })).toBeTruthy();
  expect(tomorrow()).toContain("od 4 do 4 °C");
});

it("does not call today tomorrow while the answer after midnight is on its way", async () => {
  answer = forecast("2026-01-02");
  await openCard("2026-01-02T23:30:00Z");
  answer = () => new Promise<Response>(() => {});
  await pass(30 * 60 * 1000);
  expect(asked).toBe(2);
  expect(screen.getByText("3 °C", { selector: "strong" })).toBeTruthy();
  expect(screen.queryByText("Jutro:")).toBeNull();
});

it("asks again when the owner comes back to the tab", async () => {
  answer = forecast("2026-01-02");
  await openCard("2026-01-02T12:30:00Z");
  document.dispatchEvent(new Event("visibilitychange"));
  await pass(0);
  expect(asked).toBe(2);
});

it("recovers a minute after the server failed", async () => {
  answer = () => new Response(JSON.stringify({ error: "awaria" }), { status: 500 });
  await openCard("2026-01-02T12:30:00Z");
  expect(screen.getByText("awaria")).toBeTruthy();

  answer = forecast("2026-01-02");
  await pass(60 * 1000);
  expect(screen.queryByText("awaria")).toBeNull();
  expect(tomorrow()).toContain("od 3 do 3 °C");
});

it("promises a dry tomorrow only when every hour is known to be dry", async () => {
  answer = forecast("2026-01-02");
  await openCard("2026-01-02T12:30:00Z");
  expect(tomorrow()).toContain("bez opadów");
  cleanup();

  // One hour missing, the others dry.
  answer = forecast("2026-01-02", (_, i) => (i === 47 ? { precipitation: null } : {}));
  await openCard("2026-01-02T12:30:00Z");
  expect(tomorrow()).toContain("opady ?");
  expect(tomorrow()).not.toContain("bez opadów");
});

it("gives a sum with hours missing as the least that will fall", async () => {
  answer = forecast("2026-01-02", (_, i) => (i === 47 ? { precipitation: null } : i === 30 ? { precipitation: 1.5 } : {}));
  await openCard("2026-01-02T12:30:00Z");
  expect(tomorrow()).toContain("opady co najmniej 1,5 mm");
});
