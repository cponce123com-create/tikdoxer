#!/usr/bin/env python3
"""Imita a TikTok con cuentas y lives inventados, para probar la app en el emulador.

La prueba pide lo que debe pasar con /orden?c=cuenta&q=...: vivo, abre, marca|a|b, cierra, chat|quien|sigue|texto, regalo|quien|veces|nombre|monedas, invitado|quien|monedas,
sigue|quien, taps|quien|cuantos, entra|quien|origen, pregunta|quien|texto, puesto|n, publico|n, corta, fin.
"""
import base64, hashlib, json, queue, struct, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

PUERTO = 8799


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
IDS = {"Rosa": 5655, "Perfume": 5658, "Guantes": 777}  # cada regalo tiene siempre el mismo número y precio
def regalo(q, n, nombre, m): return "WebcastGiftMessage", c(2, IDS[nombre]) + c(5, n) + c(7, GENTE[q]) + c(9, 1) + c(15, c(5, IDS[nombre]) + c(11, 1) + c(12, m) + c(16, nombre)) + c(32, ident(True))
def sigue(q): return "WebcastSocialMessage", c(1, c(8, c(1, "pm_main_follow_message"))) + c(2, GENTE[q])
def invitado(q, m): return "WebcastGiftMessage", c(2, 5655) + c(5, 1) + c(7, GENTE[q]) + c(8, c(1, 987)) + c(9, 1) + c(15, c(5, 5655) + c(11, 1) + c(12, m) + c(16, "Rosa"))
def taps(q, n): return "WebcastLikeMessage", c(2, n) + c(3, n * 3) + c(5, GENTE[q])
def entra(q, o): return "WebcastMemberMessage", c(2, GENTE[q]) + c(19, o)
def pregunta(q, t): return "WebcastQuestionNewMessage", c(2, c(2, t) + c(5, GENTE[q]))
def puesto(n): return "WebcastRankUpdateMessage", c(2, c(1, 1) + c(2, n))
def publico(n): return "WebcastRoomUserSeqMessage", c(3, n) + c(7, n * 9)
def comun(E): return c(1, c(4, int(time.time() * 1000))) + c(2, E.batalla)
def marco(E, estado): return c(1, E.batalla) + c(2, E.inicio * 1000) + c(3, 300) + c(5, estado) + c(10, (E.inicio + 300) * 1000)
def lado(quien, n, nombre): return c(3, c(1, quien) + c(2, c(1, c(1, 12) + c(2, n) + c(3, nombre)) + c(2, n)))


def abre(E):
    E.inicio = int(time.time()); E.batalla += 1
    return "WebcastLinkMicBattle", comun(E) + c(3, marco(E, 1)) + c(4, 4) + b"".join(c(10, c(1, i) + c(2, c(1, c(1, i) + c(2, n) + c(4, u)))) for i, u, n in ((E.id, E.usuario, E.nombre), (222, "rival.demo", "Los Rivales")))


def marca(E, a, b): return "WebcastLinkMicArmies", comun(E) + lado(E.id, a, "Ana 💗") + lado(222, b, "Otra persona") + c(7, 1) + c(18, marco(E, 1))
def cierra(E): return "WebcastLinkMicBattle", comun(E) + c(3, marco(E, 2)) + c(4, 5) + c(5, c(1, 222) + c(2, c(1, 222) + c(2, 1))) + c(5, c(1, E.id) + c(2, c(1, E.id)))


class Cuenta:
    def __init__(self, n, usuario, nombre, seguidores, titulo):
        self.id, self.sala, self.usuario, self.nombre, self.seguidores, self.titulo = 110 + n, f"730000000000000000{n}", usuario, nombre, seguidores, titulo
        self.vivo = False; self.inicio = 0; self.batalla = 9000 + n * 100; self.ordenes = queue.Queue(); self.desde = 0; self.actual = 0; self.gente = 143


