#!/usr/bin/env bash
# Installs the package built for this system, starts the program and checks that it keeps running.
# With an argument, starts that program instead of installing one.
set -euo pipefail
out="$PWD/start-check"; mkdir -p "$out"
binaries=composeApp/build/compose/binaries/main

if [ $# -gt 0 ]; then
  program=$1
else case "$RUNNER_OS" in
  Linux)
    sudo apt-get install -y "./$(ls $binaries/deb/*.deb)"
    program=$(dpkg -L name-craft | grep '/bin/' | head -1) ;;
  macOS)
    hdiutil attach -nobrowse -mountpoint /tmp/nc "$(ls $binaries/dmg/*.dmg)"
    cp -R "/tmp/nc/Name Craft.app" /tmp/
    hdiutil detach /tmp/nc
    shown=$(/usr/libexec/PlistBuddy -c "Print :CFBundleShortVersionString" "/tmp/Name Craft.app/Contents/Info.plist")
    echo "Version $shown"
    test "$shown" = "$(sed -n 's/^appVersion=//p' gradle.properties)"
    program="/tmp/Name Craft.app/Contents/MacOS/Name Craft" ;;
  Windows)
    msi=$(cygpath -w "$(ls $PWD/$binaries/msi/*.msi)")
    MSYS_NO_PATHCONV=1 msiexec.exe /i "$msi" /qn /norestart /l*v "$(cygpath -w "$out/install.log")"
    program="/c/Program Files/Name Craft/Name Craft.exe" ;;
esac; fi
echo "Starting $program"
test -x "$program"

if [ "$RUNNER_OS" = Linux ]; then
  Xvfb :99 -screen 0 1400x900x24 & export DISPLAY=:99
  sleep 2
fi
"$program" > "$out/output.txt" 2>&1 &
pid=$!
sleep 20
case "$RUNNER_OS" in
  Linux) import -window root "$out/screen.png" ;;
  macOS) screencapture -x "$out/screen.png" || true ;;
  Windows)
    powershell -NoProfile -Command "Add-Type -AssemblyName System.Windows.Forms,System.Drawing; \$b=[System.Windows.Forms.Screen]::PrimaryScreen.Bounds; \$i=New-Object System.Drawing.Bitmap \$b.Width,\$b.Height; [System.Drawing.Graphics]::FromImage(\$i).CopyFromScreen(0,0,0,0,\$i.Size); \$i.Save('$(cygpath -w "$out/screen.png")')" || true
    powershell -NoProfile -Command "if (-not (Get-Process | Where-Object MainWindowTitle -eq 'Name Craft')) { throw 'No window' }" ;;
esac
cat "$out/output.txt"
kill -0 "$pid"
# Without a graphics card, as on this Linux machine, drawing falls back to software. That is fine.
if grep -vE "SKIKO|RenderException" "$out/output.txt" | grep -qE "Exception|Error"; then echo "The program reported an error"; exit 1; fi
kill "$pid"
# The next check on this machine must not find the window of this one.
if [ "$RUNNER_OS" = Windows ]; then MSYS_NO_PATHCONV=1 taskkill.exe /F /IM "Name Craft.exe" || true; fi
echo "Started and kept running"
