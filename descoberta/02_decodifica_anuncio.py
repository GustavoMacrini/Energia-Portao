"""Fase 1 - decodifica o anuncio UDP 6667 (somente leitura, nao contata o dispositivo).

O anuncio usa uma chave publica e fixa, igual para todos os aparelhos. NAO e a Local Key.
Identificadores saem mascarados. Requer: tinytuya.
Uso: python 02_decodifica_anuncio.py
"""
import json
import socket

import tinytuya

SENSITIVE = {"gwId", "devId", "id", "uuid", "mac"}


def mask(v):
    v = str(v)
    return f"{v[:3]}...{v[-2:]} ({len(v)} caracteres)"


s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
s.bind(("0.0.0.0", 6667))
s.settimeout(30)

found = {}
try:
    for _ in range(6):
        data, (ip, _port) = s.recvfrom(4096)
        if ip in found:
            continue
        try:
            text = tinytuya.decrypt_udp(data)
            info = json.loads(text)
        except Exception as e:  # nao imprime o conteudo bruto: pode conter o ID
            print(ip, "nao decodificado:", type(e).__name__)
            continue
        found[ip] = {k: mask(v) if k in SENSITIVE else v for k, v in info.items()}
except socket.timeout:
    pass

print(json.dumps(found, indent=2, ensure_ascii=False))
