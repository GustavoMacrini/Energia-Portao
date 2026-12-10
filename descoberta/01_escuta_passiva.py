"""Fase 1 - descoberta NAO invasiva.

1. Escuta anuncios UDP nas portas que dispositivos da familia Tuya costumam usar.
2. Testa se a porta TCP 6668 abre em cada host da rede (conecta e fecha, nao envia nada).

Nao envia nenhum comando a dispositivo algum. Usa apenas a biblioteca padrao.
Uso: python 01_escuta_passiva.py <ip_deste_pc> [segundos]
"""
import concurrent.futures as cf
import ipaddress
import select
import socket
import sys
import time

UDP_PORTS = (6666, 6667, 7000)
TCP_PORT = 6668


def tcp_open(ip):
    for _ in range(2):  # dispositivos Wi-Fi em economia de energia podem perder o 1o SYN
        try:
            with socket.create_connection((ip, TCP_PORT), timeout=2):
                return "aberta"
        except ConnectionRefusedError:
            return "recusada"
        except OSError:
            pass
    return None


def main():
    local_ip = sys.argv[1]
    seconds = int(sys.argv[2]) if len(sys.argv) > 2 else 30
    net = ipaddress.ip_network(local_ip + "/24", strict=False)

    socks = {}
    for port in UDP_PORTS:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        s.bind(("0.0.0.0", port))
        socks[s] = port

    print(f"Escutando UDP {UDP_PORTS} por {seconds}s...")
    seen = {}
    end = time.time() + seconds
    while time.time() < end:
        for s in select.select(list(socks), [], [], 1)[0]:
            data, (ip, _) = s.recvfrom(4096)
            key = (ip, socks[s])
            if key not in seen:
                # So o cabecalho (nao secreto); o corpo pode conter o ID do dispositivo.
                print(f"  anuncio de {ip} na porta {socks[s]}: "
                      f"{len(data)} bytes, prefixo {data[:4].hex()}")
            seen[key] = seen.get(key, 0) + 1
    print("Resumo UDP:", seen or "nenhum anuncio recebido")

    print(f"Testando TCP {TCP_PORT} em {net}...")
    hosts = [str(h) for h in net.hosts() if str(h) != local_ip]
    with cf.ThreadPoolExecutor(64) as ex:
        for ip, r in zip(hosts, ex.map(tcp_open, hosts)):
            if r:
                print(f"  {ip}: {r}")


if __name__ == "__main__":
    main()
