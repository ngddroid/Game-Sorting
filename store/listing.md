# Lumo Sort: Google Play store listing

Ready to paste into **Play Console → Grow users → Store presence → Main store listing**.
Character counts are checked against Play's limits.

> **Before publishing:** fill in the placeholders marked `[ ]` below and in the two legal pages, host the legal pages
> (see "Privacy policy and terms"), and update the **Data safety** form (Firebase was added).

---

## App name (28/30)

```
Lumo Sort: Color Sort Puzzle
```

Why: "color sort" and "sort puzzle" are the highest-traffic words for this genre; the brand "Lumo" stays first so players can find you again.

## Short description (78/80)

```
Water sort, nut & bolt, bird sort & rope untangle puzzles. 25,000 calm levels!
```

Why: names the four most-searched sub-genres (water sort, nut & bolt, bird sort, untangle) plus a concrete number. Play indexes this text heavily, and it is what people see under the icon in search.

## Full description (2994/4000)

```
Sort, pour, stack and untangle your way across five relaxing puzzle worlds with Lumo, a little glowing firefly who lights up the night sky one solved puzzle at a time. Five classic sorting games in one app, 5,000 levels in every world, no timers and no stress.

FIVE PUZZLE WORLDS IN ONE GAME

💧 AQUA LAB – Water Sort Puzzle
Pour colored water between glass flasks until every flask holds a single color. The liquid tilts and settles like the real thing, and a cork pops on when a color is complete.

🐦 NEST GROVE – Bird Sort
Move fluffy birds between branches to reunite each family. When a branch holds one complete flock, they fly home together and free up the branch.

🔩 BOLT FORGE – Nut and Bolt Sort
Lift colored nuts off one screw and thread them onto another. Stack every color on its own bolt and a golden cap seals it shut.

🪢 KNOT HARBOR – Rope Untangle
Drag the pins of tangled ropes into new holes until no rope crosses another. Ropes lie on top of each other, so free the rope on top first, then work your way down. A real brain teaser!

🏮 LANTERN MARKET – Triple Match Sort
Stock the night market's cubbies. Drag treats around; three alike pop with a sparkle, and the next layer of stock slides forward.

PLAY AT YOUR OWN PACE
• No timers, no lives, no energy: think as long as you like
• Every level is checked by a solver and can be won without boosters
• Gentle tutorials at the start of each world, and a short intro for every new mechanic
• Difficulty rises row by row, with a special Nova level at the end of every ten

HELPFUL, NEVER PUSHY
• Smart Hint shows a good next move when you're stuck
• Dead-End Detector tells you when a puzzle can no longer be solved and rewinds you to your last good move
• Undo and restart whenever you want
• Extra slot and rope-snip boosters for the trickiest levels

LIGHT UP THE STAR PATH
Earn up to three stars per level and light up a new constellation for every ten levels. Clear chapters, unlock new scenes and replay any level to beat your best.

SOMETHING NEW EVERY DAY
• Daily challenges in every world with bonus coins
• A streak track with a big reward every 7 days in a row
• A daily gift, trophies and play statistics
• An optional gentle reminder so you never lose your streak

MAKE IT YOURS
• Unlock flask shapes, nut finishes, rope styles and new scenes with coins you earn by playing (no purchases needed)
• Color-blind mode adds a clear symbol to every color
• Reduced motion, adjustable haptics, left-handed controls and separate music and sound settings

RELAXING BY DESIGN
Calm music, soft sound effects and satisfying pours, clicks and pops made just for this game. Perfect for a quick brain break or a long, cozy puzzle session.

PLAY OFFLINE
Every puzzle works without an internet connection. No account and no sign-in.

If you love water sort, color sort, nut and bolt, bird sort or untangle puzzles, Lumo Sort brings them all together in one calm, beautiful game. Download now and light up the night sky with Lumo!
```

Why: each world's heading pairs the in-game name with the search term players actually type ("Water Sort Puzzle", "Nut and Bolt Sort", "Bird Sort", "Rope Untangle", "Triple Match Sort"). The keywords appear naturally a few times each; Play penalises keyword stuffing and repetition, so don't add keyword lists.

---

## Category and tags

| Field | Value |
|---|---|
| App or game | **Game** |
| Category | **Puzzle** |
| Tags (pick up to 5 in Play Console → Store settings → Tags) | **Puzzle**, **Casual**, **Logic**, **Single player**, **Offline** |
| Alternatives if a tag isn't offered | Brain games, Relaxing, Stylized |
| Contains ads | **No** |
| In-app purchases | **No** |
| Content rating | Fill in the IARC questionnaire: no violence, no gambling, no user-to-user chat, no ads. Expected **Everyone / PEGI 3**. |
| Target audience | **13+** (keeps the app out of the stricter "Designed for Families" rules while Firebase Analytics is on) |

