"""Bounded real-USB GENA callback check; listens only on the selected Mac USB IP."""
import queue
import socket
import threading
import urllib.request
import xml.etree.ElementTree as ET


class Receiver:
    def __init__(self, host, phone):
        self.host, self.phone = host, phone
        self.messages = queue.Queue(maxsize=8)
        self.stop = threading.Event()
        self.server = socket.socket()
        self.server.bind((host, 0))
        self.server.listen(2)
        self.server.settimeout(.3)
        self.thread = threading.Thread(target=self.run, daemon=True)

    def __enter__(self):
        self.thread.start()
        return self

    def __exit__(self, *args):
        self.stop.set()
        self.server.close()
        self.thread.join(3)

    def run(self):
        while not self.stop.is_set():
            try:
                conn, peer = self.server.accept()
                with conn:
                    conn.settimeout(2)
                    if peer[0] != self.phone:
                        continue
                    data = b""
                    while b"\r\n\r\n" not in data:
                        part = conn.recv(1024)
                        if not part or len(data) + len(part) > 16384:
                            raise RuntimeError("Callback header framing")
                        data += part
                    head, body = data.split(b"\r\n\r\n", 1)
                    lines = head.decode("ascii").split("\r\n")
                    if lines[0] != "NOTIFY /notify HTTP/1.1":
                        raise RuntimeError("Unexpected callback request")
                    headers = dict((k.lower(), v.strip()) for k, v in (x.split(":", 1) for x in lines[1:]))
                    length = int(headers["content-length"])
                    if not 0 <= length <= 8192:
                        raise RuntimeError("Callback size limit")
                    while len(body) < length:
                        part = conn.recv(length-len(body))
                        if not part:
                            raise RuntimeError("Callback early EOF")
                        body += part
                    props = ET.fromstring(body[:length])
                    conn.sendall(b"HTTP/1.1 200 OK\r\nContent-Length: 0\r\n\r\n")
                    self.messages.put_nowait((headers, props))
            except socket.timeout:
                continue
            except OSError:
                if self.stop.is_set():
                    return
                self.messages.put_nowait(RuntimeError("Callback socket failure"))
                return
            except Exception as error:
                self.messages.put_nowait(error)
                return

    def take(self, sid, seq):
        try:
            item = self.messages.get(timeout=5)
        except queue.Empty:
            raise RuntimeError("No USB event notification received")
        if isinstance(item, Exception):
            raise item
        headers, props = item
        if headers.get("sid") != sid or headers.get("seq") != str(seq) or headers.get("nt") != "upnp:event" or headers.get("nts") != "upnp:propchange":
            raise RuntimeError("USB notification SID/sequence/type mismatch")
        return {node.tag: node.text or "" for prop in props for node in prop}


def verify_events(base, host, phone, opener, app_action, ids="0x1"):
    url = base + "/TmApplicationServer/events"
    with Receiver(host, phone) as receiver:
        sid = None
        try:
            headers = {"NT": "upnp:event", "CALLBACK": "<http://%s:%d/notify>" % (host, receiver.server.getsockname()[1]), "TIMEOUT": "Second-180"}
            with opener.open(urllib.request.Request(url, headers=headers, method="SUBSCRIBE"), timeout=5) as response:
                sid = response.headers["SID"]
            initial = receiver.take(sid, 0)
            if initial != {"AppListUpdate": ids, "AppStatusUpdate": ids}:
                raise RuntimeError("USB initial state incomplete")
            with opener.open(urllib.request.Request(url, headers={"SID": sid, "TIMEOUT": "Second-180"}, method="SUBSCRIBE"), timeout=5) as response:
                if response.headers["SID"] != sid:
                    raise RuntimeError("USB renewal changed SID")
            app_action("LaunchApplication", "<AppID>0x1</AppID><ProfileID>0</ProfileID>")
            if receiver.take(sid, 1) != {"AppStatusUpdate": ids}:
                raise RuntimeError("USB launch delta mismatch")
            app_action("TerminateApplication", "<AppID>0x1</AppID><ProfileID>0</ProfileID>")
            if receiver.take(sid, 2) != {"AppStatusUpdate": ids}:
                raise RuntimeError("USB termination delta mismatch")
        finally:
            if sid:
                with opener.open(urllib.request.Request(url, headers={"SID": sid}, method="UNSUBSCRIBE"), timeout=5):
                    pass
