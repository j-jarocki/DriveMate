# DriveMate Underground branch — test on Android phone

This is a visual/vehicle-data test build. It uses the application ID
`com.example.drivemate.undergroundtest`, so it installs next to the regular
DriveMate app and keeps a separate Room database and preferences.

## 1. Prepare the development PC

Open PowerShell in the local repository folder (for example
`C:\Projects\DriveMate`):

```powershell
git status --short
git fetch origin
git switch feature/underground-garage-ui
git pull --ff-only origin feature/underground-garage-ui
```

If Git says the working tree has local changes, do not reset or clean it.
Save/commit those changes or use a separate clone before switching branches.

## 2. Build and run tests

From the repository root:

```powershell
.\gradlew.bat testDebugUnitTest
.\gradlew.bat assembleDebug
```

If the phone is connected with USB debugging enabled:

```powershell
adb devices
.\gradlew.bat connectedDebugAndroidTest
```

The instrumentation test checks the Room migration path and that legacy cars
receive safe defaults for the new fields.

## 3. Install on the phone

```powershell
adb install -r .\app\build\outputs\apk\debug\app-debug.apk
adb shell monkey -p com.example.drivemate.undergroundtest 1
```

Look for the separate **DriveMate** test icon. The original
`com.example.drivemate` installation is not overwritten.

## 4. What to test

1. Open Garage and add a test vehicle.
2. Enter power in HP and choose FWD, RWD, AWD, or 4WD.
3. Confirm the Garage card shows power and drivetrain.
4. Open the vehicle, choose a photo from the phone, save, return to Garage.
5. Confirm the photo stays attached to that vehicle after leaving and reopening it.
6. Add a second vehicle with a different photo and different specifications.
7. Confirm each card shows its own photo and data.
8. Edit mileage, power, drivetrain and inspection information; save and reopen.
9. Confirm existing driving, trip history, statistics, AI and clicker entry points still open.
10. Check the main menu and Garage contrast/readability on the phone.

The first debug install starts with a separate, empty test database. It does not
copy or migrate the regular app's personal car records.

## 5. Return to the regular app / remove the test build

Simply open the original DriveMate icon. Its app data has not been changed.

To remove only the Underground test build:

```powershell
adb uninstall com.example.drivemate.undergroundtest
```

To return the local Git working copy to the previous development branch:

```powershell
git switch feature/upgrading-agent-ai
```

Do not use `git reset --hard`, `git clean`, force-push, or delete either branch.
The Underground work remains safely on `feature/underground-garage-ui`.

## Notes

- The selected car image is copied into the test app's private
  `files/car_photos` directory. The Room database stores its local path.
- New cars default to 0 HP and FWD when power/drivetrain are not set in legacy
  records. Existing car records are preserved by Room migration 5→6.
- Do not merge the draft pull request until the build and phone checks pass.
