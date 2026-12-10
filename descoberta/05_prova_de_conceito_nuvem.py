"""Prova de conceito do acesso pela nuvem oficial da Tuya.

  python 05_prova_de_conceito_nuvem.py           so le o estado
  python 05_prova_de_conceito_nuvem.py --ligar   envia UM LIGAR (switch_1) e acompanha

Le credenciais e ID de %LOCALAPPDATA%\\KateluoControl. Nada secreto e impresso.
Este script nao sabe DESLIGAR.
"""
import json
import os
import pathlib
import sys
import time

import tinytuya

D = pathlib.Path(os.environ["LOCALAPPDATA"]) / "KateluoControl"
cfg = json.loads((D / "tinytuya.json").read_text(encoding="utf-8"))
dev = json.loads((D / "devices.json").read_text(encoding="utf-8"))[0]

cloud = tinytuya.Cloud(apiRegion=cfg["apiRegion"], apiKey=cfg["apiKey"],
                       apiSecret=cfg["apiSecret"], apiDeviceID=dev["id"])
if cloud.error:
    sys.exit(f"Falha de acesso: {cloud.error.get('Err')} {cloud.error.get('Error')}")
print("Regiao:", cfg["apiRegion"], "| token obtido")


def show(r):
    return {k: r.get(k) for k in ("success", "code", "msg") if k in r}


def switch():
    r = cloud.getstatus(dev["id"]) or {}
    if not r.get("success"):
        print("Falha na leitura:", show(r))
        return None
    st = {i["code"]: i["value"] for i in r["result"]}
    return st


st = switch()
if st is None:
    sys.exit(1)
print("Estado:", {k: st.get(k) for k in ("switch_1", "countdown_1", "switch_inching")})

if "--ligar" in sys.argv:
    if st.get("switch_1") is not False:
        sys.exit("Nao esta confirmada como desligada. Nada foi enviado.")
    t0 = time.time()
    r = cloud.sendcommand(dev["id"], {"commands": [{"code": "switch_1", "value": True}]}) or {}
    print(f"Envio: {show(r)} result={r.get('result')} em {time.time() - t0:.1f}s")
    if not r.get("success"):
        sys.exit(1)
    last = None
    while time.time() - t0 < 20:
        s = switch()
        if s and s.get("switch_1") != last:
            last = s.get("switch_1")
            print(f"  +{time.time() - t0:.1f}s switch_1 = {last}")
        time.sleep(1)
