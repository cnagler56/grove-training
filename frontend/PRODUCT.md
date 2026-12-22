# Product

<!-- impeccable:product-schema 1 -->

## Platform

web

## Users
- **Staff (primary):** about 15 people at one Grove Salons location (a Fantastic Sams franchise in Maple Grove): stylists, receptionists, leads, managers, a general manager and the owner. They use the site on phones between clients and at the front desk, and the owner and GM also use it on a desktop for schedules, payroll and numbers.
- **Customers (public home page):** local clients checking services, prices, hours, and booking or calling. Job seekers use `/apply`.

## Product Purpose
One home for running the salon: training videos, weekly schedule, time off and PTO, call ins, employee reviews, contests, team board, weekly and daily numbers pulled from Salon Ultimate, goals, loyalty (iVision), payroll notes and the ADP entry window. The public side is the salon's own website, which the owner edits herself.

## Positioning
Built around this one salon's real routines (Sat-Fri weeks, the paper schedule form, Salon Ultimate reports, ADP RUN), not a generic salon SaaS.

## Operating Context
Phones at the station and the front desk, a desktop in the back office, printed schedules on the wall. Data comes from Salon Ultimate and iVision; payroll is typed into ADP RUN in Edge.

## Capabilities and Constraints
- Next.js 16 + Tailwind 4 frontend (`frontend/`), Spring Boot backend. Shared classes `.card`, `.btn`, `.btn-ghost`, `.input` live in `@layer components` in `app/globals.css`.
- Use the site's own dialogs (`useDialogs()`), never browser confirm/alert.
- Schedule screen and print share `ScheduleSheet.tsx`; print is black on white.

## Brand Commitments
- Name: Grove Salons.
- Colors: steel blue (#4682b4 family) and medium gray. Confirmed again 2026-12-21.
- Solid headers, never gradients.
- No icons, emoji or arrow symbols anywhere in the UI; plain text labels ("Back to team", "Watch").
- Voice: plain, friendly, short words.

## Evidence on Hand
Real price list, hours and contact info are owner-edited site content. No photography of the salon or team in the repo; don't invent testimonials, reviews or claims.

## Product Principles
1. Staff pages are tools: fast to scan on a phone, nothing decorative in the way.
2. The owner can change public content herself; designs must survive her edits.
3. Plain words over symbols.

## Accessibility & Inclusion
Readable on phones in a bright salon; text on steel blue must stay legible.
