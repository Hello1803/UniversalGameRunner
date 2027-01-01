#!/usr/bin/env python3
"""Run Java, JS and real TLS relay tests without an Android SDK."""
import hashlib
import os
from pathlib import Path
import secrets
import shutil
import socket
import ssl
import subprocess
import sys
import tempfile
import time
import zipfile

ROOT=Path(__file__).resolve().parents[1]
def run(args,cwd=ROOT,**kwargs):
    subprocess.run([str(a) for a in args],cwd=cwd,check=True,**kwargs)
def main():
    java=shutil.which("java")
    if not java:
        raise SystemExit("JDK 17+ required")
    javac=[shutil.which("javac")] if shutil.which("javac") else [java,"-m","jdk.compiler/com.sun.tools.javac.Main"]
    with tempfile.TemporaryDirectory(prefix="ugr-tests-") as d:
        work=Path(d); classes=work/"classes";classes.mkdir()
        samples=work/"examples";samples.mkdir()
        shutil.copytree(ROOT/"sdk",work/"sdk")
        for p in (ROOT/"examples").glob("*.zip"):
            shutil.copy2(p,samples/p.name)
            with zipfile.ZipFile(p) as z:
                # Trusted repository test fixtures only.
                z.extractall(samples/p.stem)
        sources=list((ROOT/"app/src/main/java").rglob("*.java"))+list((ROOT/"tests").glob("*.java"))
        run(javac+["-d",classes,*sources])
        for name in ["importer.CoreTest","importer.UpgradeTest","compat.CompatibilityTest","importer.PackTest","runtime.NetworkPolicyTest","ui.GameSafeAreaTest","lan.SignalEnvelopeTest"]:
            run([java,"-cp",classes,"com.gamerunner."+name],cwd=work)
        for script in sorted((ROOT/"tests").glob("*-test.js")):
            if script.name=="webrtc-browser-test.js": continue  # Optional real Chromium integration test.
            # RTC protocol simulation loads the actual trusted application asset.
            if script.name=="rtc-protocol-test.js":
                run(["node",script],cwd=ROOT);continue
            run(["node",script],cwd=work)
        key=work/"lan.p12"
        run(["keytool","-genkeypair","-alias","host","-keyalg","EC","-groupname","secp256r1","-dname","CN=UGR Test","-validity","3","-storetype","PKCS12","-keystore",key,"-storepass","testpass","-keypass","testpass","-noprompt"])
        run([java,"-cp",classes,"com.gamerunner.lan.SecureLanTest",key],cwd=work)
        cert=work/"relay-cert.pem";private=work/"relay-key.pem"
        run(["openssl","req","-x509","-newkey","ec","-pkeyopt","ec_paramgen_curve:prime256v1","-nodes","-days","3","-subj","/CN=localhost","-keyout",private,"-out",cert])
        pin=hashlib.sha256(ssl.PEM_cert_to_DER_cert(cert.read_text())).hexdigest()
        host_key=secrets.token_hex(16)
        with socket.socket() as s:
            s.bind(("127.0.0.1",0));port=s.getsockname()[1]
        env=os.environ.copy();env["UGR_RELAY_KEY"]=host_key
        relay=subprocess.Popen([sys.executable,str(ROOT/"relay/server.py"),"--bind","127.0.0.1","--port",str(port),"--cert",str(cert),"--key",str(private)],env=env,cwd=work)
        try:
            for _ in range(50):
                if relay.poll() is not None: raise RuntimeError("Relay exited")
                try:
                    with socket.create_connection(("127.0.0.1",port),timeout=.2):break
                except OSError:time.sleep(.1)
            else: raise RuntimeError("Relay did not listen")
            # Credentials are disposable test-only and never printed.
            run([java,"-cp",classes,"com.gamerunner.lan.RemoteSessionTest",f"UGR9R:127.0.0.1:{port}:{pin}:{host_key}"],cwd=work)
        finally:
            relay.terminate()
            try: relay.wait(timeout=5)
            except subprocess.TimeoutExpired:relay.kill();relay.wait()
if __name__=="__main__":main()
