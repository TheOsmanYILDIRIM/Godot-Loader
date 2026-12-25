#!/usr/bin/env python3
"""Patch the pinned upstream editor Java wrapper; never build/modify native engine code."""
from pathlib import Path
import argparse, re, shutil, zipfile, hashlib, tempfile

parser=argparse.ArgumentParser()
parser.add_argument("engine", type=Path)
parser.add_argument("editor_archive", type=Path)
args=parser.parse_args()
here=Path(__file__).resolve().parent
java=args.engine/"platform/android/java"
editor=java/"editor"
manifest=editor/"src/main/AndroidManifest.xml"
s=manifest.read_text()
old=s
s,n=re.subn(r'<activity-alias\s+android:name="\.ProjectManager".*?</activity-alias>', '''<activity android:name=".PlayerActivity" android:exported="true" android:launchMode="singleTop" android:theme="@android:style/Theme.Material.NoActionBar">
            <intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter>
            <intent-filter><action android:name="android.intent.action.VIEW"/><category android:name="android.intent.category.DEFAULT"/><data android:scheme="content"/><data android:mimeType="application/zip"/></intent-filter>
            <intent-filter><action android:name="android.intent.action.SEND"/><category android:name="android.intent.category.DEFAULT"/><data android:mimeType="application/zip"/></intent-filter>
        </activity>''',s,flags=re.S)
assert n==1,"Unexpected upstream launcher manifest"
needle='android:name=".GodotEditor"'
assert s.count(needle)==1
s=s.replace(needle,needle+' android:process=":ProjectImport"')
s=re.sub(r'<uses-permission\s+android:name="android.permission.(?:MANAGE_EXTERNAL_STORAGE|WRITE_EXTERNAL_STORAGE|READ_EXTERNAL_STORAGE|REQUEST_INSTALL_PACKAGES)"[^>]*/>','',s)
manifest.write_text(s)
g=editor/"build.gradle"
s=g.read_text()
assert s.count('applicationId "app.blazium.editor.v4"')==1
s=s.replace('applicationId "app.blazium.editor.v4"','applicationId "app.blazium.player"').replace('editorAppName: "Blazium Editor 4.8"','editorAppName: "Blazium Player"')
g.write_text(s)
pkg=editor/"src/main/java/app/blazium/editor"
for name in ["PlayerActivity.java","ProjectArchive.java"]:
    shutil.copy2(here/name,pkg/name)

# Official editor release ZIP contains prebuilt APK(s); accept direct official APK too.
libdir=java/"lib/libs/tools/release/arm64-v8a"
libdir.mkdir(parents=True,exist_ok=True)
def digest(path):
    with path.open("rb") as f: return hashlib.file_digest(f,"sha256").hexdigest()
def extract(apk):
    with zipfile.ZipFile(apk) as z:
        name="lib/arm64-v8a/libgodot_android.so"
        if name not in z.namelist(): return False
        if "AndroidManifest.xml" not in z.namelist(): return False
        with z.open(name) as src,(libdir/"libgodot_android.so").open("wb") as dst: shutil.copyfileobj(src,dst)
        shared="lib/arm64-v8a/libc++_shared.so"
        if shared in z.namelist():
            with z.open(shared) as src,(libdir/"libc++_shared.so").open("wb") as dst: shutil.copyfileobj(src,dst)
        return True
if args.editor_archive.suffix==".apk":
    assert extract(args.editor_archive)
else:
    with zipfile.ZipFile(args.editor_archive) as z,tempfile.TemporaryDirectory() as temp:
        choices=sorted((x for x in z.namelist() if x.lower().endswith(".apk")),key=lambda x:("release" not in x.lower(), "editor" not in x.lower(),x))
        ok=False
        for name in choices:
            candidate=Path(temp)/"editor.apk"
            with z.open(name) as src,candidate.open("wb") as dst: shutil.copyfileobj(src,dst)
            if extract(candidate):
                print("Editor APK:",name);ok=True;break
        assert ok, "No ARM64 editor APK in upstream archive: "+str(choices)
assert (libdir/"libgodot_android.so").stat().st_size>10_000_000
print("ENGINE_SHA256",digest(libdir/"libgodot_android.so"))
print("PATCH_OK")
