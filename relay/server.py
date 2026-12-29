#!/usr/bin/env python3
"""UGR 0.9 trusted TLS relay. Python 3.10+, standard library only."""
import argparse
import asyncio
import contextlib
import hashlib
import hmac
import os
import re
import ssl
import struct
import time
import uuid
from dataclasses import dataclass, field

MAGIC = 0x55475239
MSG, COUNT, PING, LEAVE, CLOSED = range(1, 6)
MAX_MESSAGE = 16384
MAX_ROOMS, MAX_CONNECTIONS, MAX_CLIENTS = 32, 128, 7
RESERVE_SECONDS = 30
HEX32 = re.compile(r"[0-9a-f]{32}\Z")
HEX64 = re.compile(r"[0-9a-f]{64}\Z")

def u16_ascii(value):
    raw = value.encode("ascii")
    return struct.pack(">H", len(raw)) + raw

def count_frame(n):
    return struct.pack(">BI", COUNT, n)

def message_frame(sender, payload):
    return bytes([MSG]) + u16_ascii(sender) + struct.pack(">I", len(payload)) + payload

async def read_ascii(reader, maximum):
    # Java modified UTF is identical to ASCII for these restricted fields.
    n = struct.unpack(">H", await reader.readexactly(2))[0]
    if n > maximum:
        raise ValueError("oversized field")
    return (await reader.readexactly(n)).decode("ascii")

async def read_hello(reader):
    magic, role = struct.unpack(">IB", await reader.readexactly(5))
    if magic != MAGIC or role not in (1, 2):
        raise ValueError("protocol")
    game = await read_ascii(reader, 64)
    room = await read_ascii(reader, 32)
    secret = await read_ascii(reader, 32)
    resume = await read_ascii(reader, 32)
    key = await read_ascii(reader, 32)
    if not HEX64.fullmatch(game) or not all(HEX32.fullmatch(x) for x in (room, secret, resume)):
        raise ValueError("fields")
    if (role == 1 and not HEX32.fullmatch(key)) or (role == 2 and key):
        raise ValueError("role")
    return role, game, room, secret, resume, key

@dataclass(eq=False)
class Peer:
    writer: asyncio.StreamWriter
    queue: asyncio.Queue = field(default_factory=lambda: asyncio.Queue(maxsize=128))
    task: asyncio.Task | None = None
    closing: bool = False

    def start(self):
        self.task = asyncio.create_task(self.write_loop())

    async def write_loop(self):
        try:
            while True:
                frame = await self.queue.get()
                if frame is None:
                    break
                self.writer.write(frame)
                await asyncio.wait_for(self.writer.drain(), 5)
        except (OSError, asyncio.TimeoutError):
            pass
        finally:
            self.writer.close()

    def offer(self, frame):
        if self.closing or self.writer.is_closing():
            return
        try:
            self.queue.put_nowait(frame)
        except asyncio.QueueFull:
            self.abort()

    def abort(self):
        self.closing = True
        self.writer.close()

    def finish(self, frame):
        if self.closing:
            return
        self.closing = True
        while not self.queue.empty():
            self.queue.get_nowait()
        self.queue.put_nowait(frame)
        self.queue.put_nowait(None)

@dataclass
class Seat:
    id: str = field(default_factory=lambda: str(uuid.uuid4()))
    peer: Peer | None = None
    until: float = 0

@dataclass
class Room:
    game: str
    secret: str
    host: Peer
    seats: dict[str, Seat] = field(default_factory=dict)

    def prune(self):
        now = time.monotonic()
        expired = [k for k,v in self.seats.items() if v.peer is None and v.until <= now]
        for k in expired:
            del self.seats[k]
        return bool(expired)

    def peers(self):
        return [self.host] + [v.peer for v in self.seats.values() if v.peer is not None]

    def count(self):
        # Same semantics as LAN: reserved reconnect seats count temporarily.
        return 1 + len(self.seats)

    def broadcast(self, frame):
        for peer in self.peers():
            peer.offer(frame)

    def announce(self):
        self.broadcast(count_frame(self.count()))

