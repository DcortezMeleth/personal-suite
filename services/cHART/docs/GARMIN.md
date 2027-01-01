# How to connect Garmin

cHART reads Garmin with a key that only the owner can create
([why this way](decisions/0001-garmin-personal-api-from-the-backend.md)).
It takes a few minutes, once a year.

1. **Create the key** in Garmin Connect, on
   [this page](https://connect.garmin.com/app/settings/personalApiToken).
   Choose the longest validity, a year. Read the terms shown there first.
   Garmin shows the key **once**, so copy it at once, and note the day it
   expires.

2. **Put both in `infra/.env`**, without spaces around `=`:

   ```
   CHART_GARMIN_API_KEY='the key'
   CHART_GARMIN_API_KEY_EXPIRES=2027-12-31
   ```

   The date is year-month-day. Garmin does not tell cHART when a key expires;
   without the date everything works, but nothing warns you.

   **The home lab has an `infra/.env` of its own**, on the machine the apps run
   on. The laptop's file only counts for cHART running on the laptop.

3. **Start cHART's backend again**, so that it reads the file. On the home lab,
   in `infra/` there:

   ```bash
   docker compose -f docker-compose.yml -f docker-compose.homelab.yml up -d chart-backend
   ```

   `docker compose restart` is not enough: it keeps the old settings.

4. **Open Ustawienia in cHART.** It should say *Połączono* and until when the
   key is valid.

The key goes nowhere else: not into an issue, a commit, a chat or a screenshot.
If it ever does, delete it in Garmin Connect, which ends its access at once, and
create another.

## What Ustawienia can say

| It says | What it means | What to do |
|---|---|---|
| **Niepołączony** | there is no key in the configuration | the steps above |
| **Połączono** | Garmin accepts the key | nothing |
| **Klucz wkrótce wygaśnie** | 14 days or fewer are left, by the date you wrote down | delete the old key, create a new one, then steps 2–4 |
| **Garmin odrzucił klucz** | it expired, was deleted, or was copied wrong; Garmin's reason is shown if it gave one | the same |
| **Nie udało się sprawdzić** | Garmin is down, asks to slow down, or cannot be reached; the key may be fine | wait and check again; do not replace the key. If Garmin asked to slow down, it says until when, and checking earlier does not reach Garmin |
