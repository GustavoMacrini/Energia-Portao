"""Fase 1 - prova de conceito do controle LOCAL.

  python 03_prova_de_conceito.py                 so le o estado e mostra os DPs
  python 03_prova_de_conceito.py --monitorar     le a cada 1 s por 2 min (teste do botao fisico)
  python 03_prova_de_conceito.py --ligar --dp N  envia LIGAR no DP N (depois de identificado)

A Local Key e lida de %LOCALAPPDATA%\\KateluoControl\\devices.json (gerado pelo assistente do
TinyTuya), fora do projeto e do OneDrive. Ela nunca e impressa. Este script nao sabe DESLIGAR.
"""
import argparse
import json
import os
import pathlib
import socket
import sys
import time

import tinytuya

KEYS = pathlib.Path(os.environ["LOCALAPPDATA"]) / "KateluoControl" / "devices.json"


def load_keys():
    if not KEYS.exists():
        sys.exit(f"Arquivo nao encontrado: {KEYS}\nRode antes o assistente do TinyTuya nessa pasta.")
    devices = json.loads(KEYS.read_text(encoding="utf-8"))
    return {d["id"]: d for d in devices if d.get("key")}


def find_plug(keys, timeout=30):
    """Acha IP e versao pelo anuncio do proprio aparelho; aceita so IDs da conta do usuario."""
    with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:
        s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        s.bind(("0.0.0.0", 6667))
        s.settimeout(1)
        end = time.time() + timeout
        while time.time() < end:
            try:
                data, (ip, _) = s.recvfrom(4096)
                info = json.loads(tinytuya.decrypt_udp(data))
            except (socket.timeout, ValueError):
                continue
            if info.get("gwId") in keys:
                return keys[info["gwId"]], ip, float(info["version"])
    sys.exit("Nenhum aparelho da sua conta foi visto na rede em 30 s.")


def read_dps(plug):
    r = plug.status() or {}
    if "dps" not in r:
        print("Falha na leitura:", r.get("Err"), r.get("Error", "sem resposta"))
        return None
    return r["dps"]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--monitorar", action="store_true")
    ap.add_argument("--ligar", action="store_true")
    ap.add_argument("--dp")
    ap.add_argument("--ip", help="IP da tomada, quando ela esta em outra sub-rede")
    a = ap.parse_args()
    if a.ligar and not a.dp:
        ap.error("--ligar exige --dp (identifique-o primeiro com a leitura)")

    keys = load_keys()
    if a.ip:  # outra sub-rede: o anuncio UDP nao atravessa o roteador
        if len(keys) != 1:
            sys.exit("--ip exige exatamente um aparelho no devices.json.")
        dev, ip, version = next(iter(keys.values())), a.ip, 3.5  # 3.5 medido nesta tomada
    else:
        dev, ip, version = find_plug(keys)
    print(f"Aparelho: {dev.get('name')} | IP {ip} | protocolo {version}")
    plug = tinytuya.OutletDevice(dev["id"], ip, dev["key"], version=version)
    plug.set_socketTimeout(5)
    plug.set_socketRetryLimit(1)
    plug.set_socketPersistent(True)

    dps = read_dps(plug)
    if dps is None:
        sys.exit(1)
    names = {k: v.get("code") for k, v in (dev.get("mapping") or {}).items()}
    for k, v in dps.items():
        print(f"  DP {k} ({names.get(k, 'sem nome')}): {v!r}")

    if a.ligar:
        if not isinstance(dps.get(a.dp), bool):
            sys.exit(f"DP {a.dp} nao e liga/desliga neste aparelho. Nada foi enviado.")
        if dps[a.dp]:
            print("Ja esta LIGADA. Nada foi enviado.")
            return
        # ENVIO UNICO: a biblioteca reenvia apos timeout, e num portao isso seria outro pulso.
        # Limite 0 + conexao ja aberta + nowait = no maximo um envio, sem reconexao.
        plug.set_socketRetryLimit(0)
        plug.set_value(a.dp, True, nowait=True)
        plug.set_socketRetryLimit(1)
        time.sleep(0.5)
        after = read_dps(plug)  # a confirmacao vem de uma nova leitura, nao do envio
        ok = after is not None and after.get(a.dp) is True
        print("CONFIRMADO: ligada." if ok else "NAO CONFIRMADO: estado desconhecido.")

    if a.monitorar:
        print("Monitorando por 2 min. Aperte o botao fisico agora (Ctrl+C encerra).")
        end = time.time() + 120
        while time.time() < end:
            time.sleep(1)
            new = read_dps(plug)
            if new is None:
                continue
            for k, v in new.items():
                if dps.get(k) != v:
                    print(f"  {time.strftime('%H:%M:%S')} DP {k}: {dps.get(k)!r} -> {v!r}")
            dps = {**dps, **new}


if __name__ == "__main__":
    main()