class Relay:
    def __init__(self, key):
        self.key = key
        self.rooms = {}
        self.connections = 0

    async def pulse(self):
        while True:
            await asyncio.sleep(2)
            for room in list(self.rooms.values()):
                if room.prune():
                    room.announce()
                room.broadcast(bytes([PING]))

    async def handle(self, reader, writer):
        if self.connections >= MAX_CONNECTIONS:
            writer.close()
            return
        self.connections += 1
        peer = Peer(writer)
        room = None
        room_id = None
        token = None
        seat = None
        host = False
        admitted = False
        graceful = False
        try:
            role, game, room_id, secret, token, key = await asyncio.wait_for(read_hello(reader), 7)
            host = role == 1
            if host:
                if not hmac.compare_digest(key, self.key) or room_id in self.rooms or len(self.rooms) >= MAX_ROOMS:
                    room = None
                else:
                    room = Room(game, secret, peer)
                    self.rooms[room_id] = room
            else:
                room = self.rooms.get(room_id)
                if room is None or not hmac.compare_digest(secret, room.secret) or not hmac.compare_digest(game, room.game):
                    room = None
                else:
                    room.prune()
                    seat = room.seats.get(token)
                    if seat is None and len(room.seats) < MAX_CLIENTS:
                        seat = Seat()
                        room.seats[token] = seat
                    if seat is None:
                        room = None
                    else:
                        if seat.peer is not None:
                            seat.peer.abort()
                        seat.peer = peer
                        seat.until = 0
            if room is None:
                writer.write(b"\x00")
                await asyncio.wait_for(writer.drain(), 3)
                return
            admitted = True
            sender = "host" if host else seat.id
            # Write ack before starting the writer queue; avoid interleaved handshake/frames.
            writer.write(b"\x01" + u16_ascii(sender) + struct.pack(">I", room.count()))
            await asyncio.wait_for(writer.drain(), 5)
            peer.start()
            room.announce()
            window, frames = time.monotonic(), 0
            while not writer.is_closing():
                raw = await asyncio.wait_for(reader.readexactly(1), 9)
                kind = raw[0]
                now = time.monotonic()
                if now-window >= 1:
                    window, frames = now, 0
                frames += 1
                if frames > 121:
                    raise ValueError("rate")
                if kind == LEAVE:
                    graceful = True
                    break
                if kind == PING:
                    continue
                if kind != MSG:
                    raise ValueError("frame")
                length = struct.unpack(">I", await asyncio.wait_for(reader.readexactly(4), 5))[0]
                if length > MAX_MESSAGE:
                    raise ValueError("message length")
                payload = await asyncio.wait_for(reader.readexactly(length), 5)
                payload.decode("utf-8", errors="strict")
                # Authoritative IDs; ignore a peer that was replaced on reconnect.
                if self.rooms.get(room_id) is not room or (not host and seat.peer is not peer):
                    break
                room.broadcast(message_frame(sender, payload))
        except (OSError, UnicodeError, ValueError, asyncio.IncompleteReadError, asyncio.TimeoutError):
            pass
        finally:
            if admitted and room is not None:
                if host and self.rooms.get(room_id) is room:
                    del self.rooms[room_id]
                    for guest in room.seats.values():
                        if guest.peer is not None:
                            guest.peer.finish(bytes([CLOSED]))
                elif not host and seat is not None and seat.peer is peer:
                    seat.peer = None
                    if graceful:
                        room.seats.pop(token,None)
                    else:
                        seat.until = time.monotonic()+RESERVE_SECONDS
                    if self.rooms.get(room_id) is room:
                        room.announce()
            if peer.closing and peer.task and not writer.is_closing():
                # Let CLOSED drain before closing a guest whose host has left.
                with contextlib.suppress(Exception):
                    await asyncio.wait_for(asyncio.shield(peer.task), 1)
            writer.close()
            if peer.task:
                peer.task.cancel()
                with contextlib.suppress(asyncio.CancelledError, Exception):
                    await peer.task
            with contextlib.suppress(Exception):
                await asyncio.wait_for(writer.wait_closed(), 2)
            self.connections -= 1

async def serve(args):
    key=os.environ.get("UGR_RELAY_KEY","")
    if not HEX32.fullmatch(key):
        raise SystemExit("Set UGR_RELAY_KEY to 32 lowercase hexadecimal characters (16 random bytes).")
    ctx=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    ctx.minimum_version=ssl.TLSVersion.TLSv1_2
    ctx.load_cert_chain(args.cert,args.key)
    # openssl-generated file: first PEM certificate is the actual leaf certificate.
    with open(args.cert,encoding="ascii") as f:
        pem=f.read().split("-----END CERTIFICATE-----",1)[0]+"-----END CERTIFICATE-----"
    pin=hashlib.sha256(ssl.PEM_cert_to_DER_cert(pem)).hexdigest()
    relay=Relay(key)
    server=await asyncio.start_server(relay.handle,args.bind,args.port,ssl=ctx,ssl_handshake_timeout=7,backlog=64)
    print(f"Relay listening on {args.bind}:{args.port}; certificate SHA-256: {pin}",flush=True)
    if args.advertise:
        # Do not print the secret. The owner assembles UGR9R from these fields and their key.
        print(f"Private host setup format: UGR9R:{args.advertise}:{args.public_port or args.port}:{pin}:<UGR_RELAY_KEY>",flush=True)
    async with server:
        pulse=asyncio.create_task(relay.pulse())
        try:
            await server.serve_forever()
        finally:
            pulse.cancel()
            with contextlib.suppress(asyncio.CancelledError):
                await pulse

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--bind",default="127.0.0.1")
    p.add_argument("--port",type=int,default=8765)
    p.add_argument("--cert",required=True)
    p.add_argument("--key",required=True)
    p.add_argument("--advertise",help="Public IPv4 or DNS name, for the setup-code template")
    p.add_argument("--public-port",type=int)
    args=p.parse_args()
    asyncio.run(serve(args))

if __name__=="__main__":
    main()
