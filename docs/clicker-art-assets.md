# Clicker game artwork contract

The game uses **four cars**, three body stages per car, and two complete artwork variants per stage (headlights off/on). That is **24 image files**. Car 01 already has six JPEGs in the user's local commit `c130d8963d1ddb9ff9605ddfbd547a1436e287e4`; they must be copied into this branch from the local repository before the first phone test.

## Where the files go

Copy all PNG files into:

`app/src/main/res/drawable-nodpi/`

Create this directory if it does not exist. Do not put these files in `drawable/`, `mipmap/`, `assets/`, or the project root.

Each PNG must be a **complete garage scene with the car already placed in it**. The car and garage are one flattened image; do not send separate car cut-outs, light overlays, or backgrounds.

## Exact filenames

- `ug_car_01_stage_1_lights_off.jpeg` — Beater / Opel Corsa, stage 1, lights off.
- `ug_car_01_stage_1_lights_on.jpeg` — Beater / Opel Corsa, stage 1, lights on.
- `ug_car_01_stage_2_lights_off.jpeg` — Beater / Opel Corsa, stage 2, lights off.
- `ug_car_01_stage_2_lights_on.jpeg` — Beater / Opel Corsa, stage 2, lights on.
- `ug_car_01_stage_3_lights_off.jpeg` — Beater / Opel Corsa, stage 3, lights off.
- `ug_car_01_stage_3_lights_on.jpeg` — Beater / Opel Corsa, stage 3, lights on.
- `ug_car_02_stage_1_lights_off.png` — Street Compact / Golf GTI, stage 1, lights off.
- `ug_car_02_stage_1_lights_on.png` — Street Compact / Golf GTI, stage 1, lights on.
- `ug_car_02_stage_2_lights_off.png` — Street Compact / Golf GTI, stage 2, lights off.
- `ug_car_02_stage_2_lights_on.png` — Street Compact / Golf GTI, stage 2, lights on.
- `ug_car_02_stage_3_lights_off.png` — Street Compact / Golf GTI, stage 3, lights off.
- `ug_car_02_stage_3_lights_on.png` — Street Compact / Golf GTI, stage 3, lights on.
- `ug_car_03_stage_1_lights_off.png` — Wangan Spec / Nissan 350Z, stage 1, lights off.
- `ug_car_03_stage_1_lights_on.png` — Wangan Spec / Nissan 350Z, stage 1, lights on.
- `ug_car_03_stage_2_lights_off.png` — Wangan Spec / Nissan 350Z, stage 2, lights off.
- `ug_car_03_stage_2_lights_on.png` — Wangan Spec / Nissan 350Z, stage 2, lights on.
- `ug_car_03_stage_3_lights_off.png` — Wangan Spec / Nissan 350Z, stage 3, lights off.
- `ug_car_03_stage_3_lights_on.png` — Wangan Spec / Nissan 350Z, stage 3, lights on.
- `ug_car_04_stage_1_lights_off.png` — Lancer Evo, stage 1, lights off.
- `ug_car_04_stage_1_lights_on.png` — Lancer Evo, stage 1, lights on.
- `ug_car_04_stage_2_lights_off.png` — Lancer Evo, stage 2, lights off.
- `ug_car_04_stage_2_lights_on.png` — Lancer Evo, stage 2, lights on.
- `ug_car_04_stage_3_lights_off.png` — Lancer Evo, stage 3, lights off.
- `ug_car_04_stage_3_lights_on.png` — Lancer Evo, stage 3, lights on.

## Image consistency

- Use the same canvas size and camera angle for all six images belonging to one car.
- Keep the car at the same position and scale between the lights-off and lights-on variants.
- Only the headlights/lights should change between the on/off pair.
- Stage 1 is stock, stage 2 has a visible body/visual upgrade, stage 3 is the most modified version.
- Recommended landscape canvas: 1600×900 or 1920×1080. PNG and JPEG are supported; keep a consistent format and canvas size for each car.
- Use opaque complete scenes, not transparent cut-outs.

## Runtime behaviour

The game selects the image from the active car, body stage, and engine state. Starting the engine selects `lights_on`; switching it off selects `lights_off`. There is no separate lights button. Bodykit upgrades move the displayed art from stage 1 to 2 to 3.

The game does not substitute legacy car pictures when a requested UG image is missing. It displays the exact missing resource name on a plain dark panel, so an old illustration can never be mistaken for the requested stage artwork. Add all 24 files to enable the complete stage and headlight switching.
