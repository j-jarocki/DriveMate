# Clicker game artwork contract

The game uses **four cars**, three body stages per car, and two complete artwork variants per stage (headlights off/on). That is **24 PNG files**.

## Where the files go

Copy all PNG files into:

`app/src/main/res/drawable-nodpi/`

Create this directory if it does not exist. Do not put these files in `drawable/`, `mipmap/`, `assets/`, or the project root.

Each PNG must be a **complete garage scene with the car already placed in it**. The car and garage are one flattened image; do not send separate car cut-outs, light overlays, or backgrounds.

## Exact filenames

| Car ID | Car in game | Required files |
|---|---|---|
| 01 | Beater / Opel Corsa | `ug_car_01_stage_1_lights_off.png`, `ug_car_01_stage_1_lights_on.png` (repeat for stages 2 and 3) |
| 02 | Street Compact / Golf GTI | `ug_car_02_stage_1_lights_off.png`, `ug_car_02_stage_1_lights_on.png` (repeat for stages 2 and 3) |
| 03 | Wangan Spec / Nissan 350Z | `ug_car_03_stage_1_lights_off.png`, `ug_car_03_stage_1_lights_on.png` (repeat for stages 2 and 3) |
| 04 | Lancer Evo | `ug_car_04_stage_1_lights_off.png`, `ug_car_04_stage_1_lights_on.png` (repeat for stages 2 and 3) |

For every car, the full set is:

- `ug_car_XX_stage_1_lights_off.png`
- `ug_car_XX_stage_1_lights_on.png`
- `ug_car_XX_stage_2_lights_off.png`
- `ug_car_XX_stage_2_lights_on.png`
- `ug_car_XX_stage_3_lights_off.png`
- `ug_car_XX_stage_3_lights_on.png`

Replace `XX` with `01`, `02`, `03`, or `04`.

## Image consistency

- Use the same canvas size and camera angle for all six images belonging to one car.
- Keep the car at the same position and scale between the lights-off and lights-on variants.
- Only the headlights/lights should change between the on/off pair.
- Stage 1 is stock, stage 2 has a visible body/visual upgrade, stage 3 is the most modified version.
- Recommended landscape canvas: 1600×900 or 1920×1080 PNG.
- Use opaque complete scenes, not transparent cut-outs.

## Runtime behaviour

The game selects the image from the active car, body stage, and engine state. Starting the engine selects `lights_on`; switching it off selects `lights_off`. There is no separate lights button. Bodykit upgrades move the displayed art from stage 1 to 2 to 3.

Until all 24 images are added, the game falls back to the existing car artwork. Missing files therefore do not block compilation, but the complete NFSU-style garage presentation requires the full set.
