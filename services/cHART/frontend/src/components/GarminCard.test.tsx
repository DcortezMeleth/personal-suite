// @vitest-environment jsdom
import { StrictMode } from "react";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { GarminCard } from "./GarminCard";

/** The card with only `fetch` replaced; each question waits for its answer. */

let answers: ((response: Response) => void)[];

const status = (state: string, rest: object = {}) =>
  new Response(
    JSON.stringify({
      state,
      reason: null,
      httpStatus: state === "unavailable" ? 503 : null,
      retryAt: null,
      expiresOn: null,
      daysLeft: null,
      expiryUnreadable: false,
      ...rest,
    }),
  );

beforeEach(() => {
  answers = [];
  vi.stubGlobal(
    "fetch",
    vi.fn(() => new Promise<Response>((resolve) => answers.push(resolve))),
  );
});

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

const openCard = () =>
  render(
    <StrictMode>
      <GarminCard />
    </StrictMode>,
  );

it("asks once when opened, though StrictMode mounts it twice", async () => {
  openCard();
  expect(answers).toHaveLength(1);
  answers[0](status("connected"));
  await screen.findByText("✓ Połączono");
  expect(answers).toHaveLength(1);
});

it("asks again on request, also after a failed check", async () => {
  openCard();
  answers[0](new Response(JSON.stringify({ error: "awaria" }), { status: 500 }));
  await screen.findByText("awaria");

  fireEvent.click(screen.getByText("Sprawdź ponownie"));
  expect(answers).toHaveLength(2);
  answers[1](status("unavailable"));
  await screen.findByText("! Nie udało się sprawdzić");
  expect(screen.queryByText("awaria")).toBeNull();

  fireEvent.click(screen.getByText("Sprawdź ponownie"));
  expect(answers).toHaveLength(3);
  answers[2](status("connected"));
  await screen.findByText("✓ Połączono");
});

it("says until when Garmin wants to be left alone", async () => {
  openCard();
  // Without a zone it is local time, so the test passes in any.
  answers[0](status("unavailable", { httpStatus: 429, retryAt: "2026-03-01T14:35:00" }));
  await screen.findByText(/nie będzie go pytać do 1 marca 2026.*14:35.*po tym czasie/);
});
