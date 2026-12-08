# DriveMate Underground — instalacja i test na Samsung Galaxy A56

Wersja testowa ma osobny identyfikator `com.example.drivemate.undergroundtest`. Nie nadpisuje zwykłej aplikacji `com.example.drivemate`, jej bazy Room ani ustawień.

## 1. Pobranie aktualnego kodu

Na komputerze deweloperskim (Windows), w PowerShell:
```powershell
cd C:\Projects\DriveMate
git status --short
git fetch origin
git switch feature/underground-garage-ui
git pull --ff-only origin feature/underground-garage-ui
```

Jeżeli branch nie istnieje lokalnie:
```powershell
git switch -c feature/underground-garage-ui --track origin/feature/underground-garage-ui
```

Jeżeli `git status --short` pokazuje lokalne zmiany, zachowaj je przed przełączeniem. Nie wykonuj resetu ani clean.

## 2. Build i testy

```powershell
.\gradlew.bat testDebugUnitTest
.\gradlew.bat assembleDebug
```

Oba polecenia muszą zakończyć się `BUILD SUCCESSFUL`. APK: `app\build\outputs\apk\debug\app-debug.apk`.

## 3. Przygotowanie Galaxy A56

1. Ustawienia → Telefon — informacje → Informacje o oprogramowaniu → naciśnij siedem razy Numer kompilacji.
2. Ustawienia → Opcje programistyczne → włącz Debugowanie USB.
3. Podłącz telefon przewodem USB i zaakceptuj komunikat autoryzacji debugowania (zaznacz „Zawsze zezwalaj”).

## 4. Instalacja APK

```powershell
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb devices
```

Urządzenie `SM-A566B` powinno mieć status `device`. Przy `unauthorized` odblokuj telefon i zaakceptuj autoryzację.

```powershell
& $adb install -r .\app\build\outputs\apk\debug\app-debug.apk
& $adb shell monkey -p com.example.drivemate.undergroundtest 1
```

Uruchomi się osobna ikona DriveMate — Underground. Oryginalna aplikacja pozostaje nietknięta.

## 5. Sprawdzenie polskiego i angielskiego

Aplikacja wybiera język na podstawie języka systemowego Androida; w tej wersji nie ma osobnego przełącznika.

**Polski:** ustaw język systemu na polski, uruchom ponownie aplikację i sprawdź Dashboard, Garaż, dodawanie auta, szczegóły, komunikaty i wybór zdjęcia. Moc powinna być opisana jako KM.

**English:** zmień język systemu na English, uruchom ponownie aplikację i sprawdź te same miejsca. Moc powinna być opisana jako HP.

Skróty FWD/RWD/AWD/4WD pozostają takie same w obu językach.

## 6. Scenariusz funkcjonalny garażu

1. Dodaj samochód z nazwą, przebiegiem, mocą, napędem, przebiegiem wymiany oleju, interwałem olejowym, interwałem przeglądu i datą ostatniego przeglądu.
2. Dodaj co najmniej trzy auta — każde powinno pojawić się na liście.
3. Otwórz pierwsze auto, wybierz zdjęcie z telefonu i zapisz.
4. Wróć do garażu i sprawdź, czy zdjęcie jest przypisane do właściwego auta.
5. Dodaj inne zdjęcie do drugiego auta. Zdjęcia nie mogą się zamieniać między pojazdami.
6. Otwórz szczegóły, usuń zdjęcie i zapisz. Karta powinna pokazać ikonę zastępczą.
7. Zmień moc, napęd i przebieg, zapisz, zamknij szczegóły i otwórz je ponownie — dane muszą pozostać zapisane.
8. Sprawdź aktualizację przebiegu wymiany oleju i daty przeglądu.
9. Przytrzymaj kartę auta, aby je usunąć; sprawdź, czy znika z listy.
10. Otwórz jazdę, historię tras, statystyki, asystenta AI, czat, clicker i ustawienia — nawigacja ma nadal działać.

## 7. Testy instrumentacyjne

Po podłączeniu i autoryzacji telefonu:
```powershell
.\gradlew.bat connectedDebugAndroidTest
```

Testy muszą zakończyć się sukcesem. Sprawdzają m.in. migrację bazy 3→6, zachowanie istniejącego samochodu i wartości domyślne nowych pól.

## 8. Powrót do zwykłej aplikacji

Otwórz oryginalną ikonę DriveMate — jej dane nie zostały zmienione. Aby usunąć wyłącznie wersję testową:
```powershell
& $adb uninstall com.example.drivemate.undergroundtest
```

Aby wrócić w repozytorium:
```powershell
git switch feature/upgrading-agent-ai
```

Nie używaj `git reset --hard`, `git clean`, force-push ani nie usuwaj branchy. Nie instaluj wersji testowej jako zamiennika zwykłej aplikacji.

## Ważne ograniczenie

Publikacja zmian w GitHub nie potwierdza, że APK się buduje ani że działa na urządzeniu. Build i testy trzeba wykonać na komputerze z Android SDK i podłączonym telefonem. Nie uznawaj testu za zaliczony, dopóki Gradle nie pokaże sukcesu i nie przejdziesz scenariuszy powyżej.