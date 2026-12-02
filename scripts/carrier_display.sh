#!/usr/bin/env bash
# Targeted read-only carrier display audit.
set -euo pipefail
mkdir -p work report
chmod +x tools/android-tools/* tools/erofs-utils/* 2>/dev/null || true
# Keep temporary download URLs out of verbose logs.
echo "::add-mask::$FIRMWARE_URL"
wget -q --content-disposition -P work -- "$FIRMWARE_URL" || { echo "Firmware download failed. Obtain a fresh link or retry after rate limiting."; exit 1; }
python3 - <<'PY'
import pathlib,zipfile,shutil,tarfile
w=pathlib.Path("work")
p=next(iter(w.glob("*.zip")),None)
if p is None: raise SystemExit("No firmware ZIP")
with zipfile.ZipFile(p) as z:
    names=[n for n in z.namelist() if pathlib.PurePosixPath(n).name.startswith("CSC_") and n.endswith((".tar",".tar.md5"))]
    if not names: raise SystemExit("CSC member missing")
    print("CSC member:",names[0])
    pathlib.Path("report/firmware.txt").write_text(p.name+"\n"+names[0]+"\n")
    with z.open(names[0]) as src, open(w/"csc.tar","wb") as dst: shutil.copyfileobj(src,dst)
p.unlink()
with tarfile.open(w/"csc.tar","r:*") as t:
    for m in t:
        n=pathlib.PurePosixPath(m.name).name
        if n in ("optics.img.lz4","prism.img.lz4","optics.img","prism.img","omc.img.lz4","omc.img","cache.img.lz4","cache.img"):
            if not m.isfile(): continue
            print("Extracting",n)
            with t.extractfile(m) as src,open(w/n,"wb") as dst: shutil.copyfileobj(src,dst)
(w/"csc.tar").unlink()
PY
found=0
for part in optics prism omc cache; do
  img="work/$part.img"
  if [[ -f "$img.lz4" ]]; then lz4 -d "$img.lz4" "$img"; rm "$img.lz4"; fi
  [[ -f "$img" ]] || continue
  found=1
  if file "$img" | grep -qi sparse; then simg2img "$img" "$img.raw"; rm "$img"; img="$img.raw"; fi
  mkdir -p "work/extracted/$part"
  if tools/erofs-utils/extract.erofs -i "$img" -x -o "work/extracted/$part/" >/dev/null 2>&1; then
    echo "$part: EROFS extracted"
  else
    echo "$part: trying ext4"
    debugfs -R "rdump / work/extracted/$part" "$img" >"report/$part-debugfs.txt" 2>&1 || true
  fi
  rm "$img"
done
[[ "$found" == 1 ]] || { echo "No supported CSC image found"; exit 1; }
curl --fail --silent --show-error --location 'https://github.com/fei-ke/OmcTextDecoder/releases/download/v0.4/omc-decoder.jar' -o work/decoder.jar
python3 scripts/carrier_display_report.py work/extracted work/decoder.jar report
