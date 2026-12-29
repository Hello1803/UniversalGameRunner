#!/usr/bin/env python3
"""Create a private relay identity and print its host setup code on demand."""
import argparse
import asyncio
import hashlib
import os
from pathlib import Path
import re
import secrets
import shutil
import ssl
import subprocess
from types import SimpleNamespace
import server

def valid_host(host):
    return len(host)<=253 and all(re.fullmatch(r"[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?",label) for label in host.split("."))

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("action",choices=["init","code","serve"])
    p.add_argument("--data",type=Path,default=Path(__file__).resolve().parent/"data")
    p.add_argument("--public-host",required=True,help="Address guests can reach, IPv4 or DNS")
    p.add_argument("--port",type=int,default=8765,help="Local TCP listening port")
    p.add_argument("--public-port",type=int,help="External port if port forwarding changes it")
    p.add_argument("--bind",default="127.0.0.1",help="Use 0.0.0.0 only when ready to expose the relay")
    args=p.parse_args()
    if not valid_host(args.public_host) or not (1<=args.port<=65535) or (args.public_port is not None and not 1<=args.public_port<=65535):
        p.error("Invalid host or port")
    data=args.data.resolve();cert=data/"cert.pem";key=data/"key.pem";owner=data/"host-key.txt"
    os.umask(0o077)
    if args.action=="init":
        data.mkdir(parents=True,exist_ok=True,mode=0o700)
        if cert.exists() or key.exists() or owner.exists():
            raise SystemExit("Identity already exists (or is incomplete). Refusing to overwrite it. Use a fresh --data directory for rotation.")
        openssl=shutil.which("openssl")
        if not openssl and os.name=="nt":
            candidate=Path(os.environ.get("ProgramFiles",r"C:\Program Files"))/"Git/usr/bin/openssl.exe"
            if candidate.is_file():openssl=str(candidate)
        if not openssl:
            raise SystemExit("OpenSSL is required for initialization. Install it or Git for Windows.")
        subprocess.run([openssl,"req","-x509","-newkey","ec","-pkeyopt","ec_paramgen_curve:prime256v1",
                        "-nodes","-days","365","-subj","/CN=UGR-relay","-keyout",str(key),"-out",str(cert)],check=True)
        with owner.open("x",encoding="ascii") as f:f.write(secrets.token_hex(16)+"\n")
        for path in (key,owner):
            if os.name!="nt":path.chmod(0o600)
        print("Identity generated. Keep the data directory private; back it up securely. Run the 'code' command to show the private setup code.")
        return
    if not all(p.is_file() for p in (cert,key,owner)):
        raise SystemExit("Missing relay identity. Run init first.")
    host_key=owner.read_text(encoding="ascii").strip()
    if not server.HEX32.fullmatch(host_key):raise SystemExit("Invalid owner key")
    if args.action=="code":
        pin=hashlib.sha256(ssl.PEM_cert_to_DER_cert(cert.read_text(encoding="ascii"))).hexdigest()
        print("PRIVATE host setup code (do not post publicly):")
        print(f"UGR9R:{args.public_host.lower()}:{args.public_port or args.port}:{pin}:{host_key}")
    else:
        os.environ["UGR_RELAY_KEY"]=host_key
        asyncio.run(server.serve(SimpleNamespace(cert=cert,key=key,bind=args.bind,port=args.port,
                                                advertise=args.public_host,public_port=args.public_port)))
if __name__=="__main__":main()