CUENTAS = {x.usuario: x for x in (Cuenta(1, "demo", "Cuenta de Prueba", 12480, "Noche de batallas"), Cuenta(2, "donas.demo", "Donas de Prueba", 860, "Mini donas recién hechas"))}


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
        E = CUENTAS.get(parse_qs(u.query).get("uniqueId", parse_qs(u.query).get("c", [u.path.removeprefix("/@")]))[0])
        yo = E and {"id": str(E.id), "uniqueId": E.usuario, "nickname": E.nombre, "signature": "Datos inventados para probar la app", "createTime": 1600000000, "roomId": E.sala}
        if u.path == "/orden":
            q = parse_qs(u.query)["q"][0]
            if q == "vivo": E.vivo = True; E.desde = int(time.time()) - 60
            elif q == "fin": E.vivo = False; E.seguidores += 7; E.ordenes.put(q)
            else: E.ordenes.put(q)
            return self.da(b"ok")
        if u.path.startswith("/api-live"):
            if not E: return self.da(b'{"message":"user_not_found"}')
            return self.da(json.dumps({"data": {"user": yo, "stats": {"followerCount": E.seguidores, "followingCount": 312}, "liveRoom": {"title": E.titulo, "startTime": E.desde, "status": 2 if E.vivo else 4}}, "statusCode": 0}).encode())
        if u.path.startswith("/@"):
            d = {"statusCode": 10202} if not E else {"statusCode": 0, "userInfo": {"user": yo, "statsV2": {"followerCount": str(E.seguidores), "followingCount": "312", "heartCount": "245900", "videoCount": "187"}}}
            return self.da(('<script id="__UNIVERSAL_DATA_FOR_REHYDRATION__" type="application/json">' + json.dumps({"__DEFAULT_SCOPE__": {"webapp.user-detail": d}}) + "</script>").encode(), "text/html")
        if "/connect" in u.path:
            return self.da(c(2, "c1") + c(5, "e1") + c(10, f"ws://10.0.2.2:{PUERTO}/ws/{u.path.split('/')[3]}"), "application/protobuf", x_set_tt_cookie="ttwid=abc; Path=/", x_room_id=u.path.split("/")[3])
        self.send_error(404)

    def ws(self):
        k = base64.b64encode(hashlib.sha1((self.headers["Sec-WebSocket-Key"] + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").encode()).digest()).decode()
        self.wfile.write(f"HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: {k}\r\n\r\n".encode())
        self.close_connection = True
        E = next(x for x in CUENTAS.values() if x.sala in self.path)
        E.actual += 1; mia = E.actual  # al llegar una conexión nueva, la anterior deja de tomar órdenes
        try:
            while True:
                if mia != E.actual: return
                try: que, *x = E.ordenes.get(timeout=1).split("|")
                except queue.Empty: que, x = "publico", [E.gente]
                if mia != E.actual:
                    if que != "publico": E.ordenes.put("|".join([que, *map(str, x)]))
                    return
                if que == "corta": return
                if que == "publico": E.gente = int(x[0])
                metodo, cuerpo = {"publico": lambda: publico(E.gente), "invitado": lambda: invitado(x[0], int(x[1])), "taps": lambda: taps(x[0], int(x[1])), "entra": lambda: entra(*x), "pregunta": lambda: pregunta(*x), "puesto": lambda: puesto(int(x[0])), "abre": lambda: abre(E), "marca": lambda: marca(E, int(x[0]), int(x[1])), "cierra": lambda: cierra(E), "chat": lambda: chat(x[0], x[1] == "1", x[2]), "sigue": lambda: sigue(x[0]),
                                  "regalo": lambda: regalo(x[0], int(x[1]), x[2], int(x[3])), "fin": lambda: ("WebcastControlMessage", c(2, 3))}[que]()
                d = c(2, 1) + c(6, "pb") + c(7, "msg") + c(8, c(1, c(1, metodo) + c(2, cuerpo) + c(3, time.time_ns() // 100)))
                self.wfile.write(b"\x82" + (bytes([len(d)]) if len(d) < 126 else b"\x7e" + struct.pack(">H", len(d))) + d); self.wfile.flush()
                if que == "fin": return
        except OSError: pass


ThreadingHTTPServer(("0.0.0.0", PUERTO), M).serve_forever()
