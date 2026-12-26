#!/usr/bin/env bash
# Packs the program from createDistributable as the AppImage in the first argument.
set -euo pipefail
rm -rf NameCraft.AppDir
mkdir -p NameCraft.AppDir/usr
cp -r "composeApp/build/compose/binaries/main/app/Name Craft/"* NameCraft.AppDir/usr/ 2>/dev/null ||
  cp -r composeApp/build/compose/binaries/main/app/name-craft/* NameCraft.AppDir/usr/
program=$(basename "$(find NameCraft.AppDir/usr/bin -maxdepth 1 -type f | head -1)")
cp composeApp/src/wasmJsMain/resources/icon-512.png NameCraft.AppDir/name-craft.png
cat > NameCraft.AppDir/AppRun <<END
#!/bin/sh
HERE="\$(dirname "\$(readlink -f "\$0")")"
exec "\$HERE/usr/bin/$program" "\$@"
END
chmod +x NameCraft.AppDir/AppRun
cat > NameCraft.AppDir/name-craft.desktop <<'END'
[Desktop Entry]
Type=Application
Name=Name Craft
Comment=Rename many files at once
Exec=AppRun
Icon=name-craft
Categories=Utility;FileTools;
Terminal=false
END
if [ ! -f appimagetool ]; then
  curl -fsSL -o appimagetool "https://github.com/AppImage/appimagetool/releases/download/1.9.1/appimagetool-x86_64.AppImage"
fi
echo "ed4ce84f0d9caff66f50bcca6ff6f35aae54ce8135408b3fa33abfc3cb384eb0  appimagetool" | sha256sum --check
chmod +x appimagetool
ARCH=x86_64 ./appimagetool --appimage-extract-and-run NameCraft.AppDir "$1"
