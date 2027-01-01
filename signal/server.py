"""Single-process, temporary opaque mailboxes. Run behind an HTTPS reverse proxy."""
import re, threading, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

boxes = {}
lock = threading.Lock()
class Handler(BaseHTTPRequestHandler):
    def log_message(self,*args): pass
    def setup(self):
        super().setup()
        self.connection.settimeout(8)
    def handle_box(self,write):
        if not re.fullmatch(r'/v1/[0-9a-f]{64}',self.path):
            return self.send_error(404)
        if write:
            length = self.headers.get('Content-Length','')
            if not re.fullmatch('[0-9]{1,5}',length) or not 28<=int(length)<=40000:
                return self.send_error(400)
            body=self.rfile.read(int(length))
            if len(body)!=int(length): return self.send_error(400)
        with lock:
            now=time.monotonic()
            for key in [k for k,v in boxes.items() if v[0]<=now]: del boxes[key]
            if write:
                if len(boxes)>=512 and self.path not in boxes: return self.send_error(503)
                boxes[self.path]=(now+90,body)
                data=b''
            else: data=boxes.get(self.path,(0,b''))[1]
        self.send_response(200 if data else 204)
        self.send_header('Cache-Control','no-store')
        self.send_header('Content-Length',str(len(data)))
        self.end_headers()
        self.wfile.write(data)
    def do_GET(self): self.handle_box(False)
    def do_PUT(self): self.handle_box(True)
def sweep():
    while True:
        time.sleep(5)
        with lock:
            for key in [k for k,v in boxes.items() if v[0]<=time.monotonic()]: del boxes[key]
if __name__=='__main__':
    threading.Thread(target=sweep,daemon=True).start()
    ThreadingHTTPServer(('127.0.0.1',8787),Handler).serve_forever()
