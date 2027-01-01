import http.client, threading, unittest, secrets
import server
class Test(unittest.TestCase):
    def test_box(self):
        srv=server.ThreadingHTTPServer(('127.0.0.1',0),server.Handler)
        threading.Thread(target=srv.serve_forever,daemon=True).start()
        self.addCleanup(srv.server_close)
        self.addCleanup(srv.shutdown)
        route='/v1/'+secrets.token_hex(32)
        def call(method,path=route,data=None):
            conn=http.client.HTTPConnection(*srv.server_address,timeout=5)
            conn.request(method,path,data)
            resp=conn.getresponse()
            result=(resp.status,resp.read())
            conn.close()
            return result
        blob=secrets.token_bytes(35000)
        self.assertEqual(call('GET'),(204,b''))
        self.assertEqual(call('PUT',data=blob),(204,b''))
        self.assertEqual(call('GET'),(200,blob))
        self.assertEqual(call('GET','/v1/'+secrets.token_hex(32)),(204,b''))
        self.assertEqual(call('PUT',data=b'x'*40001)[0],400)
        self.assertEqual(call('GET','/bad')[0],404)
        with server.lock: server.boxes[route]=(0,blob)
        self.assertEqual(call('GET'),(204,b''))
if __name__=='__main__':unittest.main()
