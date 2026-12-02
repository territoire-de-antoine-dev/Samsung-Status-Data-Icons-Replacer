import hashlib,json,pathlib,re,subprocess,sys,tempfile,zipfile
import xml.etree.ElementTree as ET
root,decoder,out=map(pathlib.Path,sys.argv[1:])
# Display-only facts. Do not copy entire configuration files, apps or artwork.
key_pattern=re.compile(r"^(?:CarrierFeature|CscFeature)_SystemUI_.*(?:Icon|Indicator|Signal|Rssi|LTE|5G|Network|DataType|Traffic)",re.I)
def relevant(k): return bool(key_pattern.match(k))
def small(v): return isinstance(v,(str,int,float,bool)) and len(str(v))<=300
def facts_json(v,path=()):
    if isinstance(v,dict):
        for k,x in v.items():
            if relevant(k) and small(x): yield {"context":list(path),"key":k,"value":x}
            elif isinstance(x,(dict,list)): yield from facts_json(x,path+(k,))
            elif k.lower() in ("key","name","feature") and isinstance(x,str) and relevant(x):
                y=v.get("value",v.get("Value"))
                if small(y): yield {"context":list(path),"key":x,"value":y}
    elif isinstance(v,list):
        for i,x in enumerate(v): yield from facts_json(x,path+(str(i),))
def parse(p):
    data=p.read_bytes()
    if not data.lstrip().startswith((b"{",b"[",b"<",b"\xef\xbb\xbf")):
        with tempfile.TemporaryDirectory() as d:
            target=pathlib.Path(d)/"decoded"
            subprocess.run(["java","-jar",str(decoder.resolve()),"-i",str(p.resolve()),"-o",str(target)],check=True,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,timeout=60)
            data=target.read_bytes()
    text=data.decode("utf-8-sig")
    if text.lstrip().startswith("<"):
        return [{"key":e.tag,"value":e.text.strip(),"context":[]} for e in ET.fromstring(text).iter() if relevant(e.tag) and e.text and small(e.text.strip())]
    return list(facts_json(json.loads(text)))
files=[];facts=[];overlays=[];errors=[]
for p in sorted(root.rglob("*")):
    if p.is_symlink() or not p.is_file(): continue
    rel=p.relative_to(root).as_posix()
    if p.name.lower() in ("cscfeature.xml","customer_carrier_feature.json"):
        files.append(rel)
        try: facts.append({"path":rel,"settings":parse(p)})
        except Exception as e: errors.append({"path":rel,"error":type(e).__name__})
    elif p.suffix.lower()==".apk" and ("overlay" in rel.lower() or "systemui" in rel.lower()):
        try:
            with zipfile.ZipFile(p) as z:
                names=[n for n in z.namelist() if re.search(r"stat_sys_(?:data|signal)|mobiledata|mobile_signal|network_type",n,re.I)]
            overlays.append({"path":rel,"sha256":hashlib.sha256(p.read_bytes()).hexdigest(),"matching_entries":names})
        except Exception as e: errors.append({"path":rel,"error":type(e).__name__})
(out/"display-settings.json").write_text(json.dumps(facts,ensure_ascii=False,indent=2))
(out/"overlay-inventory.json").write_text(json.dumps(overlays,indent=2))
(out/"decode-errors.json").write_text(json.dumps(errors,indent=2))
(out/"config-paths.txt").write_text("\n".join(files)+"\n")
print("Config files:",len(files),"parsed:",len(facts),"display settings:",sum(len(x["settings"]) for x in facts),"overlay APKs:",len(overlays),"errors:",len(errors))
if not files: raise SystemExit("No CSC configuration files found")
if not any(x["settings"] for x in facts): raise SystemExit("No display settings decoded; inspect report")
