# Grafiki Underground

Każdy PNG jest jednym kompletnym kadrem: samochód + całe tło garażu + oświetlenie. Nie wycinaj auta i nie twórz osobnego tła. Aplikacja wyświetla cały obraz w ImageView (fitCenter), bez składania warstw.

Folder docelowy: app/src/main/res/drawable-nodpi/

Dla pierwszego samochodu dodaj:
- ug_car_01_stage_1_lights_off.png
- ug_car_01_stage_1_lights_on.png
- ug_car_01_stage_2_lights_off.png
- ug_car_01_stage_2_lights_on.png
- ug_car_01_stage_3_lights_off.png
- ug_car_01_stage_3_lights_on.png

Kolejne samochody używają ID 02 i 03. Etap 1 to seria, etap 2 i 3 to kolejne bodykity. Przełącznik świateł wybiera wariant ON/OFF, a ustawienie zapisuje się lokalnie.

Zalecenia: PNG 16:9 (np. 1920x1080), identyczny kąt kamery i kadr dla wszystkich sześciu obrazów danego auta. Warianty ON/OFF różnią się oświetleniem. Nie dodawaj tekstów, przycisków ani ramek UI.

Jeśli grafiki jeszcze nie ma, aplikacja pokazuje placeholder, a nie starą grafikę zastępczą. Stare grafiki samochodów i stare tło garażu są usuwane z zasobów gry.
