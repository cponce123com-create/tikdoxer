#!/usr/bin/env python3
"""Imita a TikTok con una cuenta y un live inventados, para probar la app en el emulador.

La prueba pide lo que debe pasar con /orden?q=...: vivo, abre, marca|a|b, cierra, chat|quien|sigue|texto, regalo|quien|veces|nombre|monedas, sigue|quien, corta, fin.
"""
import base64, hashlib, json, queue, struct, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

PUERTO, SALA, YO = 8799, "7300000000000000001", 111


def var(n):
    s = b""
    while n > 127:
        s += bytes([n & 127 | 128]); n >>= 7
    return s + bytes([n])


def c(campo, v):
    if isinstance(v, int):
        return var(campo << 3) + var(v)
    if isinstance(v, str):
        v = v.encode()
    return var(campo << 3 | 2) + var(len(v)) + v


GENTE = {k: c(1, i + 10) + c(3, n) + c(38, k) for i, (k, n) in enumerate([("ana.demo", "Ana 💗"), ("beto.demo", "Beto"), ("caro.demo", "Caro con un nombre larguísimo de verdad"), ("dina.demo", "Dina")])}
def ident(si): return c(1, 1) + (c(4, 1) if si else b"")
def chat(q, si, t): return "WebcastChatMessage", c(2, GENTE[q]) + c(3, t) + c(18, ident(si))
def regalo(q, n, nombre, m): return "WebcastGiftMessage", c(2, 5655) + c(5, n) + c(7, GENTE[q]) + c(9, 1) + c(15, c(5, 5655) + c(11, 1) + c(12, m) + c(16, nombre)) + c(32, ident(True))
def sigue(q): return "WebcastSocialMessage", c(1, c(8, c(1, "pm_main_follow_message"))) + c(2, GENTE[q])
def publico(n): return "WebcastRoomUserSeqMessage", c(3, n) + c(7, n * 9)
def comun(): return c(1, c(4, int(time.time() * 1000))) + c(2, E.batalla)
def marco(estado): return c(1, E.batalla) + c(2, E.inicio * 1000) + c(3, 300) + c(5, estado) + c(10, (E.inicio + 300) * 1000)
def lado(quien, n, nombre): return c(3, c(1, quien) + c(2, c(1, c(1, 12) + c(2, n) + c(3, nombre)) + c(2, n)))


def abre():
    E.inicio = int(time.time()); E.batalla += 1
    return "WebcastLinkMicBattle", comun() + c(3, marco(1)) + c(4, 4) + b"".join(c(10, c(1, i) + c(2, c(1, c(1, i) + c(2, n) + c(4, u)))) for i, u, n in ((YO, "demo", "Cuenta de Prueba"), (222, "rival.demo", "Los Rivales")))


def marca(a, b): return "WebcastLinkMicArmies", comun() + lado(YO, a, "Ana 💗") + lado(222, b, "Otra persona") + c(7, 1) + c(18, marco(1))
def cierra(): return "WebcastLinkMicBattle", comun() + c(3, marco(2)) + c(4, 5) + c(5, c(1, 222) + c(2, c(1, 222) + c(2, 1))) + c(5, c(1, YO) + c(2, c(1, YO)))


class E:
    vivo = False; inicio = 0; batalla = 9000; ordenes = queue.Queue(); seguidores = 12480; desde = 0; actual = 0


class M(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, f, *a): pass

    def da(self, b, tipo="application/json", **h):
        self.send_response(200)
        for k, v in {"Content-Type": tipo, "Content-Length": len(b), **h}.items():
            self.send_header(k.replace("_", "-"), str(v))
        self.end_headers(); self.wfile.write(b)

    def do_GET(self):
        if self.headers.get("Upgrade", "").lower() == "websocket":
            return self.ws()
        u = urlparse(self.path)
        yo = {"id": str(YO), "uniqueId": "demo", "nickname": "Cuenta de Prueba", "signature": "Datos inventados para probar la app", "createTime": 1600000000, "roomId": SALA}
        if u.path == "/orden":
            q = parse_qs(u.query)["q"][0]
            if q == "vivo": E.vivo = True; E.desde = int(time.time()) - 60
            elif q == "fin": E.vivo = False; E.seguidores += 7; E.ordenes.put(q)
            else: E.ordenes.put(q)
            return self.da(b"ok")
        if u.path.startswith("/api-live"):
            if "uniqueId=nadie" in u.query: return self.da(b'{"message":"user_not_found"}')
            return self.da(json.dumps({"data": {"user": yo, "stats": {"followerCount": E.seguidores, "followingCount": 312}, "liveRoom": {"startTime": E.desde, "status": 2 if E.vivo else 4}}, "statusCode": 0}).encode())
        if u.path.startswith("/@"):
            d = {"statusCode": 10202} if "nadie" in u.path else {"statusCode": 0, "userInfo": {"user": yo, "statsV2": {"followerCount": str(E.seguidores), "followingCount": "312", "heartCount": "245900", "videoCount": "187"}}}
            return self.da(('<script id="__UNIVERSAL_DATA_FOR_REHYDRATION__" type="application/json">' + json.dumps({"__DEFAULT_SCOPE__": {"webapp.user-detail": d}}) + "</script>").encode(), "text/html")
        if "/connect" in u.path:
            return self.da(c(2, "c1") + c(5, "e1") + c(10, f"ws://10.0.2.2:{PUERTO}/ws"), "application/protobuf", x_set_tt_cookie="ttwid=abc; Path=/", x_room_id=SALA)
        self.send_error(404)

    def ws(self):
        k = base64.b64encode(hashlib.sha1((self.headers["Sec-WebSocket-Key"] + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").encode()).digest()).decode()
        self.wfile.write(f"HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: {k}\r\n\r\n".encode())
        self.close_connection = True
        E.actual += 1; mia = E.actual  # al llegar una conexión nueva, la anterior deja de tomar órdenes
        try:
            while True:
                if mia != E.actual: return
                try: que, *x = E.ordenes.get(timeout=1).split("|")
                except queue.Empty: que, x = "publico", []
                if mia != E.actual:
                    if que != "publico": E.ordenes.put("|".join([que, *x]))
                    return
                if que == "corta": return
                metodo, cuerpo = {"publico": lambda: publico(143), "abre": abre, "marca": lambda: marca(int(x[0]), int(x[1])), "cierra": cierra, "chat": lambda: chat(x[0], x[1] == "1", x[2]), "sigue": lambda: sigue(x[0]),
                                  "regalo": lambda: regalo(x[0], int(x[1]), x[2], int(x[3])), "fin": lambda: ("WebcastControlMessage", c(2, 3))}[que]()
                d = c(2, 1) + c(6, "pb") + c(7, "msg") + c(8, c(1, c(1, metodo) + c(2, cuerpo) + c(3, time.time_ns() // 100)))
                self.wfile.write(b"\x82" + (bytes([len(d)]) if len(d) < 126 else b"\x7e" + struct.pack(">H", len(d))) + d); self.wfile.flush()
                if que == "fin": return
        except OSError: pass


ThreadingHTTPServer(("0.0.0.0", PUERTO), M).serve_forever()
