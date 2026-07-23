# Creating and Managing Apartments

Apartments are instance templates: every character sees and edits their own copy of the selected area. You need `qxl.admin.instance` for the instance commands and `qxl.admin.apartment` to create rental signs.

## Create an apartment

1. Finish building the physical apartment first. The template records exactly what is inside the selected area when it is created.
2. Stand at one corner and run `/qxl instance pos1`.
3. Stand at the opposite corner and run `/qxl instance pos2`. Both corner blocks are included.
4. Run `/qxl instance create <id>`. Use a short, unique ID without spaces, for example `erethon_flat_03`.
5. Run `/qxl instance rentable <id> true` and wait for the saved confirmation.

Use `/qxl instance list` to check that the template exists and is marked `[rentable]`. `/qxl instance enter <id>`, `/qxl instance info`, and `/qxl instance leave` are useful for testing.

## Create the rental sign

Place a sign with these lines:

```text
[apartment]
<template id>
<price, optional>
<duration in minutes, optional>
```

Price must be a non-negative whole number of Herone. Empty price or duration lines use `apartments.rentCost` and `apartments.rentDurationMinutes` from the server configuration.

Right-clicking the sign creates or renews the rental and enters the apartment. Walking near an apartment only reloads an already active rental; it never charges a player automatically.

## Manage and test

- Replace the sign to change its price or duration.
- Use `/qxl instance rentable <id> false` to stop new entry and automatic loading for that apartment.
- Test the sign, place and break a block, leave the apartment area, then return. The same block state should load again.
- Avoid changing the physical apartment after creating its template. Contact a developer if an occupied apartment template must be recaptured or tenant data reset.

## Troubleshooting

- **Template not found:** Check the ID with `/qxl instance list`; sign IDs are exact.
- **Template is not rentable:** Run `/qxl instance rentable <id> true` and wait for the saved message.
- **Part of the room is shared or missing:** Recreate the selection carefully; both selected corner blocks are included.
- **Player data not loaded:** Wait until character selection and login have completed, then try again.
- **Sign stays unchanged:** Check both apartment permissions and the price/duration formats.
