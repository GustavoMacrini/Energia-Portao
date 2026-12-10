"""Fase 1 - procura a tomada em outra sub-rede da casa (onde o anuncio UDP nao chega).

Testa a porta TCP 6668 e, onde abrir, tenta SOMENTE LER o estado com cada versao do
protocolo. So o aparelho dono da Local Key responde corretamente. Nao envia comandos.
Uso: python 04_busca_em_outra_rede.py 192.168.1.0/24
"""
import concurrent.futures as cf
import importlib
import ipaddress
import sys

import tinytuya

tcp_open = importlib.import_module("01_escuta_passiva").tcp_open
load_keys = importlib.import_module("03_prova_de_conceito").load_keys

net = ipaddress.ip_network(sys.argv[1])
if not net.is_private or net.prefixlen < 24:
    sys.exit("Use uma rede privada /24 ou menor.")

hosts = [str(h) for h in net.hosts()]
with cf.ThreadPoolExecutor(64) as ex:
    results = {ip: r for ip, r in zip(hosts, ex.map(tcp_open, hosts)) if r}
print("Respostas na porta 6668:", results or "nenhuma")

for ip in (ip for ip, r in results.items() if r == "aberta"):
    for dev in load_keys().values():
        for version in (3.3, 3.4, 3.5, 3.1):
            d = tinytuya.OutletDevice(dev["id"], ip, dev["key"], version=version)
            d.set_socketTimeout(4)
            d.set_socketRetryLimit(1)
            r = d.status() or {}
            d.close()
            if "dps" in r:
                print(f"LEITURA OK: {dev['name']} em {ip}, protocolo {version}")
                for k, v in r["dps"].items():
                    code = (dev.get("mapping") or {}).get(k, {}).get("code")
                    print(f"  DP {k} ({code}): {v!r}")
                break
            print(f"  {ip} v{version}: {r.get('Err')} {r.get('Error', 'sem resposta')}")
