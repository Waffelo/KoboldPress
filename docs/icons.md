# Icons

UI icons are **Material Symbols** by Google, licensed under the
[Apache License 2.0](https://github.com/google/material-design-icons/blob/master/LICENSE)
(credited in `NOTICE`). Style: **Rounded, weight 400, fill 0, grade 0, 24 px**.

Source SVGs come from the google/material-design-icons repository:

```
https://raw.githubusercontent.com/google/material-design-icons/master/symbols/web/<name>/materialsymbolsrounded/<name>_24px.svg
```

Each SVG (viewBox `0 -960 960 960`, one path) is converted by hand-rolled script into
`app/src/main/res/drawable/ic_<name>.xml`: a 24 dp vector with a 960×960 viewport, the path
wrapped in a group translated by +960 on Y, filled white (Compose tints icons). Direction-sensitive
icons (`arrow_back`, `history`, `label`) set `android:autoMirrored`. No icon library dependency
is added. To add an icon, fetch its SVG from the URL above and convert it the same way, then list
it here.

| Drawable | Material Symbol | Used for |
|---|---|---|
| `ic_photo` | photo | Print mode |
| `ic_dashboard` | dashboard | Collage mode |
| `ic_sticker` | sticker | Round sticker mode |
| `ic_label` | label | Label maker mode |
| `ic_burst_mode` | burst_mode | Batch print |
| `ic_history` | history | History |
| `ic_print` | print | Printer screen |
| `ic_add` | add | Printer chip: add printer |
| `ic_bluetooth_disabled` | bluetooth_disabled | Printer chip: disconnected |
| `ic_bluetooth_searching` | bluetooth_searching | Printer chip: connecting (fallback) |
| `ic_battery_full` | battery_full | Printer chip: battery ≥ 90 % |
| `ic_battery_5_bar` | battery_5_bar | Printer chip: battery ≥ 60 % |
| `ic_battery_3_bar` | battery_3_bar | Printer chip: battery ≥ 35 % |
| `ic_battery_1_bar` | battery_1_bar | Printer chip: battery ≥ 15 % |
| `ic_battery_alert` | battery_alert | Printer chip: battery < 15 % |
| `ic_battery_charging_full` | battery_charging_full | Printer chip: charging |
| `ic_error` | error | Printer chip: error |
| `ic_arrow_back` | arrow_back | Back navigation |
| `ic_undo` | undo | Editor: undo |
| `ic_redo` | redo | Editor: redo |
| `ic_layers` | layers | Editor: layers sheet |
| `ic_grid_on` | grid_on | Editor: snapping |

## App icon

The launcher icon is `app/src/main/res/drawable-nodpi/kp_icon_art.png` (the colored mascot, on the yellow
`ic_launcher_background`). The themed (monochrome) icon is the vector `drawable/kp_photo.xml`; Android
supplies its colors. Both are wired together in `mipmap-anydpi/ic_launcher.xml`.
