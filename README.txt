DriveMate – naprawa finalizacji przejazdu

Pliki do podmiany:
1. app/src/main/java/com/example/drivemate/DriveService.kt
2. app/src/main/java/com/example/drivemate/DriveActivity.kt
3. app/src/main/res/values/strings_drive.xml (nowy plik)
4. app/src/main/res/values-pl/strings_drive.xml (nowy plik)

Wdrożenie:
- Zachowaj kopię obecnego projektu.
- Skopiuj katalog app z archiwum do katalogu projektu, ze scalaniem katalogów i nadpisaniem tylko tych dwóch istniejących plików Kotlin.
- Dwa pliki strings_drive.xml są nowe.
- Nie podmieniaj build.gradle, bazy Room ani pozostałych plików.

Co zmienia ta poprawka:
- DriveActivity nie zapisuje już przebiegu i nie zeruje dystansu natychmiast po wysłaniu STOP.
- DriveService najpierw zatrzymuje odbiór GPS i czeka na zakończenie removeLocationUpdates.
- Dopiero potem odczytuje finalny dystans, aktualizuje przebieg wybranego auta w Room i zapisuje statystyki.
- Dystans samochodu, statystyki globalne i car_stats korzystają z jednego finalnego dystansu.
- Aktywność dostaje broadcast TRIP_FINISHED i dopiero wtedy odblokowuje przyciski.
- Powtórne polecenie STOP nie uruchamia drugiej finalizacji.
- Zwolnione są callback GPS i listener sensora.

Weryfikacja:
Uruchom w katalogu projektu:
  .\gradlew.bat testDebugUnitTest
  .\gradlew.bat assembleDebug

Nie wykonano tu kompilacji Androida ani testu na fizycznym telefonie: środowisko wykonawcze nie ma Android SDK. To jest kod przygotowany na podstawie przesłanych plików, ale kompilacja na Twojej konfiguracji pozostaje obowiązkowym testem.
