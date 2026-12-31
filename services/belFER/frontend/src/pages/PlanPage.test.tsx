// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { PlanPage } from "./PlanPage";

/**
 * The plan page against a backend that misbehaves. Only `fetch` is replaced,
 * so the shared client's reading of a response is under test with the page.
 */

type Reply = () => Response;

const json =
  (body: unknown, status = 200): Reply =>
  () =>
    new Response(JSON.stringify(body), { status });
const noContent: Reply = () => new Response(null, { status: 204 });
const emptyBody: Reply = () => new Response("", { status: 200 });
const notFound = json({ error: "Nie ma planu" }, 404);
const broken = json({ error: "awaria bazy" }, 500);

const summary = (id: string, name: string, current: boolean) => ({
  id,
  name,
  madeBy: "ręcznie",
  createdAt: "2026-12-01T10:00:00Z",
  tookMillis: null,
  rulesKept: 20,
  rulesTotal: 20,
  current,
  madeOn: null,
  basedOn: null,
});

const timetable = (position: number) => ({
  planId: "p1",
  name: "Plan A",
  madeBy: "ręcznie",
  createdAt: "2026-12-01T10:00:00Z",
  rulesKept: 20,
  rulesTotal: 20,
  days: ["Poniedziałek"],
  slotsPerDay: 3,
  classes: ["1A"],
  teachers: [],
  rooms: [],
  randomSeed: null,
  unresolved: 0,
  entries: [
    {
      day: 0,
      position,
      length: 1,
      subject: "Matematyka",
      teachers: [],
      room: null,
      classes: ["1A"],
      half: null,
      individual: false,
      lesson: "l1",
    },
  ],
});

const SCHOOL = "/api/schools/s1";
const CURRENT = `GET ${SCHOOL}/plans/current`;
const PLANS = `GET ${SCHOOL}/plans`;
const EDITS = `POST ${SCHOOL}/plans/p1/edits`;

let replies: Record<string, Reply>;
let calls: string[];

beforeEach(() => {
  calls = [];
  replies = {
    "GET /api/schools": json([{ id: "s1", name: "Szkoła", years: 4 }]),
    [PLANS]: json([summary("p1", "Plan A", true), summary("p2", "Plan B", false)]),
    [CURRENT]: json(timetable(0)),
    [`GET ${SCHOOL}/plans/generation`]: notFound,
    [`POST ${SCHOOL}/plans/p1/preview`]: json({
      moves: [{ day: 0, position: 2, level: "ok", problems: [] }],
      swaps: [],
    }),
    [`GET ${SCHOOL}/plans/p1/rooms?lesson=l1`]: json([]),
    [EDITS]: json({
      level: "ok",
      rulesKept: 20,
      rulesTotal: 20,
      conflicts: [],
      worse: [],
      undo: { kind: "move", lesson: "l1", day: 0, position: 0 },
    }),
  };
  vi.stubGlobal("fetch", async (url: string, init?: RequestInit) => {
    const call = `${init?.method ?? "GET"} ${url}`;
    calls.push(call);
    const reply = replies[call];
    if (!reply) throw new Error(`unexpected request: ${call}`);
    return reply();
  });
});

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

const button = (name: string) => screen.getByRole<HTMLButtonElement>("button", { name });
const everyButton = (name: string) => screen.getAllByRole<HTMLButtonElement>("button", { name });
const cell = (n: number) => {
  const row = screen.getByRole("columnheader", { name: "Poniedziałek" }).closest("table")!
    .querySelectorAll("tbody tr")[n];
  return row.querySelectorAll("td")[1];
};

describe("the first load", () => {
  it("offers to generate when the backend says there is no plan (404)", async () => {
    replies[CURRENT] = notFound;
    render(<PlanPage />);
    await screen.findByText("Nie ma jeszcze ułożonego planu.");
    expect(button("Ułóż plan").disabled).toBe(false);
    expect(screen.queryByRole("button", { name: "Spróbuj ponownie" })).toBeNull();
  });

  it.each<[string, string, Reply]>([
    ["the plan answers 500", CURRENT, broken],
    ["the plan answers 204", CURRENT, noContent],
    ["the plan answers 200 with an empty body", CURRENT, emptyBody],
    ["the plan answers null", CURRENT, json(null)],
    ["the list of plans answers 204", PLANS, noContent],
    ["the list of plans answers null", PLANS, json(null)],
  ])("offers to try again, not to generate, when %s", async (_, request, reply) => {
    const good = replies[request];
    replies[request] = reply;
    render(<PlanPage />);
    const retry = await screen.findByRole("button", { name: "Spróbuj ponownie" });
    expect(screen.getByText(/Nie udało się wczytać planu/)).toBeTruthy();
    expect(screen.queryByText("Nie ma jeszcze ułożonego planu.")).toBeNull();
    expect(screen.queryByRole("button", { name: /^Ułóż plan/ })).toBeNull();

    replies[request] = good;
    fireEvent.click(retry);
    await screen.findByText("Matematyka");
    expect(screen.queryByRole("button", { name: "Spróbuj ponownie" })).toBeNull();
  });
});

describe("a move that is saved but not reloaded", () => {
  it.each<[string, Reply]>([
    ["500", broken],
    ["204", noContent],
    ["null", json(null)],
  ])("locks the stale plan until a reload succeeds (%s)", async (_, failure) => {
    render(<PlanPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Edytuj plan" }));
    fireEvent.click(screen.getByText("Matematyka"));
    await waitFor(() => expect(cell(2).className).toContain("bg-emerald-100"));

    replies[CURRENT] = failure;
    fireEvent.click(cell(2));
    const retry = await screen.findByRole("button", { name: "Spróbuj ponownie" });
    await waitFor(() => expect(button("Zakończ edycję").disabled).toBe(false));

    // The old week is still there to read, and nothing on it can be changed.
    expect(cell(0).textContent).toContain("Matematyka");
    expect(button("Ułóż plan na nowo").disabled).toBe(true);
    expect(button("Cofnij").disabled).toBe(true);
    for (const name of ["Zmień plan od tej wersji", "Zmień nazwę", "Ustaw jako obecny", "Usuń"])
      for (const b of everyButton(name)) expect(b.disabled).toBe(true);
    expect(button("Pokaż").disabled).toBe(false);

    const before = calls.length;
    fireEvent.click(screen.getByText("Matematyka"));
    fireEvent.click(cell(1));
    expect(calls.length).toBe(before);

    // Leaving the session does not open a way back into it.
    fireEvent.click(button("Zakończ edycję"));
    expect(button("Edytuj plan").disabled).toBe(true);

    replies[CURRENT] = json(timetable(2));
    fireEvent.click(retry);
    await waitFor(() => expect(cell(2).textContent).toContain("Matematyka"));
    expect(screen.queryByRole("button", { name: "Spróbuj ponownie" })).toBeNull();
    expect(button("Edytuj plan").disabled).toBe(false);
    expect(button("Ułóż plan na nowo").disabled).toBe(false);
    expect(calls.filter((c) => c === EDITS)).toHaveLength(1);
  });
});