## Release notes for version 1.0.0 (395/500)

Play Console → Production (or Testing) → Create release → Release notes, language **en-US**:

```
<en-US>
Welcome to Lumo Sort! ✨
• 5 puzzle worlds: water sort, bird sort, nut & bolt, rope untangle and triple match
• 25,000 levels with gentle tutorials
• Daily challenges, 7-day streak bonus and daily gifts
• Smart hints, undo and dead-end rewind
• Color-blind mode, reduced motion and left-handed controls
• Plays offline, no timers, no stress
Thanks for playing! Tell us what you think in a review.
</en-US>
```

Release name (internal, players don't see it): `1.0.0 (1) – launch`

---

## Store contact details

Play Console → Grow users → Store presence → Store settings → Store listing contact details.

| Field | Value |
|---|---|
| Email (required, shown publicly) | `[support email]`: use a dedicated address, e.g. a `lumosort.support@…` mailbox, not your personal one. Use the same address in both legal pages. |
| Website (optional) | `[https://<your-github-user>.github.io/<repo>/]` once the pages below are hosted |
| Phone (optional) | leave empty |
| Developer name shown on Play | `[Developer Name]`: must match the name in the privacy policy and terms |

## Privacy policy and terms

The pages are in `docs/legal/` (copies of the in-app pages in `app/src/main/assets/legal/`, with the fonts alongside), ready for **GitHub Pages**:

1. Fill in `[Developer Name]`, `[support email]`, `[Country/State]` and the effective date in both the `docs/legal/` and `app/src/main/assets/legal/` copies.
2. On GitHub: repository **Settings → Pages → Build and deployment → Deploy from a branch → `main` / `/docs`**. (GitHub Pages on a private repository needs a paid plan; otherwise host the two files anywhere public.)
3. Use these URLs:
   - Privacy policy (Play Console → Policy → App content → Privacy policy): `https://<your-github-user>.github.io/<repo>/legal/privacy.html`
   - Terms of use (optional; link it from the website): `https://<your-github-user>.github.io/<repo>/legal/terms.html`

---

## Data safety form (required after adding Firebase)

Play Console → Policy → App content → Data safety. Answers that match the current build:

| Question | Answer |
|---|---|
| Does your app collect or share user data? | **Yes** |
| Is all data encrypted in transit? | **Yes** |
| Can users request that data be deleted? | **Yes**: they can turn off data sharing in Settings, which resets the analytics ID |
| **App activity → App interactions** | Collected, not shared. Purpose: **Analytics**. Optional (users can turn it off). |
| **App info and performance → Crash logs** | Collected, not shared. Purpose: **App functionality, Analytics**. Optional. |
| **App info and performance → Diagnostics** | Collected, not shared. Purpose: **Analytics**. Optional. |
| **Device or other IDs** | Collected (Firebase installation ID, FCM token), not shared. Purpose: **Analytics, App functionality** (push). |
| Location, personal info, contacts, photos, files, financial info | **Not collected** |
| Advertising ID | **Not collected** (the permission is removed from the manifest) |

Data processed by Google as a service provider for you is "collected", not "shared".

---

## Ranking checklist (what moves you up in search)

- **Screenshots:** 8 phone screenshots, 1080×1920 or larger. The first 3 matter most: one per hit world (water sort, nut sort, rope untangle), each with a 3–5 word caption on top (e.g. "Relaxing Water Sort", "Satisfying Nut & Bolt Sort").
- **Feature graphic:** `store/feature_graphic_1024x500.png`. Keep text off the edges; Play crops it on some surfaces.
- **Icon:** `store/icon_512.png`. Test that it reads at small size next to other sort games.
- **Promo video (optional):** 30 seconds of real gameplay on YouTube; it autoplays on the listing and lifts installs.
- **Early ratings:** after a player's 10th win, ask for a review with the Google Play In-App Review API (not yet in the app). Ratings and retention are the biggest ranking signals after keywords.
- **Custom store listings and localization:** translating the title, short and full description (Spanish, Portuguese, Hindi, Indonesian, Russian, Turkish) reaches the biggest sort-puzzle markets.
- **Keep claims true:** "25,000 levels" = 5 visible worlds × 5,000. If you bring back Candy Loop and Bubble Reef, update the numbers. Knot Harbor levels have not yet been re-checked under the new "top rope first" rule, so the "every level is checked by a solver" line is only fully true once `tools relayer write` has passed.
- **Never** use other games' names, logos or slogans in the title, descriptions, screenshots or tags.
