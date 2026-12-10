# Underground Clicker — test plan

## 1. Build on the HP development PC

Open PowerShell. These commands do not reset Git, delete files, or discard local changes.

```powershell
$ErrorActionPreference = "Stop"
Set-Location "C:\Projects\DriveMate-APK"

git status --short --branch
git fetch origin
git switch feature/clicker-gameplay-fixes
git pull --ff-only origin feature/clicker-gameplay-fixes

.gradlew.bat :app:testDebugUnitTest
if ($LASTEXITCODE -ne 0) { throw "Android unit tests failed" }

.gradlew.bat :app:assembleDebug
if ($LASTEXITCODE -ne 0) { throw "Debug APK build failed" }

$Apk = (Resolve-Path ".\app\build\outputs\apk\debug\app-debug.apk").Path
Get-Item $Apk | Select-Object FullName, Length, LastWriteTime
Get-FileHash $Apk -Algorithm SHA256
```

Do not install an APK unless both Gradle commands finish successfully.

## 2. Connect and install on Samsung Galaxy A56

Enable Developer options and USB debugging on the phone, connect USB, then run:

```powershell
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb devices
```

Confirm the device is listed with status `device` (not `unauthorized` or `offline`). Then:

```powershell
& $adb install -r $Apk
if ($LASTEXITCODE -ne 0) { throw "APK installation failed" }
```

The `-r` option reinstalls the app while preserving app data when the signing key and package identity match. If Android reports a signature conflict, stop and inspect before uninstalling; uninstalling or clearing storage can erase local game progress.

## 3. Open Underground

Launch DriveMate → open **Clicker**. The screen scrolls vertically. On a fresh install the first car is unlocked, with 250 cash and 0 reputation.

## 4. Manual gameplay tests

| # | Action | Expected result |
|---:|---|---|
| 1 | Tap the large throttle button once | Cash increases immediately; RPM rises |
| 2 | Tap throttle rapidly several times | RPM rises further; each tap earns cash |
| 3 | Stop tapping for 3–5 seconds | RPM decays toward idle |
| 4 | Leave engine running for 10 seconds without tapping | Passive income continues |
| 5 | Tap KILL ENGINE | RPM becomes zero; throttle becomes disabled |
| 6 | Tap START ENGINE after the engine is cool | Idle RPM returns and throttle works |
| 7 | Tap ACTIVATE NOS before buying NOS | A clear “NOS not owned” message appears; button stays clickable |
| 8 | Attempt an unaffordable upgrade | “Not enough money”; balance and level remain unchanged |
| 9 | Buy cooling, then rev repeatedly | Heat generation is reduced and cooldown is faster |
| 10 | Rev until overheating | Engine shuts off; after cooling, restart is possible |
| 11 | Earn enough cash and reputation, then buy the next car | Car becomes owned but the currently active car stays selected |
| 12 | Tap SWITCH ACTIVE CAR | The next owned car becomes active |
| 13 | Upgrade a car, leave Clicker and reopen it | Cash, owned cars and per-car upgrades persist |
| 14 | Keep playing until a police event | Full-screen police event appears |
| 15 | During warning, kill the engine | Event registers engine-off; avoid the bust penalty |
| 16 | During patrol, attempt tuning or car switching | Actions remain blocked until patrol leaves |

A manual phone run is still required: unit tests and APK compilation do not prove touch behavior, layout fit, or timing on the physical Galaxy A56.

## 5. Capture logs if something fails

With the app open:

```powershell
& $adb logcat -c
# Reproduce the issue on the phone.
& $adb logcat -d -s AndroidRuntime:E ClickerActivity:V
```

For more context:

```powershell
& $adb logcat -d | Select-String -Pattern "FATAL EXCEPTION|AndroidRuntime|ClickerActivity" -Context 3,18
```

Send the failing test number and the resulting log.

## 6. Preserve progress

The clicker stores progress locally in SharedPreferences (`clicker_v2`). Do not clear DriveMate storage or uninstall the app during testing unless you intentionally want to reset the game.
