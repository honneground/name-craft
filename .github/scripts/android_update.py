"""The app fetches a newer one, the third argument, from this machine, and Android installs it."""
import base64, functools, hashlib, http.server, json, os, shutil, subprocess, sys, tempfile, threading, time
from android_screen import *


def openssl(*args):
    return subprocess.run(["openssl", *args], check=True, capture_output=True).stdout


site = tempfile.mkdtemp()
release = f"{site}/v0.99.0"
os.makedirs(release)
name = "NameCraft-0.99.0-android.apk"
shutil.copy(sys.argv[3], f"{release}/{name}")
sums = f"{release}/SHA256SUMS.txt"
open(sums, "w").write(f"{hashlib.sha256(open(sys.argv[3], 'rb').read()).hexdigest()}  {name}\n")
openssl("genpkey", "-algorithm", "RSA", "-pkeyopt", "rsa_keygen_bits:2048", "-out", f"{site}/key.pem")
public = base64.b64encode(openssl("pkey", "-in", f"{site}/key.pem", "-pubout", "-outform", "DER")).decode()
open(sums + ".sig", "wb").write(base64.b64encode(openssl("dgst", "-sha256", "-sign", f"{site}/key.pem", sums)))
open(f"{site}/latest.json", "w").write(json.dumps({"tag_name": "v0.99.0", "body": "- Newer", "html_url": ""}))
server = http.server.ThreadingHTTPServer(("0.0.0.0", 0), functools.partial(http.server.SimpleHTTPRequestHandler, directory=site))
threading.Thread(target=server.serve_forever, daemon=True).start()
# This is how an emulator calls the machine it runs on.
address = f"http://10.0.2.2:{server.server_port}"
open(f"{site}/source.json", "w").write(json.dumps({"latest": f"{address}/latest.json", "downloads": address, "publicKey": public}))
install()
# The first start makes the folder for the files of the app.
shell(START)
time.sleep(5)
adb("push", f"{site}/source.json", "/data/local/tmp/source.json")
shell(f"cat /data/local/tmp/source.json | run-as {APP} sh -c 'cat > files/update-source.json'")
shell(f"am force-stop {APP}")
shell(START)
time.sleep(3)
press("More")
press("Settings")
press("General")
tap(scroll_to("Check now"))
if find(lambda t: t == "Version 0.99.0 is available", 20) is None:
    fail("the newer version is not offered")
snap("update-offered")
press("Download and install")
if find(lambda t: t.startswith("Android needs your permission"), 60) is None:
    fail("the app does not ask for the permission to install")
snap("update-permission")
press("Allow")
source = find(lambda t: t.lower() == "allow from this source", 20)
if source is None:
    fail("the setting for the permission did not open")
process = shell(f"pidof {APP}", check=False).strip()
tap(source)
snap("update-allowed")
shell("input keyevent KEYCODE_BACK")
time.sleep(3)
print("The permission has ended the app:", process != shell(f"pidof {APP}", check=False).strip())


def installer(seconds):
    end = time.time() + seconds
    while time.time() < end:
        for node in nodes():
            if "packageinstaller" in node.get("package", "") and (node.get("text") or "").lower() in ("update", "install"):
                return node
        time.sleep(1)


button = installer(40)
if button is None:
    fail("the installer of Android does not come up by itself")
snap("update-installer")
tap(button)
for _ in range(60):
    if "versionName=0.99.0" in shell(f"dumpsys package {APP}", check=False):
        break
    time.sleep(1)
else:
    fail("the newer version is not installed")
time.sleep(2)
snap("updated")
shell(START)
for _ in range(20):
    if not shell(f"run-as {APP} ls cache/updates 2>/dev/null", check=False).strip():
        break
    time.sleep(1)
else:
    fail("the downloaded package is still there")
if not shell(f"pidof {APP}", check=False).strip():
    fail("the newer version does not run")
server.shutdown()
print("Updated itself to 0.99.0 and started")
print("PASSED")
