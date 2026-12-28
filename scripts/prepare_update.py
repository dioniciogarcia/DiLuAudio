"""Prepare signed APKs and an atomic public update manifest from local Android builds."""
import argparse
import hashlib
import json
import re
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BASE = "https://raw.githubusercontent.com/dioniciogarcia/DiLuAudio/main/updates/"
CERT = "4cf1ec8353f3ebf9a392f439c4f145b7ad21c6e6b7373798dec679d441eff7a2"

def prepare(apk, device, sdk, version, code):
    apk = Path(apk)
    result = subprocess.check_output([str(sdk / "apksigner"), "verify", "--print-certs", str(apk)], text=True)
    fingerprints = re.findall(r"certificate SHA-256 digest:\s*([0-9a-fA-F]+)", result)
    if [x.lower() for x in fingerprints] != [CERT]:
        raise ValueError(f"{device}: certificate does not match existing DiLu Audio installations")
    badging = subprocess.check_output([str(sdk / "aapt"), "dump", "badging", str(apk)], text=True)
    expected = f"com.dilu.audio.{device}"
    match = re.search(r"package: name='([^']+)' versionCode='([^']+)' versionName='([^']+)'", badging)
    if not match or match.groups() != (expected, str(code), version):
        raise ValueError(f"{device}: package/version mismatch")
    data = apk.read_bytes()
    if len(data) > 100*1024*1024:
        raise ValueError("APK too large")
    device_label = "TV" if device == "tv" else "Phone"
    name = f"DiLu-Audio-{device_label}-v{version}.apk"
    relative = f"v{version}/{name}"
    dest = ROOT / "updates" / relative
    digest = hashlib.sha256(data).hexdigest()
    return dest, data, {"url":BASE+relative,"size":len(data),"sha256":digest}

def main():
    p=argparse.ArgumentParser()
    p.add_argument("--build-tools", required=True, type=Path)
    p.add_argument("--version", required=True)
    p.add_argument("--code", required=True, type=int)
    p.add_argument("--phone", type=Path, default=ROOT/"app/build/outputs/apk/phone/debug/app-phone-debug.apk")
    p.add_argument("--tv", type=Path, default=ROOT/"app/build/outputs/apk/tv/debug/app-tv-debug.apk")
    args=p.parse_args()
    if not re.fullmatch(r"\d+\.\d+\.\d+",args.version) or args.code<=0:
        p.error("Invalid version")
    manifest=ROOT/"updates/manifest.json"
    if manifest.exists() and args.code<=json.loads(manifest.read_text())["versionCode"]:
        p.error("Update versionCode must increase")
    phone=prepare(args.phone,"phone",args.build_tools,args.version,args.code)
    tv=prepare(args.tv,"tv",args.build_tools,args.version,args.code)
    for dest,data,_ in (phone,tv):
        if dest.exists() and dest.read_bytes()!=data:
            raise ValueError(f"Versioned APK cannot be replaced: {dest}")
    for dest,data,_ in (phone,tv):
        dest.parent.mkdir(parents=True,exist_ok=True)
        dest.write_bytes(data)
    obj={"versionCode":args.code,"versionName":args.version,"phone":phone[2],"tv":tv[2]}
    manifest.write_text(json.dumps(obj,indent=2)+"\n")
    print(json.dumps(obj,indent=2))
if __name__=="__main__":main()
