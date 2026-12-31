# Moving lessons by hand — UC-41 … UC-43

**Decided and built 2026-12-18.** How a planner changes a finished week one lesson at a
time, and is told at once what each change breaks. Roadmap item 5.1.

---

## 1. Decided with the planner's side, 2026-12-18

1. **Edits make a new version.** The week FET found is never changed in
   place; the planner edits a copy, and the original stays in "Wersje planu".
2. **Breaking a rule is allowed, with a warning.** This changes UC-43, which
   had a hard-rule break rejected: planners break a rule on purpose and fix it
   with the next move, and a refusal would stop that.
3. **Both ways of moving:** drag a lesson onto a cell, or click the lesson and
   then the cell.
4. **The class view first.** The teacher, room and whole-school views stay
   read-only for now.
5. **A lesson's room can be changed** without moving it.

## 2. What the planner does

- **"Edytuj plan"** on the plan being shown (current or older), in the class
  view. That copies it into a new version, *Zmiany ręczne w „⟨base⟩”*, which
  becomes current. Like a re-plan, the base stays in the history and "Co się
  zmieniło" compares the copy against it.
- **One version per editing session.** Every change is saved straight away
  into that copy. *Zakończ edycję* ends the session; editing another version
  later starts a new copy. So the history reads as sessions, not as single
  moves. Editing a hand-made version that is current goes on in it rather
  than copying it again — a reloaded page would otherwise leave copies of
  copies. Undo covers the changes made since the page was opened.
- **Pick a lesson** (click it, or start dragging it). Every hour of the
  class's week and every lesson it could swap with is then coloured by what
  doing it would do: green — nothing newly broken; amber — only free periods
  or the length of a day got worse; red — a clash, or any other rule. The
  reasons for the place under the pointer are shown above the grid, in a box
  of fixed height: one that grew and shrank pushed the grid down, and a click
  meant for one hour landed on the next (found testing).
- **Drop it on the strip under an hour's lessons:** the lesson moves there.
  **Drop it on another lesson:** the two swap hours. Drops work before the
  colours arrive — a quick drag would otherwise land on nothing — and the
  server still refuses what cannot be done. Escape, or clicking the picked
  lesson again, puts it down.
- **Rooms follow:** a lesson keeps its room when it is free at the new hour;
  otherwise it takes a free one that suits it — in a swap, the partner's
  first. Keeping rooms regardless made every one of 47 swaps tried on 1A a
  room clash.
- **After every change** a panel lists what is broken now that was not before,
  in words: *2C ma już wtedy lekcję*, *AB uczy wtedy w 3A*, *AB jest wtedy
  niedostępny*, *sala 12 jest zajęta*, and any rule whose count got worse.
- **Sala:** with a lesson picked, a list of rooms marks each as free or taken
  at that hour and as suitable or not for the subject. Choosing one changes
  only the room.
- **Cofnij** undoes the last change of the session, as many times as there
  were changes.
- **If the plan cannot be reloaded** after a change, the week last loaded stays
  on screen to read, and nothing on the page can change a plan or start a
  generation until *Spróbuj ponownie* (or showing another version) succeeds.
  The next change would otherwise be made against a week the server no longer
  has. The session is not lost: it goes on once the plan is back.

## 3. What moves together

- **A block moves whole.** A double lesson moves to a start hour and takes
  the next hour too. Swapping needs two blocks of the same length; a cell
  where that does not hold is not offered.
- **A cross-class unit moves together.** Its groups must be at one hour (R4),
  so picking it in any of its classes moves every group of that block.
- **Halves move alone.** A group lesson (/1, /2) is its own lesson; the other
  half's lesson at that hour stays put.
- **Individual tuition** is not on a class's week, so it is not moved in the
  class view. It moves when the teacher view becomes editable.

## 4. How it is checked

The same checker that judges every generated week (`PlanCheck`, ADR 0004)
judges the edited one. Nothing new decides what a rule is.

- **After a change:** the whole week is checked again; the rules whose count
  went up are reported, along with conflicts named from the lessons at the
  target hour: class, teacher, room and teacher availability. The version's
  "reguły: N/M" is updated, so an edited week that breaks something says so in
  the history as well.
- **When previewing:** each candidate hour and swap is checked the same way,
  as if done. For a lesson of 1A that is 39 hours and 47 swaps, each a check
  of ~1300 lessons: 2 s one after another, 0.6 s side by side on the laptop.
- **Amber is not red** because the school's free-period limits (1 a day, 2 a
  week) are tight enough that nearly every change of a finished week touches
  one. In the first test, of 39 hours for one lesson 5 were amber and none
  green; of 47 swaps, 1 was amber. A full week has little slack, and that is
  what the planner is being shown.

## 5. Which lesson is which

A lesson in a plan is named the way FET's answers name it: a lesson line, a
cross-class group or a tuition lesson, and the block's number (`LessonRef`).
The database already keeps each of those unique within a plan, so this is the
identity the screen sends back, with no new column.

## 6. Not in this version

- Editing in the teacher, room and whole-school views.
- Moving individual tuition.
- Pinning lessons so a later re-plan keeps them (REPLAN.md §2 left it to the
  school).
- Undo across sessions. An earlier session's copy is in the history; making
  it current again is the way back.
